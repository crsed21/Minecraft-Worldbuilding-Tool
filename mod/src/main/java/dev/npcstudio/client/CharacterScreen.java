package dev.npcstudio.client;

import dev.npcstudio.NpcStudioMod;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Character window (key K): a card per skill (art from mod/art/skills-sheet.png) with its level bar below
 * (mod/art/skill-bar-sheet.png). A click on a card spends a free point on it; when the server confirms the new
 * level, the golden glow plays over the card ({@link SkillEffects}). Cards grow smoothly under the cursor with a soft
 * chime, squeeze and spring back when pressed, pop on a level-up and shake when a point cannot be spent.
 */
public final class CharacterScreen extends Screen {
    public record Skill(String id, String name, String group, String description, int level, int max) {}

    private record Rect(int x, int y, int w, int h, Skill skill) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private static final int GOLD = 0xFFE0B050, TEXT = 0xFFEADFC6, MUTED = 0xFFA89C86;
    private static final int MARGIN = 8, PAD = 14, HEADER = 18, FOOTER = 28, GAP = 8;
    /** Card cell height/width (the cards are portrait); the bar below is BAR_RATIO of the card width high, plus room for the marker. */
    private static final float CARD_RATIO = 1.36f, BAR_RATIO = 141f / 1224f;
    private static final int SLOTS = 10;
    /** Cell slots in bar_base.png (x, y, w, h), cut by mod/art/cut-skill-bar.py. */
    private static final int[][] SLOT = {{106, 28, 94, 94}, {215, 28, 92, 94}, {322, 28, 91, 94}, {426, 28, 91, 94}, {531, 28, 93, 94},
            {638, 28, 91, 94}, {743, 28, 89, 94}, {845, 28, 90, 94}, {948, 28, 91, 94}, {1053, 28, 84, 94}};

    private int points;
    private List<Skill> skills;
    private final List<Rect> cards = new ArrayList<>();
    private final Map<String, Rect> lastCards = new HashMap<>();
    private final SkillEffects effects = new SkillEffects();
    private Rect closeHit;
    private boolean waiting;
    private String message;
    private long messageUntil;
    /** Tween state per skill id: hover 0..1 and the times of the last press, level-up and refused click. */
    private final Map<String, Float> hover = new HashMap<>();
    private final Map<String, Long> pressedAt = new HashMap<>(), poppedAt = new HashMap<>(), deniedAt = new HashMap<>();
    private String lastHover;
    private long lastFrame = Util.getMeasuringTimeMs();

    public CharacterScreen(int points, List<Skill> skills) {
        super(Text.literal("Навыки"));
        this.points = points;
        this.skills = skills;
    }

