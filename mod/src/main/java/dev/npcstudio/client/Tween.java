package dev.npcstudio.client;

import net.minecraft.client.gui.DrawContext;

/** Small LeanTween-style easing helpers for the GUI: hover, press and pop animations. Times are in ms. */
final class Tween {
    private Tween() {}

    static float clamp(float t) { return Math.max(0f, Math.min(1f, t)); }

    static float outCubic(float t) { float u = 1f - clamp(t); return 1f - u * u * u; }

    /** Overshoots a little and settles (easeOutBack). */
    static float outBack(float t) {
        t = clamp(t);
        float c1 = 1.70158f, c3 = c1 + 1f, u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    }

    /** Springy settle (easeOutElastic). */
    static float outElastic(float t) {
        t = clamp(t);
        if (t == 0f || t == 1f) return t;
        return (float) (Math.pow(2, -10 * t) * Math.sin((t * 10 - 0.75) * (2 * Math.PI / 3)) + 1);
    }

    /** Moves {@code value} towards {@code target}, frame-rate independent ({@code speed}: higher — faster). */
    static float approach(float value, float target, float dt, float speed) {
        return value + (target - value) * (1f - (float) Math.exp(-dt * speed));
    }

    /** Press: squeeze to {@code 1 - depth} quickly, then spring back with a small overshoot. */
    static float press(long ms, float depth) {
        if (ms < 0) return 1f;
        if (ms < 70) return 1f - depth * outCubic(ms / 70f);
        float t = (ms - 70) / 380f;
        return t >= 1f ? 1f : 1f - depth + depth * outBack(t);
    }

    /** Pop: jumps to {@code 1 + amount} and wobbles back to 1 over {@code duration}. */
    static float pop(long ms, float amount, int duration) {
        if (ms < 0 || ms >= duration) return 1f;
        return 1f + amount * (1f - outElastic(ms / (float) duration));
    }

    /** Short horizontal shake for a refused click: offset in GUI units. */
    static float shake(long ms, float amount, int duration) {
        if (ms < 0 || ms >= duration) return 0f;
        float t = ms / (float) duration;
        return (float) Math.sin(t * Math.PI * 6) * amount * (1f - t);
    }

    /** Runs {@code draw} scaled by {@code scale} around (cx, cy). */
    static void scaled(DrawContext ctx, float cx, float cy, float scale, Runnable draw) {
        if (Math.abs(scale - 1f) < 0.001f) { draw.run(); return; }
        var m = ctx.getMatrices();
        m.push();
        m.translate(cx, cy, 0);
        m.scale(scale, scale, 1f);
        m.translate(-cx, -cy, 0);
        draw.run();
        m.pop();
    }
}
