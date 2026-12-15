package dev.npcstudio.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.npcstudio.quest.JournalData;
import dev.npcstudio.quest.JournalService;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class JournalScreen extends Screen {
    private static final int BOOK_WIDTH = 656, BOOK_HEIGHT = 315, BOOK_TOP = 27;
    private static final int INK = 0x392216, MUTED = 0x674D35;
    private static final int ROW_HEIGHT = 27;
    private static final Rect SEARCH = new Rect(42, 82, 262, 20);
    private static final Rect LIST = new Rect(42, 108, 262, 202);
    private static final Rect TITLE = new Rect(352, 56, 253, 15);
    private static final Rect DETAILS = new Rect(352, 82, 262, 204);
    private static final Rect TRACK = new Rect(413, 294, 144, 32);
    private static final Rect CLOSE = new Rect(610, 47, 19, 18);
    private static final String COVER_PROFILE = "EEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEFJJJJJMNNNNNQQQQQQOONNNNNNNNNNNNNNNNNNNOOQQQQQONNNNKJJJJHFFFFEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEE";

    private enum Category {
        ACTIVE("active", "Активные", "tab_active_icon"),
        COMPLETED("finished", "Завершённые", "tab_completed_icon"),
        FAILED("failed", "Проваленные", "tab_failed_icon");

        final String id, label, icon;

        Category(String id, String label, String icon) {
            this.id = id;
            this.label = label;
            this.icon = icon;
        }
    }

    private record Rect(int x, int y, int w, int h) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private record Line(OrderedText text, String sprite, ItemStack item, int height) {}
    private final JournalData.View view = JournalClient.view;
    private TextFieldWidget search;
    private float scale, originX, originY;
    private long revealedAt;
    private boolean opened, trackPressed;
    private Rect dragging;

    public JournalScreen() {
        super(Text.literal("Журнал заданий"));
    }

    @Override protected void init() {
        scale = Math.min(width * .94f / BOOK_WIDTH, height * .94f / (BOOK_TOP + BOOK_HEIGHT));
        originX = (width - BOOK_WIDTH * scale) / 2;
        originY = (height - (BOOK_TOP + BOOK_HEIGHT) * scale) / 2;
        search = new TextFieldWidget(textRenderer, SEARCH.x + 21, SEARCH.y + 6, SEARCH.w - 27, 12,
                Text.literal("Поиск заданий"));
        search.setMaxLength(100);
        search.setDrawsBackground(false);
        search.setEditableColor(INK);
        search.setText(view.search);
        search.setChangedListener(value -> {
            view.search = value;
            view.listScroll = 0;
            restoreSelection(false);
        });
        addSelectableChild(search);

        if (!opened) {
            opened = true;
            if (!view.selected.isEmpty()) view.categorySelections.putIfAbsent(view.tab, view.selected);
            restoreSelection(true);
            play(SoundEvents.ITEM_BOOK_PAGE_TURN, .97f, .19f);
        }
    }

    private List<JournalData.Entry> filtered() {
        String query = view.search.toLowerCase(Locale.ROOT).strip();
        return JournalClient.entries.values().stream()
                .filter(entry -> entry.status.equals(view.tab) && entry.title.toLowerCase(Locale.ROOT).contains(query))
                .toList();
    }

    private JournalData.Entry selected() {
        var entry = JournalClient.entries.get(view.selected);
        return entry != null && entry.status.equals(view.tab) ? entry : null;
    }

    private void select(JournalData.Entry entry, boolean remember) {
        String id = entry == null ? "" : entry.id;
        if (!id.equals(view.selected)) {
            view.selected = id;
            view.detailScroll = 0;
            revealedAt = System.nanoTime();
        }
        if (entry != null && remember) view.categorySelections.put(view.tab, entry.id);
        JournalClient.read(entry);
    }

    private void restoreSelection(boolean showSelected) {
        var entries = filtered();
        String preferred = view.categorySelections.getOrDefault(view.tab, view.selected);
        int chosen = 0;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id.equals(preferred)) {
                chosen = i;
                break;
            }
        }
        select(entries.isEmpty() ? null : entries.get(chosen), view.search.isBlank());
        if (showSelected && !entries.isEmpty()) {
            int rowTop = chosen * ROW_HEIGHT;
            view.listScroll = Math.max(rowTop + ROW_HEIGHT - LIST.h, Math.min(view.listScroll, rowTop));
        }
    }

    public void updated(JournalData.Entry entry) {
        if (entry.id.equals(view.selected) && entry.status.equals(view.tab)) JournalClient.read(entry);
        else if (selected() == null) restoreSelection(false);
    }

    @Override public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        double mx = (mouseX - originX) / scale;
        double my = (mouseY - originY) / scale;
        c.fill(0, 0, width, height, 0x85000000);
        pushBook(c);
        Category hovered = drawTabs(c, mx, my);
        JournalSprites.book(c, "book", 0, BOOK_TOP, BOOK_WIDTH, BOOK_HEIGHT);
        center(c, "Журнал заданий", LIST.x, 57, LIST.w, INK);
        JournalSprites.book(c, "divider", LIST.x, 73, LIST.w, 3);
        c.fill(SEARCH.x, SEARCH.y, SEARCH.x + SEARCH.w, SEARCH.y + SEARCH.h, 0x286C472C);
        JournalSprites.book(c, "search_icon", SEARCH.x + 4, SEARCH.y + 3, 14, 14);
        if (search.getText().isEmpty() && !search.isFocused()) {
            c.drawText(textRenderer, "Поиск заданий…", SEARCH.x + 21, SEARCH.y + 6, MUTED, false);
        } else {
            search.render(c, (int) mx, (int) my, delta);
        }
        JournalSprites.book(c, "close", CLOSE.x, CLOSE.y, CLOSE.w, CLOSE.h);
        var entries = filtered();
        String rowTooltip = drawList(c, entries, mx, my);
        var entry = selected();
        if (entry == null) {
            center(c, "Нет выбранного задания", DETAILS.x, 96, DETAILS.w, MUTED);
        } else {
            drawDetails(c, entry, mx, my);
        }
        c.getMatrices().pop();
        if (hovered != null) c.drawTooltip(textRenderer, Text.literal(hovered.label), mouseX, mouseY);
        else if (rowTooltip != null) titleTooltip(c, rowTooltip, mouseX, mouseY);
        else if (entry != null && TITLE.contains(mx, my) && textRenderer.getWidth(entry.title) > TITLE.w) {
            titleTooltip(c, entry.title, mouseX, mouseY);
        }
    }

    private void titleTooltip(DrawContext c, String label, int x, int y) {
        c.drawOrderedTooltip(textRenderer, textRenderer.wrapLines(Text.literal(label), Math.max(40, width - 36)), x, y);
    }

    private void pushBook(DrawContext c) {
        c.getMatrices().push();
        c.getMatrices().translate(originX, originY, 0);
        c.getMatrices().scale(scale, scale, 1);
    }

    private void clip(DrawContext c, Rect area) {
        c.getMatrices().pop();
        c.enableScissor(Math.round(originX + area.x * scale), Math.round(originY + area.y * scale),
                Math.round(originX + (area.x + area.w) * scale), Math.round(originY + (area.y + area.h) * scale));
        pushBook(c);
    }

    private Rect tab(Category category) {
        return new Rect(254 + 50 * category.ordinal(), view.tab.equals(category.id) ? 2 : 5, 48, 44);
    }

    private Category tabAt(double x, double y) {
        for (Category category : Category.values()) {
            Rect area = tab(category);
            if (area.contains(x, y) && y < BOOK_TOP + COVER_PROFILE.charAt((int) x - 254) - 'A') return category;
        }
        return null;
    }

    private Category drawTabs(DrawContext c, double mx, double my) {
        Category hovered = tabAt(mx, my);
        for (Category category : Category.values()) {
            Rect area = tab(category);
            boolean active = view.tab.equals(category.id);
            JournalSprites.book(c, active ? "tab_selected" : "tab_plain", area.x, area.y, area.w, area.h);
            JournalSprites.book(c, category.icon, area.x + 15, area.y + 5, 18, 18);
            if (JournalClient.entries.values().stream().anyMatch(e -> e.status.equals(category.id) && e.unread)) {
                c.fill(area.x + 36, area.y + 8, area.x + 39, area.y + 11, 0xFFB57114);
            }
        }
        return hovered;
    }

    private int listLimit(List<JournalData.Entry> entries) {
        return Math.max(0, entries.size() * ROW_HEIGHT - LIST.h);
    }

    private String drawList(DrawContext c, List<JournalData.Entry> entries, double mx, double my) {
        if (entries.isEmpty()) {
            center(c, view.search.isBlank() ? "Нет заданий" : "Ничего не найдено", LIST.x, 123, LIST.w, MUTED);
            return null;
        }
        int limit = listLimit(entries);
        view.listScroll = clamp(view.listScroll, limit);
        clip(c, LIST);
        String tooltip = null;
        int first = view.listScroll / ROW_HEIGHT;
        for (int i = first; i < entries.size(); i++) {
            int y = LIST.y + i * ROW_HEIGHT - view.listScroll;
            if (y >= LIST.y + LIST.h) break;
            var entry = entries.get(i);
            Rect row = new Rect(LIST.x, y, LIST.w - 7, ROW_HEIGHT);
            boolean hover = LIST.contains(mx, my) && row.contains(mx, my);
            if (entry.id.equals(view.selected)) {
                JournalSprites.book(c, "highlight", row.x, row.y, row.w, row.h - 2);
            } else if (hover) {
                c.fill(row.x, row.y, row.x + row.w, row.y + row.h - 2, 0x30775B30);
            }
            ItemStack stack = entry.objectives.stream().map(o -> objectiveItem(o.text))
                    .filter(item -> !item.isEmpty()).findFirst().orElse(ItemStack.EMPTY);
            if (!stack.isEmpty()) c.drawItem(stack, row.x + 6, y + 5);
            else c.drawText(textRenderer, entry.type.equals("main") ? "!" : "?", row.x + 11, y + 9, MUTED, false);
            int titleWidth = row.w - 53;
            c.drawText(textRenderer, shorten(entry.title, titleWidth), row.x + 28, y + 9, INK, false);
            if (entry.id.equals(JournalClient.tracked)) c.drawText(textRenderer, "✓", row.x + row.w - 20, y + 9, INK, false);
            if (entry.unread) c.fill(row.x + row.w - 8, y + 11, row.x + row.w - 4, y + 15, 0xFFB57114);
            if (hover && textRenderer.getWidth(entry.title) > titleWidth) tooltip = entry.title;
        }
        c.disableScissor();
        scrollbar(c, LIST, view.listScroll, limit);
        return tooltip;
    }

    private void drawDetails(DrawContext c, JournalData.Entry entry, double mx, double my) {
        double t = revealedAt == 0 ? 1 : Math.min(1, (System.nanoTime() - revealedAt) / 100_000_000.0);
        float opacity = (float) (t * t * (3 - 2 * t));
        int ink = INK | Math.max(4, (int) (opacity * 255)) << 24;
        c.drawText(textRenderer, shorten(entry.title, TITLE.w), TITLE.x, TITLE.y, ink, false);
        JournalSprites.book(c, "divider", DETAILS.x, 73, DETAILS.w, 3);
        var lines = details(entry);
        int limit = detailLimit(lines);
        view.detailScroll = clamp(view.detailScroll, limit);
        clip(c, DETAILS);
        int y = DETAILS.y - view.detailScroll;
        for (Line line : lines) {
            if (y >= DETAILS.y + DETAILS.h) break;
            if (y + line.height > DETAILS.y) {
                RenderSystem.setShaderColor(1, 1, 1, opacity);
                if (line.sprite.equals("divider")) {
                    JournalSprites.book(c, "divider", DETAILS.x, y + 4, DETAILS.w - 9, 2);
                } else {
                    if (!line.item.isEmpty()) c.drawItem(line.item, DETAILS.x, y);
                    if (line.sprite.equals("failed")) c.drawText(textRenderer, "×", DETAILS.x + 2, y + 2, ink, false);
                    else if (!line.sprite.isEmpty()) JournalSprites.book(c, line.sprite, DETAILS.x, y + 2, 10, 10);
                    int textX = DETAILS.x + (!line.item.isEmpty() ? 20 : line.sprite.isEmpty() ? 0 : 14);
                    c.drawText(textRenderer, line.text, textX, y + 2, ink, false);
                }
                RenderSystem.setShaderColor(1, 1, 1, 1);
            }
            y += line.height;
        }
        c.disableScissor();
        scrollbar(c, DETAILS, view.detailScroll, limit);
        boolean active = entry.status.equals("active");
        boolean tracked = entry.id.equals(JournalClient.tracked);
        if (!active) RenderSystem.setShaderColor(.72f, .72f, .72f, 1);
        String button = active && trackPressed ? "pressed" : (tracked || active && TRACK.contains(mx, my)) ? "hover" : "button";
        JournalSprites.book(c, button, TRACK.x, TRACK.y, TRACK.w, TRACK.h);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        String label = tracked ? "Отслеживается ✓" : "Отслеживать";
        center(c, label, TRACK.x, TRACK.y + 12, TRACK.w, active ? 0xFFF1D8 : 0xD5BA98);
    }

    private List<Line> details(JournalData.Entry entry) {
        var lines = new ArrayList<Line>();
        if (!entry.objectives.isEmpty()) {
            header(lines, entry.status.equals("active") ? "Текущая цель" : "Цели");
            var current = entry.objectives.stream().filter(o -> !o.state.equals("complete")).findFirst()
                    .orElse(entry.objectives.get(0));
            addGoal(lines, current);
            for (var objective : entry.objectives) if (objective != current) addGoal(lines, objective);
        }
        if (!entry.description.isBlank()) {
            section(lines, "Описание");
            wrap(lines, entry.description, "", ItemStack.EMPTY);
        }
        if (!entry.reward.isBlank()) {
            section(lines, "Награда");
            for (String reward : entry.reward.split(" • ")) {
                int separator = reward.indexOf(" ×");
                ItemStack item = separator < 0 ? ItemStack.EMPTY : item(reward.substring(0, separator));
                wrap(lines, item.isEmpty() ? reward : item.getName().getString() + reward.substring(separator), "", item);
            }
        }
        if (!entry.history.isEmpty()) {
            section(lines, "История обновлений");
            for (var update : entry.history) {
                wrap(lines, "День " + (update.time / 24000 + 1) + ": " + update.text, "", ItemStack.EMPTY);
            }
        }
        return lines;
    }

    private void addGoal(List<Line> lines, JournalData.Objective goal) {
        String sprite = switch (goal.state) {
            case "complete" -> "check";
            case "failed" -> "failed";
            default -> "empty";
        };
        ItemStack stack = objectiveItem(goal.text);
        String label = stack.isEmpty() ? goal.text : "Собрать " + stack.getName().getString();
        wrap(lines, label + "  " + goal.current + "/" + goal.required, sprite, ItemStack.EMPTY);
    }

    private void section(List<Line> lines, String title) {
        if (!lines.isEmpty()) lines.add(new Line(OrderedText.EMPTY, "divider", ItemStack.EMPTY, 12));
        header(lines, title);
    }

    private void header(List<Line> lines, String title) {
        lines.add(new Line(Text.literal(title).formatted(Formatting.BOLD).asOrderedText(), "", ItemStack.EMPTY, 15));
    }

    private void wrap(List<Line> lines, String text, String sprite, ItemStack stack) {
        boolean first = true;
        for (var line : textRenderer.wrapLines(Text.literal(text), DETAILS.w - 28)) {
            lines.add(new Line(line, first ? sprite : "", first ? stack : ItemStack.EMPTY,
                    first && !stack.isEmpty() ? 18 : 13));
            first = false;
        }
    }

    private static ItemStack objectiveItem(String text) {
        return text.startsWith("Собрать ") ? item(text.substring("Собрать ".length())) : ItemStack.EMPTY;
    }

    private static ItemStack item(String name) {
        Identifier id = Identifier.tryParse(name);
        return id != null && Registries.ITEM.containsId(id) ? new ItemStack(Registries.ITEM.get(id)) : ItemStack.EMPTY;
    }

    private int detailLimit(List<Line> lines) {
        return Math.max(0, lines.stream().mapToInt(Line::height).sum() - DETAILS.h);
    }

    private int detailLimit() {
        var entry = selected();
        return entry == null ? 0 : detailLimit(details(entry));
    }

    private static int clamp(int value, int max) { return Math.max(0, Math.min(value, max)); }

    private int thumbHeight(Rect area, int max) { return Math.max(12, area.h * area.h / (area.h + max)); }

    private void scrollbar(DrawContext c, Rect area, int scroll, int max) {
        if (max <= 0) return;
        int x = area.x + area.w - 5;
        int size = thumbHeight(area, max);
        int y = area.y + (area.h - size) * scroll / max;
        c.fill(x, area.y, x + 4, area.y + area.h, 0x24764B2A);
        c.fill(x, y, x + 4, y + size, 0xA0764B2A);
    }

    private void seek(Rect area, double y, int max) {
        int size = thumbHeight(area, max);
        int value = clamp((int) ((y - area.y - size / 2.0) * max / Math.max(1, area.h - size)), max);
        if (area == LIST) view.listScroll = value;
        else view.detailScroll = value;
    }

    private String shorten(String text, int max) {
        return textRenderer.getWidth(text) <= max ? text : textRenderer.trimToWidth(text, max - textRenderer.getWidth("…")) + "…";
    }

    private void center(DrawContext c, String label, int x, int y, int w, int color) {
        c.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y, color, false);
    }

    private void play(SoundEvent event, float pitch, float volume) {
        if (client != null) client.getSoundManager().play(PositionedSoundInstance.master(event, pitch, volume));
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button != 0) return false;
        double mx = (x - originX) / scale, my = (y - originY) / scale;
        if (CLOSE.contains(mx, my)) { close(); return true; }
        Category tab = tabAt(mx, my);
        if (tab != null && tab.id.equals(view.tab)) return true;
        if (SEARCH.contains(mx, my)) {
            setFocused(search);
            search.mouseClicked(mx, my, button);
            return true;
        }
        setFocused(null);
        if (tab != null) {
            view.tab = tab.id;
            view.listScroll = 0;
            view.detailScroll = 0;
            restoreSelection(true);
            revealedAt = System.nanoTime();
            play(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.11f, .17f);
            return true;
        }
        if (LIST.contains(mx, my)) {
            var entries = filtered();
            int limit = listLimit(entries);
            if (mx >= LIST.x + LIST.w - 7) {
                if (limit > 0) { dragging = LIST; seek(LIST, my, limit); }
                return true;
            }
            int index = ((int) (my - LIST.y) + clamp(view.listScroll, limit)) / ROW_HEIGHT;
            if (index < entries.size() && !entries.get(index).id.equals(view.selected)) {
                select(entries.get(index), true);
                play(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.45f, .075f);
            }
            return true;
        }
        if (DETAILS.contains(mx, my) && mx >= DETAILS.x + DETAILS.w - 7) {
            int limit = detailLimit();
            if (limit > 0) { dragging = DETAILS; seek(DETAILS, my, limit); }
            return true;
        }
        var entry = selected();
        if (entry != null && entry.status.equals("active") && TRACK.contains(mx, my)) {
            if (!trackPressed) {
                trackPressed = true;
                JournalClient.action("track", entry.id.equals(JournalClient.tracked) ? "" : entry.id);
            }
            return true;
        }
        return false;
    }

    public void trackingChanged(String previous, String current) {
        if (!current.isEmpty() && !current.equals(previous)) {
            play(SoundEvents.ITEM_BRUSH_BRUSHING_GENERIC, 1.6f, .11f);
        }
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != 0 || dragging == null) return false;
        seek(dragging, (y - originY) / scale, dragging == LIST ? listLimit(filtered()) : detailLimit());
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button != 0) return false;
        boolean handled = dragging != null || trackPressed;
        dragging = null;
        trackPressed = false;
        return handled;
    }

    @Override public boolean mouseScrolled(double x, double y, double amount) {
        double mx = (x - originX) / scale, my = (y - originY) / scale;
        int step = (int) Math.round(amount * 28);
        if (LIST.contains(mx, my)) view.listScroll = clamp(view.listScroll - step, listLimit(filtered()));
        else if (DETAILS.contains(mx, my)) view.detailScroll = clamp(view.detailScroll - step, detailLimit());
        else return false;
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE || (key == GLFW.GLFW_KEY_J && !search.isFocused())) {
            close();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override public void tick() { search.tick(); }

    @Override public void removed() {
        JournalClient.view = view;
        JournalClient.action("view", JournalService.JSON.toJson(view));
        super.removed();
    }

    @Override public boolean shouldPause() { return false; }
}
