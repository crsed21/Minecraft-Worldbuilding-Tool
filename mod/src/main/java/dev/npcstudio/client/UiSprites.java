package dev.npcstudio.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/**
 * Dialogue UI textures cut from mod/art/dialogue-ui-sheet.png (see mod/art/cut-sprites.cjs).
 * Sizes are the PNG sizes in pixels; textures are drawn scaled into GUI coordinates.
 */
public final class UiSprites {
    public record Sprite(Identifier id, int w, int h) {}

    private static Sprite of(String name, int w, int h) {
        return new Sprite(new Identifier("npcstudio", "textures/gui/dialogue/" + name + ".png"), w, h);
    }

    public static final Sprite FRAME = of("frame_large", 1067, 431);
    public static final Sprite PORTRAIT = of("frame_square", 325, 303);
    public static final Sprite PLATE = of("plate", 334, 86);
    public static final Sprite BAR = of("bar_dark", 887, 102);
    public static final Sprite BAR_HOVER = of("bar_gold", 889, 104);
    public static final Sprite BAR_LOCKED = of("bar_red", 889, 104);
    public static final Sprite CLOSE = of("button_cross", 93, 93);
    public static final Sprite SCROLL_ICON = of("icon_scroll", 85, 81);
    public static final Sprite SCROLLBAR = of("scrollbar", 61, 321);
    // icon tiles and speech bubbles (dialogue-icons-sheet.png)
    public static final Sprite LOCK = of("tile_lock", 251, 253);
    public static final Sprite DICE = of("tile_dice", 255, 252);
    public static final Sprite SUCCESS = of("tile_check", 250, 251);
    public static final Sprite FAILURE = of("tile_cross", 249, 252);
    public static final Sprite SEEN = of("tile_eye", 249, 252);
    public static final Sprite BUBBLE_TALK = of("bubble_dots", 214, 218);
    public static final Sprite BUBBLE_QUEST = of("bubble_exclaim", 211, 219);
    public static final Sprite BUBBLE_TURN_IN = of("bubble_question", 209, 219);

    // skill cards (skills-sheet.png, cut by mod/art/cut-skills.cjs): portrait, about 3:4
    private static Sprite card(String id, int w, int h) {
        return new Sprite(new Identifier("npcstudio", "textures/gui/skills/" + id + ".png"), w, h);
    }

    public static final Sprite SKILL_BLANK = card("blank", 318, 439);
    // level bar (skill-bar-sheet.png, cut by mod/art/cut-skill-bar.py)
    public static final Sprite BAR_BASE = card("bar_base", 1224, 141);
    public static final Sprite CELL_FILLED = card("cell_filled", 94, 94);
    public static final Sprite CELL_CURRENT = card("cell_current", 91, 94);
    public static final Sprite CELL_LOCKED = card("cell_locked", 84, 94);
    public static final Sprite MARKER = card("marker", 62, 37);
    private static final java.util.Map<String, Sprite> SKILL_CARDS = java.util.Map.of(
            "logic", card("logic", 318, 419), "encyclopedia", card("encyclopedia", 315, 419),
            "perception", card("perception", 308, 419), "persuasion", card("persuasion", 310, 419),
            "authority", card("authority", 318, 419), "deception", card("deception", 320, 438),
            "empathy", card("empathy", 316, 439), "intuition", card("intuition", 308, 439),
            "occultism", card("occultism", 310, 439), "luck", card("luck", 318, 439));

    /** Card art of a skill by its id; skills added in the editor get the blank card. */
    public static Sprite skillCard(String id) { return SKILL_CARDS.getOrDefault(id, SKILL_BLANK); }

    private UiSprites() {}

    /** Whole sprite scaled into the rectangle. */
    public static void draw(DrawContext ctx, Sprite s, int x, int y, int w, int h) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.drawTexture(s.id(), x, y, w, h, 0, 0, s.w(), s.h(), s.w(), s.h());
        RenderSystem.disableBlend();
    }

    /**
     * Nine-slice: corners keep their look (scaled by {@code scale}), edges and centre stretch.
     * Insets {@code l t r b} are in texture pixels.
     */
    public static void nineSlice(DrawContext ctx, Sprite s, int x, int y, int w, int h, int l, int t, int r, int b, float scale) {
        int[] xs = {x, x + Math.round(l * scale), x + w - Math.round(r * scale), x + w};
        int[] ys = {y, y + Math.round(t * scale), y + h - Math.round(b * scale), y + h};
        int[] us = {0, l, s.w() - r, s.w()};
        int[] vs = {0, t, s.h() - b, s.h()};
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++) {
                int dw = xs[i + 1] - xs[i], dh = ys[j + 1] - ys[j];
                if (dw > 0 && dh > 0)
                    ctx.drawTexture(s.id(), xs[i], ys[j], dw, dh, us[i], vs[j], us[i + 1] - us[i], vs[j + 1] - vs[j], s.w(), s.h());
            }
        RenderSystem.disableBlend();
    }
}
