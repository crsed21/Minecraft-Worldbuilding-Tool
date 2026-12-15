package dev.npcstudio.client;

import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;

/**
 * Light text markup for dialogue lines written in NPC Studio:
 * {@code *курсив*}, {@code **жирный**}, {@code [красный]текст[/]} (red, gold, yellow, green, aqua, blue, purple, gray, white).
 * Anything else is shown as typed.
 */
public final class Markup {
    private static final Map<String, Formatting> COLORS = Map.ofEntries(
            Map.entry("красный", Formatting.RED), Map.entry("red", Formatting.RED),
            Map.entry("золотой", Formatting.GOLD), Map.entry("gold", Formatting.GOLD),
            Map.entry("жёлтый", Formatting.YELLOW), Map.entry("желтый", Formatting.YELLOW), Map.entry("yellow", Formatting.YELLOW),
            Map.entry("зелёный", Formatting.GREEN), Map.entry("зеленый", Formatting.GREEN), Map.entry("green", Formatting.GREEN),
            Map.entry("голубой", Formatting.AQUA), Map.entry("aqua", Formatting.AQUA),
            Map.entry("синий", Formatting.BLUE), Map.entry("blue", Formatting.BLUE),
            Map.entry("фиолетовый", Formatting.LIGHT_PURPLE), Map.entry("purple", Formatting.LIGHT_PURPLE),
            Map.entry("серый", Formatting.GRAY), Map.entry("gray", Formatting.GRAY),
            Map.entry("белый", Formatting.WHITE), Map.entry("white", Formatting.WHITE));

    private Markup() {}

    /** Parses {@code source} on top of {@code base} (colour, italic of the surrounding text). */
    public static MutableText parse(String source, Style base) {
        MutableText out = Text.empty();
        StringBuilder run = new StringBuilder();
        boolean bold = false, italic = false;
        Deque<Formatting> colors = new ArrayDeque<>();
        int i = 0;
        while (i < source.length()) {
            char c = source.charAt(i);
            if (c == '*') {
                boolean dbl = i + 1 < source.length() && source.charAt(i + 1) == '*';
                flush(out, run, base, bold, italic, colors.peek());
                if (dbl) { bold = !bold; i += 2; } else { italic = !italic; i++; }
                continue;
            }
            if (c == '[') {
                int end = source.indexOf(']', i);
                if (end > i) {
                    String tag = source.substring(i + 1, end).trim().toLowerCase();
                    if (tag.equals("/")) {
                        flush(out, run, base, bold, italic, colors.peek());
                        colors.poll();
                        i = end + 1;
                        continue;
                    }
                    Formatting color = COLORS.get(tag);
                    if (color != null) {
                        flush(out, run, base, bold, italic, colors.peek());
                        colors.push(color);
                        i = end + 1;
                        continue;
                    }
                }
            }
            run.append(c);
            i++;
        }
        flush(out, run, base, bold, italic, colors.peek());
        return out;
    }

    private static void flush(MutableText out, StringBuilder run, Style base, boolean bold, boolean italic, Formatting color) {
        if (run.isEmpty()) return;
        Style style = base;
        if (bold) style = style.withBold(true);
        if (italic) style = style.withItalic(true);
        if (color != null) style = style.withColor(color);
        out.append(Text.literal(run.toString()).setStyle(style));
        run.setLength(0);
    }
}
