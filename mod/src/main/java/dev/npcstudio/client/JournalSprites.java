package dev.npcstudio.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;
import java.util.HashMap;
import java.util.Map;

public final class JournalSprites {
    private static final Map<String, Identifier> TEXTURES = new HashMap<>();

    private record BookSprite(Identifier texture, int width, int height) {}

    private static final Map<String, BookSprite> BOOK = Map.ofEntries(
        Map.entry("book", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/book.png"), 878, 421)),
        Map.entry("button", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/button.png"), 398, 104)),
        Map.entry("hover", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/hover.png"), 398, 104)),
        Map.entry("pressed", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/pressed.png"), 398, 104)),
        Map.entry("close", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/close.png"), 112, 105)),
        Map.entry("empty", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/empty.png"), 90, 90)),
        Map.entry("check", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/check.png"), 90, 90)),
        Map.entry("highlight", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/highlight.png"), 1239, 78)),
        Map.entry("divider", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/divider.png"), 1248, 28)),
        Map.entry("tab_plain", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/tab_plain.png"), 28, 26)),
        Map.entry("tab_selected", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/tab_selected.png"), 28, 26)),
        Map.entry("tab_active_icon", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/tab_active_icon.png"), 16, 16)),
        Map.entry("tab_completed_icon", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/tab_completed_icon.png"), 16, 16)),
        Map.entry("tab_failed_icon", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/tab_failed_icon.png"), 16, 16)),
        Map.entry("search_icon", new BookSprite(new Identifier("npcstudio", "textures/gui/journal/book/search_icon.png"), 16, 16))
    );

    static void book(DrawContext context, String name, int x, int y, int w, int h) {
        BookSprite sprite = BOOK.get(name);
        RenderSystem.enableBlend();
        context.drawTexture(sprite.texture, x, y, w, h, 0, 0, sprite.width,
                sprite.height, sprite.width, sprite.height);
    }

    private JournalSprites() {}

    public static void frame(DrawContext context, int x, int y, int width, int height) {
        panel(context, "frame", x, y, width, height);
        draw(context, "crest", x + (width - 34) / 2, y - 13, 34, 36);
    }

    public static void panel(DrawContext context, String name, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) return;
        int textureWidth = 64;
        int textureHeight = 64;
        int borderX;
        int borderY;
        switch (name) {
            case "frame" -> { borderX = 20; borderY = 20; }
            case "panel" -> { borderX = 12; borderY = 12; }
            case "row", "selected", "failed" -> { borderX = 8; borderY = 5; textureHeight = 25; }
            case "tab", "tab_selected", "tab_failed" -> { borderX = 9; borderY = 8; textureHeight = 21; }
            case "scroll", "thumb" -> { borderX = 4; borderY = 5; textureWidth = 9; textureHeight = 32; }
            default -> { borderX = 7; borderY = 6; textureHeight = 19; }
        }

        int edgeX = Math.min(borderX, width / 2);
        int edgeY = Math.min(borderY, height / 2);
        int[] columns = {0, edgeX, width - edgeX, width};
        int[] rows = {0, edgeY, height - edgeY, height};
        int[] sourceX = {0, borderX, textureWidth - edgeX};
        int[] sourceY = {0, borderY, textureHeight - edgeY};
        int[] tileWidths = {edgeX, textureWidth - 2 * borderX, edgeX};
        int[] tileHeights = {edgeY, textureHeight - 2 * borderY, edgeY};

        RenderSystem.enableBlend();
        Identifier texture = texture(name);
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                for (int top = rows[row]; top < rows[row + 1]; top += tileHeights[row]) {
                    for (int left = columns[column]; left < columns[column + 1]; left += tileWidths[column]) {
                        int tileWidth = Math.min(tileWidths[column], columns[column + 1] - left);
                        int tileHeight = Math.min(tileHeights[row], rows[row + 1] - top);
                        region(context, texture, x + left, y + top, sourceX[column], sourceY[row],
                                tileWidth, tileHeight, textureWidth, textureHeight);
                    }
                }
            }
        }
    }

    public static void draw(DrawContext context, String name, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) return;
        RenderSystem.enableBlend();
        Identifier texture = texture(name);
        if (name.equals("divider")) {
            for (int left = 0; left < width; left += 32) {
                region(context, texture, x + left, y + (height - 8) / 2, 16, 0,
                        Math.min(32, width - left), 8, 64, 8);
            }
            if (width >= 16) {
                region(context, texture, x + (width - 16) / 2, y + (height - 8) / 2,
                        0, 0, 16, 8, 64, 8);
            }
            return;
        }

        int sourceWidth = name.equals("dot") ? 6 : name.equals("crest") ? 34 : 18;
        int sourceHeight = name.equals("dot") ? 9 : name.equals("crest") ? 36 : 18;
        double scale = Math.min((double) width / sourceWidth, (double) height / sourceHeight);
        int drawWidth = Math.max(1, (int) Math.round(sourceWidth * scale));
        int drawHeight = Math.max(1, (int) Math.round(sourceHeight * scale));
        context.drawTexture(texture, x + (width - drawWidth) / 2, y + (height - drawHeight) / 2,
                drawWidth, drawHeight, 0, 0, sourceWidth, sourceHeight, sourceWidth, sourceHeight);
    }

    private static Identifier texture(String name) {
        return TEXTURES.computeIfAbsent(name, key -> new Identifier("npcstudio", "textures/gui/journal/" + key + ".png"));
    }

    private static void region(DrawContext context, Identifier texture, int x, int y, int u, int v,
                               int width, int height, int textureWidth, int textureHeight) {
        context.drawTexture(texture, x, y, width, height, u, v, width, height, textureWidth, textureHeight);
    }
}