    /** New data from the server (after opening or spending a point). A raised level starts the effect. */
    public void update(int points, List<Skill> skills) {
        Map<String, Integer> before = new HashMap<>();
        for (Skill s : this.skills) before.put(s.id(), s.level());
        for (Skill s : skills) {
            Integer old = before.get(s.id());
            Rect r = lastCards.get(s.id());
            if (old != null && s.level() > old && r != null) {
                effects.start(r.x() + r.w() / 2f, r.y() + r.h() * 0.45f, r.w());
                poppedAt.put(s.id(), Util.getMeasuringTimeMs());
                client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.35f, 0.45f));
                client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, 1.2f, 0.6f));
            }
        }
        this.points = points;
        this.skills = skills;
        this.waiting = false;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        renderBackground(ctx);
        cards.clear();
        long now = Util.getMeasuringTimeMs();
        float dt = Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        int n = Math.max(1, skills.size()), cols = Math.min(5, n), rows = (n + cols - 1) / cols;
        // Card size: as large as the screen allows, both in width and in height.
        int byW = (width - 2 * MARGIN - 2 * PAD - (cols - 1) * GAP) / cols;
        int byH = (int) ((height - 2 * MARGIN - HEADER - FOOTER - 2 * PAD - rows * (GAP + 6)) / (float) rows / (CARD_RATIO + BAR_RATIO));
        int cw = Math.max(40, Math.min(Math.min(byW, byH), 170)), ch = Math.round(cw * CARD_RATIO);
        int barH = Math.max(5, Math.round(cw * BAR_RATIO)), cellH = ch + 6 + barH;
        int gridW = cols * cw + (cols - 1) * GAP, gridH = rows * (cellH + GAP) - GAP;
        int pw = gridW + 2 * PAD, ph = HEADER + gridH + FOOTER + 2 * PAD, px = (width - pw) / 2, py = (height - ph) / 2;
        UiSprites.nineSlice(ctx, UiSprites.PORTRAIT, px, py, pw, ph, 46, 46, 46, 46, 0.22f);

        ctx.drawText(textRenderer, Text.literal("НАВЫКИ").styled(s -> s.withBold(true)), px + PAD + 2, py + PAD, GOLD, true);
        Text free = Text.literal(points > 0 ? "Свободных очков: " + points : "Свободных очков нет");
        ctx.drawText(textRenderer, free, px + pw - PAD - 16 - textRenderer.getWidth(free), py + PAD, points > 0 ? GOLD : MUTED, true);
        int close = 12;
        closeHit = new Rect(px + pw - close - 4, py + 4, close, close, null);
        UiSprites.draw(ctx, UiSprites.CLOSE, closeHit.x(), closeHit.y(), close, close);

        if (skills.isEmpty()) {
            ctx.drawText(textRenderer, Text.literal("В загруженных пакетах нет навыков."), px + PAD, py + PAD + HEADER, MUTED, false);
            return;
        }
        Skill hovered = null;
        int top = py + PAD + HEADER;
        for (int i = 0; i < skills.size(); i++) {
            Skill s = skills.get(i);
            int c = i % cols, r = i / cols;
            // The last row is centred when it is not full.
            int inRow = Math.min(cols, skills.size() - r * cols), rowLeft = px + PAD + (gridW - (inRow * cw + (inRow - 1) * GAP)) / 2;
            int x = rowLeft + c * (cw + GAP), y = top + r * (cellH + GAP);
            Rect card = new Rect(x, y, cw, ch, s);
            cards.add(card);
            lastCards.put(s.id(), card);
            boolean over = card.contains(mouseX, mouseY);
            if (over) hovered = s;
            // Hover grows the card smoothly (more when a point can go into it); press, pop and shake on top.
            float h = Tween.approach(hover.getOrDefault(s.id(), 0f), over ? (canSpend(s) ? 1f : 0.45f) : 0f, dt, 16f);
            hover.put(s.id(), h);
            float scale = (1f + 0.05f * h) * Tween.press(now - pressedAt.getOrDefault(s.id(), -1L), 0.07f)
                    * Tween.pop(now - poppedAt.getOrDefault(s.id(), -10_000L), 0.1f, 650);
            float shake = Tween.shake(now - deniedAt.getOrDefault(s.id(), -10_000L), 3f, 260);
            int fx = x;
            var m = ctx.getMatrices();
            m.push();
            m.translate(shake, 0, 0);
            Tween.scaled(ctx, x + cw / 2f, y + ch / 2f, scale, () -> drawCard(ctx, s, fx, y, cw, ch));
            m.pop();
            drawBar(ctx, s, x, y + ch + 6, cw, barH, now);
        }
        effects.render(ctx);
        // A soft chime when the cursor moves onto another card.
        String hoverId = hovered == null ? null : hovered.id();
        if (hoverId != null && !hoverId.equals(lastHover))
            client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                    0.95f + (float) Math.random() * 0.25f, 0.55f));
        lastHover = hoverId;

        // Description of the skill under the cursor (or a short message after a click).
        int dy = py + ph - PAD - FOOTER + 6;
        ctx.fill(px + PAD, dy - 4, px + pw - PAD, dy - 3, 0x44D6AA69);
        boolean showMessage = message != null && System.currentTimeMillis() < messageUntil;
        Text info = showMessage ? Text.literal(message)
                : hovered == null
                ? Text.literal(points > 0 ? "Нажмите на карточку навыка, чтобы вложить в него очко. Очки дают задания и разговоры." : "Наведите на навык, чтобы прочитать описание.")
                : Text.literal(hovered.name() + " " + hovered.level() + "/" + hovered.max() + ". " + hovered.description());
        int line = 0;
        for (OrderedText t : textRenderer.wrapLines(info, pw - 2 * PAD)) {
            if (line++ >= 2) break;
            ctx.drawText(textRenderer, t, px + PAD, dy + (line - 1) * 10, showMessage ? GOLD : hovered == null ? MUTED : TEXT, false);
        }
    }

    private boolean canSpend(Skill s) { return points > 0 && s.level() < s.max() && !waiting; }

    /** The skill's card, fitted into its cell (scaling is applied by the caller). */
    private void drawCard(DrawContext ctx, Skill s, int x, int y, int w, int h) {
        UiSprites.Sprite card = UiSprites.skillCard(s.id());
        // Fit the card into the cell keeping its proportions, bottom-aligned.
        float k = Math.min(w / (float) card.w(), h / (float) card.h());
        int dw = Math.round(card.w() * k), dh = Math.round(card.h() * k), dx = x + (w - dw) / 2, dy = y + h - dh;
        UiSprites.draw(ctx, card, dx, dy, dw, dh);
        if (card == UiSprites.SKILL_BLANK) {
            Text name = Text.literal(s.name());
            int tw = textRenderer.getWidth(name);
            float scale = Math.min(1f, dw * 0.52f / Math.max(1, tw));
            ctx.getMatrices().push();
            ctx.getMatrices().translate(dx + dw / 2f, dy + dh * 0.905f - 4 * scale, 0);
            ctx.getMatrices().scale(scale, scale, 1);
            ctx.drawText(textRenderer, name, -tw / 2, 0, 0xFFF1E2C4, true);
            ctx.getMatrices().pop();
            String initial = s.name().isBlank() ? "?" : s.name().substring(0, 1).toUpperCase();
            float big = dw / 28f;
            ctx.getMatrices().push();
            ctx.getMatrices().translate(dx + dw / 2f, dy + dh * 0.45f - 4 * big, 0);
            ctx.getMatrices().scale(big, big, 1);
            ctx.drawText(textRenderer, Text.literal(initial), -textRenderer.getWidth(initial) / 2, 0, 0xFF8C7650, false);
            ctx.getMatrices().pop();
        }
    }

    /**
     * Level bar: ten cells — filled up to the level, the last one bright with the marker above it; cells beyond the
     * skill's maximum are locked. Skills with a maximum above 10 fill the cells in proportion.
     */
    private void drawBar(DrawContext ctx, Skill s, int x, int y, int w, int h, long now) {
        UiSprites.draw(ctx, UiSprites.BAR_BASE, x, y, w, h);
        float k = w / (float) UiSprites.BAR_BASE.w();
        int filled = s.max() > SLOTS ? (int) Math.ceil(s.level() * SLOTS / (double) s.max()) : s.level();
        int open = s.max() > SLOTS ? SLOTS : Math.max(0, s.max());
        for (int i = 0; i < SLOTS; i++) {
            UiSprites.Sprite cell = i >= open ? UiSprites.CELL_LOCKED : i < filled - 1 ? UiSprites.CELL_FILLED : i == filled - 1 ? UiSprites.CELL_CURRENT : null;
            if (cell == null) continue;
            int[] sl = SLOT[i];
            int cx = x + Math.round(sl[0] * k), cy = y + Math.round(sl[1] * k), cw = Math.max(1, Math.round(sl[2] * k)), chh = Math.max(1, Math.round(sl[3] * k));
            // The cell that has just been filled grows in from small with an overshoot.
            long since = now - poppedAt.getOrDefault(s.id(), -10_000L);
            float grow = cell == UiSprites.CELL_CURRENT && since < 400 ? Math.max(0.05f, Tween.outBack(since / 400f)) : 1f;
            Tween.scaled(ctx, cx + cw / 2f, cy + chh / 2f, grow, () -> UiSprites.draw(ctx, cell, cx, cy, cw, chh));
        }
        if (filled > 0) {
            int[] sl = SLOT[Math.min(SLOTS, filled) - 1];
            int mw = Math.max(4, Math.round(sl[2] * k * 0.7f)), mh = Math.max(2, Math.round(mw * UiSprites.MARKER.h() / (float) UiSprites.MARKER.w()));
            int mx = x + Math.round((sl[0] + sl[2] / 2f) * k) - mw / 2;
            UiSprites.draw(ctx, UiSprites.MARKER, mx, y - mh + Math.round(sl[1] * k * 0.6f), mw, mh);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (closeHit != null && closeHit.contains(mouseX, mouseY)) { close(); return true; }
        for (Rect r : cards) {
            if (!r.contains(mouseX, mouseY)) continue;
            Skill s = r.skill();
            if (waiting) return true;
            if (points <= 0 || s.level() >= s.max()) {
                deniedAt.put(s.id(), Util.getMeasuringTimeMs());
                say(s.level() >= s.max() ? s.name() + " уже на максимуме." : "Нет свободных очков — их дают задания и разговоры.");
                client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_OFF, 0.7f));
                return true;
            }
            waiting = true;
            pressedAt.put(s.id(), Util.getMeasuringTimeMs());
            client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK.value(), 1.15f, 0.6f));
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeString(s.id());
            ClientPlayNetworking.send(NpcStudioMod.SPEND_SKILL, buf);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void say(String text) {
        message = text;
        messageUntil = System.currentTimeMillis() + 2000;
    }

    @Override
    public boolean shouldPause() { return false; }
}
