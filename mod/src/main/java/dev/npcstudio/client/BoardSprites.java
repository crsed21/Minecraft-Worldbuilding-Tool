package dev.npcstudio.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import java.util.Map;

final class BoardSprites {
    private record Sprite(Identifier texture, int width, int height) {
        Sprite(String name, int width, int height) {
            this(new Identifier("npcstudio", "textures/gui/journal/board/" + name + ".png"), width, height);
        }
    }

    private static final Map<String, Sprite> SPRITES = Map.ofEntries(
        Map.entry("wood", new Sprite("wood", 1494, 994)),
        Map.entry("paper", new Sprite("paper", 963, 1372)),
        Map.entry("tab", new Sprite("tab", 145, 162)),
        Map.entry("tab_selected", new Sprite("tab_selected", 156, 165)),
        Map.entry("selected", new Sprite("selected", 213, 87)),
        Map.entry("button", new Sprite("button", 210, 100)),
        Map.entry("button_hover", new Sprite("button_hover", 210, 100)),
        Map.entry("button_pressed", new Sprite("button_pressed", 211, 100)),
        Map.entry("close", new Sprite("close", 151, 148)),
        Map.entry("search", new Sprite("search", 138, 151)),
        Map.entry("expand", new Sprite("expand", 55, 85)),
        Map.entry("collapse", new Sprite("collapse", 95, 59)),
        Map.entry("scroll", new Sprite("scroll", 54, 218)),
        Map.entry("thumb", new Sprite("thumb", 54, 111)),
        Map.entry("empty", new Sprite("empty", 121, 116)),
        Map.entry("check", new Sprite("check", 121, 117)),
        Map.entry("cross", new Sprite("cross", 122, 117)),
        Map.entry("track", new Sprite("track", 112, 152)),
        Map.entry("dot", new Sprite("dot", 57, 56)),
        Map.entry("main", new Sprite("main", 35, 130)),
        Map.entry("side", new Sprite("side", 97, 131)),
        Map.entry("back", new Sprite("back", 92, 101)),
        Map.entry("forward", new Sprite("forward", 92, 101)),
        Map.entry("divider", new Sprite("divider", 196, 12)),
        Map.entry("seal_done", new Sprite("seal_done", 167, 170)),
        Map.entry("seal_failed", new Sprite("seal_failed", 167, 170))
    );

    private BoardSprites() {}

    static boolean draw(DrawContext context, String name, int x, int y, int w, int h) {
        Sprite sprite = SPRITES.get(name);
        if (sprite == null || w <= 0 || h <= 0) return false;
        double scale = Math.min((double) w / sprite.width, (double) h / sprite.height);
        int dw = Math.max(1, (int) Math.round(sprite.width * scale));
        int dh = Math.max(1, (int) Math.round(sprite.height * scale));
        region(context, sprite, x + (w - dw) / 2, y + (h - dh) / 2, dw, dh,
                0, 0, sprite.width, sprite.height);
        return true;
    }

    static void panel(DrawContext context, String name, int x, int y, int w, int h) {
        Sprite sprite = SPRITES.get(name);
        if (w <= 0 || h <= 0 || sprite == null) return;
        boolean paper = name.equals("paper");
        int sx = sprite.width / (paper ? 7 : 6);
        int sy = sprite.height / (paper ? 7 : 5);
        double scale = Math.min(Math.min((double) w / sprite.width, (double) h / sprite.height),
                (name.equals("wood") || paper) ? 0.35 : 0.25);
        int dx = Math.max(1, (int) (sx * scale));
        int dy = Math.max(1, (int) (sy * scale));
        int centerSource = paper ? sprite.width / 5 : 0;
        int centerDest = paper ? Math.max(1, (int) (centerSource * scale)) : 0;
        int[] u = {0, sx, (sprite.width - centerSource) / 2, (sprite.width + centerSource) / 2,
                sprite.width - sx, sprite.width};
        int[] xs = {0, dx, (w - centerDest) / 2, (w + centerDest) / 2, w - dx, w};
        int[] v = {0, sy, sprite.height - sy, sprite.height};
        int[] ys = {0, dy, h - dy, h};
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 5; col++) {
                region(context, sprite, x + xs[col], y + ys[row], xs[col + 1] - xs[col],
                        ys[row + 1] - ys[row], u[col], v[row], u[col + 1] - u[col], v[row + 1] - v[row]);
            }
        }
    }

    private static void region(DrawContext context, Sprite sprite, int x, int y, int w, int h,
                               int u, int v, int sw, int sh) {
        if (w <= 0 || h <= 0 || sw <= 0 || sh <= 0) return;
        RenderSystem.enableBlend();
        context.drawTexture(sprite.texture, x, y, w, h, u, v, sw, sh, sprite.width, sprite.height);
    }
}
