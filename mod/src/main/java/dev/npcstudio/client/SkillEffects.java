package dev.npcstudio.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Level-up effect in the character window: the golden glow (mod/art/levelup-glow.gif, 8 frames) over the card. */
final class SkillEffects {
    private static final Identifier GLOW = new Identifier("npcstudio", "textures/gui/skills/levelup_glow.png");
    private static final int FRAMES = 8, FRAME_MS = 100, SIZE = 256, MAX = 3;

    private record Glow(float cx, float cy, float card, long start) {}

    private final List<Glow> glows = new ArrayList<>();

    /** Starts the glow centred at (cx, cy) over a card {@code card} units wide. */
    void start(float cx, float cy, float card) {
        glows.add(new Glow(cx, cy, card, Util.getMeasuringTimeMs()));
        while (glows.size() > MAX) glows.remove(0);
    }

    void render(DrawContext ctx) {
        long now = Util.getMeasuringTimeMs();
        for (Iterator<Glow> it = glows.iterator(); it.hasNext(); ) {
            Glow g = it.next();
            int frame = (int) ((now - g.start()) / FRAME_MS);
            if (frame >= FRAMES) { it.remove(); continue; }
            int size = Math.round(g.card() * 1.15f);
            var m = ctx.getMatrices();
            m.push();
            m.translate(0, 0, 200);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE); // light adds up
            ctx.drawTexture(GLOW, Math.round(g.cx() - size / 2f), Math.round(g.cy() - size / 2f), size, size,
                    frame * SIZE, 0, SIZE, SIZE, SIZE * FRAMES, SIZE);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            m.pop();
        }
    }
}
