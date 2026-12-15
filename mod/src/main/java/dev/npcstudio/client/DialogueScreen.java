package dev.npcstudio.client;

import dev.npcstudio.NpcStudioMod;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.MutableText;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Conversation window in the style of the dialogue UI sheet (mod/art), as a column at the right edge of the screen
 * so the centre — where the NPC stands — stays free: a framed portrait and a name plate, below it a wooden frame
 * with the NPC line (it grows with the text), below that the answers as bars (dark — normal, gold — under the
 * cursor, red — locked). Only displays; every rule is decided by the server.
 */
public final class DialogueScreen extends Screen {
    /** {@code locked}: reason shown on a locked answer, or null. */
    /** {@code chance}: skill check %, or -1. */
    public record Option(String id, String text, boolean chosen, String locked, int chance) {}

    /** What the server sends for one line. {@code speakerEntity} -1: no portrait. */
    /** {@code checkResult}: 0 — no skill check before this line, 1 — success, 2 — failure ({@code checkLabel}: "Убеждение 45%"). */
    public record Line(int entityId, String lineId, String speaker, int color, String text, int speakerEntity, boolean narration, String voice,
                       int checkResult, String checkLabel) {}

    private record Hit(int x, int y, int w, int h, Option option) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    /** The player's last answer, shown above the NPC's reply so the context is not lost. */
    private static String lastReply;
    private static int lastEntity = -1;

    private static final String CONTINUE = "#continue", CLOSE = "#close";
    private static final int TEXT = 0xFFEADFC6, NARRATION = 0xFFCDBF9F, REPLY = 0xFF9DB4C8;
    private static final int OPTION = 0xFFEADFC6, OPTION_HOVER = 0xFFFFF1C8, OPTION_CHOSEN = 0xFFA89C86, LOCKED = 0xFFC9A59B, HINT = 0xFFA89C86;
    private static final int LINE = 10;
    /** Typewriter speed: milliseconds per character; the voice sound plays every few letters. */
    private static final int MS_PER_CHAR = 18, VOICE_EVERY = 3;
    /** Text area inside frame_large, in texture pixels. */
    private static final int TEXT_X = 162, TEXT_Y = 126, TEXT_W = 740, TEXT_H = 226;
    /** Answer bar insets (left cap holds the ▶ arrow), texture pixels. */
    private static final int BAR_L = 108, BAR_T = 24, BAR_R = 44, BAR_B = 24, BAR_MIN_H = 20;

    private final Line line;
    private final int accent;
    private final List<Option> options;
    private final SoundEvent voice;
    private final String reply;
    private final long opened = Util.getMeasuringTimeMs();
    private final List<Hit> hits = new ArrayList<>();
    private Hit closeHit;
    private boolean revealed, waiting;
    private int scroll, voiced;
    /** Tweens: answers slide in after the text is revealed, grow under the cursor, squeeze and flash when chosen. */
    private float[] hoverAnim;
    private int lastHover = -1, chosen = -1;
    private long revealedAt = -1, chosenAt, lastFrame = Util.getMeasuringTimeMs();
    private boolean sent;
    /** The choice is sent a moment after the click, so the press animation can be seen. */
    private static final int SEND_DELAY = 130;

    public DialogueScreen(Line line, List<Option> options, boolean fresh) {
        super(Text.literal(line.speaker()));
        this.line = line;
        this.accent = 0xFF000000 | line.color();
        // Without Esc the player must always have a way out: if nothing can be chosen, offer to end the talk.
        List<Option> list = new ArrayList<>(options);
        if (list.stream().noneMatch(o -> o.locked() == null)) list.add(new Option(CLOSE, "Закончить разговор", false, null, -1));
        this.options = list;
        Identifier voiceId = line.voice().isBlank() ? null : Identifier.tryParse(line.voice());
        this.voice = voiceId == null ? null : SoundEvent.of(voiceId);
        if (fresh || lastEntity != line.entityId()) lastReply = null;
        lastEntity = line.entityId();
        this.reply = lastReply;
    }

    // ------------------------------------------------------------------ layout

    /** Insets of the text area inside frame_large, texture pixels (the banners sit left and right of it). */
    private static final int FRAME_TOP = 126, FRAME_BOTTOM = 79, SIDE = 162;
    /** frame_large rows 0..340 hold the banners and are never stretched; the frame grows in the plain band below. */
    private static final int SLICE_T = 340, SLICE_B = 60, SLICE_L = 150, SLICE_R = 150;
    private static final int MARGIN = 8, GAP = 2;

    /** Column width: ~42 % of the screen, never reaching the centre. */
    private int colW() { return Math.max(150, Math.min(Math.min(400, width / 2 - 16), Math.round(width * 0.42f))); }
    private int colX() { return width - MARGIN - colW(); }
    private float k() { return colW() / (float) UiSprites.FRAME.w(); }
    private int frameW() { return colW(); }
    private int frameX() { return colX(); }
    private int textX() { return frameX() + Math.round(SIDE * k()); }
    private int textW() { return frameW() - 2 * Math.round(SIDE * k()); }
    private int portraitW() { return Math.max(36, Math.round(colW() * 0.24f)); }
    private int portraitH() { return Math.round(portraitW() * UiSprites.PORTRAIT.h() / (float) UiSprites.PORTRAIT.w()); }
    private int portraitX() { return frameX() + Math.round(26 * k()); }
    private int portraitY() { return frameY - portraitH() + Math.round(34 * k()); }
    private static final int PLATE_H = 20;
    /** Name plate rests on the top edge of the frame, right of the portrait. */
    private int plateY() { return frameY - PLATE_H + Math.round(26 * k()); }

    /** Computed every frame: text rows, frame height and where the answers start. */
    private int frameY, frameH, answersY, replyRows;
    private List<OrderedText> rows = List.of();
    private Text body = Text.empty();
    private final List<List<OrderedText>> answerRows = new ArrayList<>();

    private void layout() {
        int tw = textW() - 8;
        List<OrderedText> r = new ArrayList<>();
        if (reply != null && !line.narration())
            r.addAll(textRenderer.wrapLines(Markup.parse("Вы: " + quote(reply), Style.EMPTY.withColor(REPLY & 0xFFFFFF).withItalic(true)), tw));
        replyRows = r.size();
        body = line.narration()
                ? Markup.parse(line.text(), Style.EMPTY.withColor(NARRATION & 0xFFFFFF).withItalic(true))
                : Markup.parse(quote(line.text()), Style.EMPTY.withColor(TEXT & 0xFFFFFF));
        r.addAll(textRenderer.wrapLines(body, tw));
        rows = r;

        // Answers, wrapped to the column; they take the bottom of the column.
        answerRows.clear();
        float scale = BAR_MIN_H / (float) UiSprites.BAR.h();
        int textLeft = Math.round(BAR_L * scale) + 4, textRight = Math.round(BAR_R * scale) + 6, icon = BAR_MIN_H - 6;
        int answersH = 0;
        for (int i = 0; i < options.size(); i++) {
            List<OrderedText> a = textRenderer.wrapLines(answerText(options.get(i), i), colW() - textLeft - textRight - icons(options.get(i)).size() * (icon + 2));
            answerRows.add(a);
            answersH += barHeight(a.size()) + GAP;
        }
        answersY = height - MARGIN - answersH;

        // The frame grows with the text, but leaves room for the portrait above it.
        float k = k();
        int minH = Math.round(UiSprites.FRAME.h() * k), pad = Math.round((FRAME_TOP + FRAME_BOTTOM) * k);
        int badge = line.checkResult() != 0 ? 14 : 0;
        int wanted = pad + badge + rows.size() * LINE + 4;
        int room = answersY - 4 - MARGIN - portraitH() + Math.round(34 * k);
        frameH = Math.max(minH, Math.min(wanted, room));
        frameY = answersY - 4 - frameH;
    }

    // ------------------------------------------------------------------ input

    private void choose(Option o) {
        if (waiting || o.locked() != null) return;
        if (!revealed) { revealed = true; return; } // first press only finishes the typing
        waiting = true;
        chosen = options.indexOf(o);
        chosenAt = Util.getMeasuringTimeMs();
        // Paper and a soft click: the answer is "written down".
        client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.15f, 0.9f));
        client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK.value(), 1.3f, 0.35f));
    }

    /** Sends the chosen answer once its press animation has played. */
    private void sendChoice() {
        if (sent || chosen < 0 || Util.getMeasuringTimeMs() - chosenAt < SEND_DELAY) return;
        sent = true;
        Option o = options.get(chosen);
        if (CLOSE.equals(o.id())) { close(); return; }
        if (!CONTINUE.equals(o.id())) lastReply = o.text();
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeVarInt(line.entityId());
        buf.writeString(line.lineId());
        buf.writeString(o.id());
        ClientPlayNetworking.send(NpcStudioMod.CHOOSE, buf);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (closeHit != null && canLeave() && closeHit.contains(mouseX, mouseY)) { close(); return true; }
        if (!revealed) { revealed = true; return true; }
        for (Hit h : hits) if (h.contains(mouseX, mouseY)) { choose(h.option()); return true; }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int index = keyCode - GLFW.GLFW_KEY_1;
        if (index >= 0 && index < Math.min(9, options.size())) { choose(options.get(index)); return true; }
        if (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER) {
            if (!revealed) revealed = true;
            else {
                List<Option> open = options.stream().filter(o -> o.locked() == null).toList();
                if (open.size() == 1) choose(open.get(0));
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        scroll -= (int) Math.signum(amount);
        return true;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        layout();
        // Darken only the right edge of the world, under the column, so the bars read well.
        int shade = colX() - 30;
        for (int i = 0; i < 48; i++) {
            int x0 = shade + (width - shade) * i / 48, x1 = shade + (width - shade) * (i + 1) / 48;
            if (x1 > x0) ctx.fill(x0, 0, x1, height, Math.min(0x90, i * 0x90 / 24) << 24);
        }
        int fx = frameX(), fw = frameW();
        UiSprites.nineSlice(ctx, UiSprites.FRAME, fx, frameY, fw, frameH, SLICE_L, SLICE_T, SLICE_R, SLICE_B, k());

        drawText(ctx);
        drawPortrait(ctx, mouseX, mouseY);
        drawPlate(ctx);

        int closeSize = Math.max(12, Math.round(fw * 0.06f));
        closeHit = new Hit(fx + fw - closeSize - Math.round(8 * k()), frameY - closeSize / 3, closeSize, closeSize, null);
        if (canLeave()) UiSprites.draw(ctx, UiSprites.CLOSE, closeHit.x(), closeHit.y(), closeSize, closeSize);

        if (revealed) drawAnswers(ctx, mouseX, mouseY);
        else ctx.drawText(textRenderer, Text.literal("Нажмите, чтобы пропустить"), colX() + 4, answersY + 4, HINT, true);
        sendChoice();
    }

    /** The NPC line inside the frame, typed out letter by letter; the wheel scrolls long texts. */
    private void drawText(DrawContext ctx) {
        int tx = textX(), ty = frameY + Math.round(FRAME_TOP * k()), th = frameH - Math.round((FRAME_TOP + FRAME_BOTTOM) * k());
        if (line.checkResult() != 0) {
            int icon = 11;
            boolean ok = line.checkResult() == 1;
            UiSprites.draw(ctx, ok ? UiSprites.SUCCESS : UiSprites.FAILURE, tx, ty - 1, icon, icon);
            ctx.drawText(textRenderer, Text.literal(line.checkLabel() + " — " + (ok ? "Успех" : "Провал")), tx + icon + 4, ty + 1, ok ? 0xFF9BD17A : 0xFFE07A5F, true);
            ty += icon + 3;
            th -= icon + 3;
        }

        int budget = revealed ? Integer.MAX_VALUE : (int) ((Util.getMeasuringTimeMs() - opened) / MS_PER_CHAR);
        if (!revealed && budget >= codepoints(body)) revealed = true;
        if (!revealed) speak(budget);

        int visible = Math.max(1, th / LINE), maxScroll = Math.max(0, rows.size() - visible);
        // While typing, follow the newest text; afterwards the player scrolls freely.
        if (!revealed) scroll = maxScroll;
        scroll = MathHelper.clamp(scroll, 0, maxScroll);
        int[] left = {budget};
        for (int i = 0; i < rows.size(); i++) {
            boolean shown = i >= scroll && i < scroll + visible;
            OrderedText row = rows.get(i);
            if (i < replyRows) { if (shown) ctx.drawText(textRenderer, row, tx, ty + (i - scroll) * LINE, REPLY, false); continue; }
            if (shown) ctx.drawText(textRenderer, limit(row, left), tx, ty + (i - scroll) * LINE, TEXT, false);
            else consume(row, left);
        }
        if (maxScroll > 0) {
            int sx = tx + textW() - 4, sw = Math.max(5, Math.round(16 * k()));
            UiSprites.draw(ctx, UiSprites.SCROLLBAR, sx, ty, sw, th);
        }
    }

    private void drawPortrait(DrawContext ctx, int mouseX, int mouseY) {
        int x = portraitX(), y = portraitY(), w = portraitW(), h = portraitH();
        int inset = Math.round(w * 0.085f), ix = x + inset, iy = y + inset, iw = w - 2 * inset, ih = h - 2 * inset;
        ctx.fill(ix, iy, ix + iw, iy + ih, 0xFF1A1613);
        Entity speakerEntity = client.world == null || line.speakerEntity() < 0 ? null : client.world.getEntityById(line.speakerEntity());
        if (line.narration() || speakerEntity != null && speakerEntity.isInvisible()) { // narrator or an invisible NPC: a scroll
            int s = Math.round(iw * 0.72f);
            UiSprites.draw(ctx, UiSprites.SCROLL_ICON, ix + (iw - s) / 2, iy + (ih - s) / 2, s, s);
        } else {
            Entity entity = speakerEntity;
            if (entity instanceof LivingEntity living) {
                boolean nameVisible = living.isCustomNameVisible();
                living.setCustomNameVisible(false); // no name tag inside the frame
                try {
                    int size = Math.round(iw * 0.78f), cx = ix + iw / 2, feet = iy + 4 + (int) (size * living.getHeight());
                    ctx.enableScissor(ix, iy, ix + iw, iy + ih);
                    InventoryScreen.drawEntity(ctx, cx, feet, size, cx - mouseX, iy + ih / 3f - mouseY, living);
                    ctx.disableScissor();
                } finally {
                    living.setCustomNameVisible(nameVisible);
                }
            }
        }
        UiSprites.draw(ctx, UiSprites.PORTRAIT, x, y, w, h);
    }

    /** Name plate next to the portrait, in the speaker's colour. */
    private void drawPlate(DrawContext ctx) {
        if (line.narration() || line.speaker().isBlank()) return;
        Text name = Text.literal(line.speaker().toUpperCase()).styled(s -> s.withBold(true).withColor(brighten(accent) & 0xFFFFFF));
        int h = PLATE_H, w = textRenderer.getWidth(name) + 30;
        int x = portraitX() + portraitW() + 4, y = plateY();
        UiSprites.nineSlice(ctx, UiSprites.PLATE, x, y, w, h, 40, 22, 40, 22, h / (float) UiSprites.PLATE.h());
        ctx.drawText(textRenderer, name, x + 15, y + (h - 8) / 2, 0xFFFFFFFF, true);
    }

    /**
     * Answers at the bottom of the column: dark bars, gold under the cursor, red when locked. They slide in one by
     * one, grow a little and lean towards the centre under the cursor (with a tick), squeeze and flash when chosen.
     */
    private void drawAnswers(DrawContext ctx, int mouseX, int mouseY) {
        hits.clear();
        long now = Util.getMeasuringTimeMs();
        float dt = Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        if (revealedAt < 0) revealedAt = now;
        if (hoverAnim == null || hoverAnim.length != options.size()) hoverAnim = new float[options.size()];
        int ax = colX(), aw = colW();
        float scale = BAR_MIN_H / (float) UiSprites.BAR.h();
        int textLeft = Math.round(BAR_L * scale) + 4, icon = BAR_MIN_H - 6;
        int y = answersY, hoverNow = -1;
        float fadeOthers = chosen < 0 ? 0f : Tween.outCubic((now - chosenAt) / 150f);
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            List<OrderedText> rows = answerRows.get(i);
            int bh = barHeight(rows.size());
            Hit hit = new Hit(ax, y, aw, bh, o);
            boolean hover = !waiting && o.locked() == null && hit.contains(mouseX, mouseY);
            if (hover) hoverNow = i;
            boolean picked = i == chosen;
            hoverAnim[i] = Tween.approach(hoverAnim[i], hover || picked ? 1f : 0f, dt, 18f);
            float h = hoverAnim[i];
            float enter = Tween.outCubic((now - revealedAt - i * 45L) / 220f);
            float alpha = enter * (picked ? 1f : 1f - 0.65f * fadeOthers);
            float slide = (1f - enter) * 18f - 4f * h;                       // in from the right, lean left on hover
            float s = (1f + 0.025f * h) * (picked ? Tween.press(now - chosenAt, 0.05f) : 1f);
            int fy = y;
            var m = ctx.getMatrices();
            m.push();
            m.translate(slide, 0, 0);
            Tween.scaled(ctx, ax + aw / 2f, fy + bh / 2f, s, () -> {
                UiSprites.Sprite bar = o.locked() != null ? UiSprites.BAR_LOCKED : hover || picked ? UiSprites.BAR_HOVER : UiSprites.BAR;
                RenderSystem.setShaderColor(1f, 1f, 1f, alpha);
                UiSprites.nineSlice(ctx, bar, ax, fy, aw, bh, BAR_L, BAR_T, BAR_R, BAR_B, scale);
                int ix = ax + aw - Math.round(BAR_R * scale) - 2 - icon, iy = fy + (bh - icon) / 2;
                for (UiSprites.Sprite sp : icons(o)) { UiSprites.draw(ctx, sp, ix, iy, icon, icon); ix -= icon + 2; }
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
                if (picked) { // a quick golden flash over the chosen bar
                    float flash = 1f - Tween.clamp((now - chosenAt) / 260f);
                    if (flash > 0) ctx.fill(ax + 4, fy + 2, ax + aw - 4, fy + bh - 2, (int) (flash * 90) << 24 | 0xFFE6A8);
                }
                if (alpha > 0.1f) {
                    int color = o.locked() != null ? LOCKED : hover || picked ? OPTION_HOVER : o.chosen() || waiting ? OPTION_CHOSEN : OPTION;
                    color = (int) (alpha * 255) << 24 | color & 0xFFFFFF;
                    int ty = fy + (bh - rows.size() * LINE) / 2 + 1;
                    for (int r = 0; r < rows.size(); r++) ctx.drawText(textRenderer, rows.get(r), ax + textLeft, ty + r * LINE, color, true);
                }
            });
            m.pop();
            if (o.locked() == null) hits.add(hit);
            y += bh + GAP;
        }
        // A short tick when the cursor moves onto another answer; higher for lower answers, like a scale.
        if (hoverNow >= 0 && hoverNow != lastHover)
            client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.5f + 0.06f * hoverNow, 0.3f));
        lastHover = hoverNow;
    }

    /** Lock for locked answers, dice for skill checks, eye for answers chosen before (right to left). */
    private static List<UiSprites.Sprite> icons(Option o) {
        List<UiSprites.Sprite> list = new ArrayList<>();
        if (o.locked() != null) list.add(UiSprites.LOCK);
        if (o.chance() >= 0) list.add(UiSprites.DICE);
        if (o.chosen() && o.locked() == null) list.add(UiSprites.SEEN);
        return list;
    }

    private static int barHeight(int rows) { return Math.max(BAR_MIN_H, rows * LINE + 10); }

    private void speak(int budget) {
        if (voice == null || budget / VOICE_EVERY == voiced) return;
        voiced = budget / VOICE_EVERY;
        float pitch = 0.9f + (float) Math.random() * 0.25f;
        client.getSoundManager().play(PositionedSoundInstance.master(voice, pitch, 0.35f));
    }

    private static Text answerText(Option o, int index) {
        MutableText t = Text.literal((index + 1) + ". ");
        if (CONTINUE.equals(o.id()) || CLOSE.equals(o.id())) return t.append(o.text());
        t.append(Markup.parse(quote(o.text()), Style.EMPTY));
        if (o.locked() != null) t.append(Text.literal("  (" + o.locked() + ")").styled(s -> s.withItalic(true)));
        return t;
    }

    // ------------------------------------------------------------------ helpers

    /** Wraps speech in «» unless it is an action in brackets, already quoted, or a skill check. */
    private static String quote(String s) {
        String t = s.strip();
        if (t.isEmpty() || t.startsWith("(") || t.startsWith("«") || t.startsWith("\"") || t.startsWith("*")) return t;
        if (t.startsWith("[")) { // "[Убеждение 60%] Отдай ключ" → keep the tag outside the quotes
            int end = t.indexOf(']');
            if (end > 0 && end + 1 < t.length() && t.substring(0, end).contains("%")) return t.substring(0, end + 1) + " " + quote(t.substring(end + 1));
        }
        return "«" + t + "»";
    }

    /** Speaker colours are often dark; lighten them so the name reads on the plate. */
    private static int brighten(int argb) {
        int r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
        r = r + (255 - r) / 3; g = g + (255 - g) / 3; b = b + (255 - b) / 3;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int codepoints(Text text) {
        int[] n = {0};
        text.asOrderedText().accept((index, style, cp) -> { n[0]++; return true; });
        return n[0];
    }

    /** Draws only as many characters as the typewriter budget allows. */
    private static OrderedText limit(OrderedText line, int[] budget) {
        return visitor -> line.accept((index, style, cp) -> budget[0]-- > 0 && visitor.accept(index, style, cp));
    }

    private static void consume(OrderedText line, int[] budget) {
        line.accept((index, style, cp) -> { budget[0]--; return true; });
    }

    @Override
    public void close() {
        // Esc, ✕ or "Закончить разговор": tell the server. (A close requested by the server does not come here.)
        ClientPlayNetworking.send(NpcStudioMod.CLOSE_DIALOGUE, PacketByteBufs.empty());
        super.close();
    }

    /**
     * Esc and ✕ leave the conversation only in creative mode (for building and testing); otherwise the player
     * finishes the talk through its answers.
     */
    private boolean canLeave() { return client != null && client.player != null && client.player.isCreative(); }

    @Override
    public boolean shouldCloseOnEsc() { return canLeave(); }

    @Override
    public boolean shouldPause() { return false; }
}
