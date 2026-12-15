package dev.npcstudio.engine;

import com.google.gson.JsonObject;
import dev.npcstudio.pack.PackModel.Edge;
import dev.npcstudio.pack.PackModel.Graph;
import dev.npcstudio.pack.PackModel.Node;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Walks NPC Studio graphs. Pure logic: everything that touches the game goes through {@link Effects},
 * so the same rules run in the mod and in unit tests. Mirrors editor/shared/dialogue.mjs.
 */
public final class GraphEngine {
    /** Upper bound of automatic steps in one walk; protects the server from malformed graphs. */
    public static final int MAX_STEPS = 200;
    /** Option id meaning "go on" for an NPC line without player replies. */
    public static final String CONTINUE = "#continue";

    private GraphEngine() {}

    public interface Effects {
        /** Evaluates one condition: its id is in param "test". */
        boolean test(Node condition);
        /** Runs an action node. */
        void act(Node action);
        /** Behavior only: a delay node pauses the walk; resume later from {@code nextNodeId}. */
        default void schedule(int ticks, String nextNodeId) {}
        /** The player saw this NPC line or chose this answer (remembered for «уже видел», «один раз»). */
        default void seen(Node node) {}
        default boolean wasSeen(String nodeId) { return false; }
        /** Value of a player variable (0 when never set). */
        default int variable(String name) { return 0; }
        /** The player's level of a skill. */
        default int skill(String id) { return 0; }
        /** Display name of a skill. */
        default String skillName(String id) { return id; }
        /** Skill check roll: true with {@code chance} percent. */
        default boolean roll(int chance) { return Math.random() * 100 < chance; }
        /** Reports the outcome of a skill check to the player. */
        default void checked(Node answer, String name, int chance, boolean success) {}
        /** Dialogue graph of another NPC, for «Переход». */
        default Graph graph(String npcId) { return null; }
        /** Picks one of the texts of a line (main text and variants). */
        default String pick(List<String> texts) { return texts.get((int) (Math.random() * texts.size())); }

        /** The block's main condition plus its extra conditions, joined with "and" (default) or "or". */
        default boolean holds(Node node, String primaryKey) {
            boolean any = "or".equals(node.param("join"));
            boolean result = test(probe(node, node.data.params, primaryKey));
            for (JsonObject extra : node.data.extra) {
                boolean ok = test(probe(node, extra, "test"));
                result = any ? result || ok : result && ok;
            }
            return result;
        }

        /** An answer with «Показывать, только если…» (param "when", optional "invert"). */
        default boolean visible(Node answer) {
            if (answer.param("when").isBlank()) return true;
            return holds(answer, "when") != answer.flag("invert");
        }
    }

    /** A condition view of {@code params} whose condition id is stored under {@code key}. */
    static Node probe(Node owner, JsonObject params, String key) {
        Node probe = new Node();
        probe.id = owner.id;
        probe.kind = "condition";
        probe.data.params = params.deepCopy();
        if (params.has(key)) probe.data.params.add("test", params.get(key));
        return probe;
    }

    // ---------------------------------------------------------------- dialogue

    public sealed interface Step permits Show, End {}

    /**
     * Show an NPC line. {@code text} is the chosen variant; {@code owner} is the NPC whose graph the line is in
     * ("" = the NPC being talked to). {@code options} empty means "close" is the only choice.
     */
    public record Show(Node line, String text, List<Option> options, String owner) implements Step {}
    public record End() implements Step {}

    /** {@code locked}: reason shown on a greyed answer, null if it can be chosen. {@code chance}: skill check %, or -1. */
    public record Option(String id, String text, boolean chosen, String locked, int chance) {
        public Option(String id, String text) { this(id, text, false, null, -1); }
        public boolean selectable() { return locked == null; }
    }

    /** Enters the dialogue at its start node. */
    public static Step start(Graph g, Effects fx) {
        return enter(g, "", g.startNodeId, fx);
    }

    public static Step enter(Graph g, String nodeId, Effects fx) { return enter(g, "", nodeId, fx); }

    /** Runs automatic nodes from {@code nodeId} until an NPC line or the end of the conversation. */
    public static Step enter(Graph g, String owner, String nodeId, Effects fx) {
        String at = nodeId;
        for (int i = 0; i < MAX_STEPS && at != null; i++) {
            Node n = g.node(at);
            if (n == null) return new End();
            switch (n.kind) {
                case "npc" -> {
                    String passive = n.param("passiveSkill");
                    if (!passive.isBlank()) {
                        // Passive check: the line appears only with enough skill, otherwise the talk goes past it.
                        if (fx.skill(passive) < n.number("passiveValue", 1)) { at = autoNext(g, n); continue; }
                        fx.seen(n);
                        return new Show(n, "[" + fx.skillName(passive) + "] " + text(n, fx), options(g, n, fx), owner);
                    }
                    fx.seen(n);
                    return new Show(n, text(n, fx), options(g, n, fx), owner);
                }
                case "condition" -> at = g.next(n.id, fx.holds(n, "test") ? "yes" : "no");
                case "action" -> { fx.act(n); if ("disappearNpc".equals(n.param("action")) || "moveNpc".equals(n.param("action"))) return new End(); at = g.next(n.id, "next"); }
                case "player" -> at = g.next(n.id, "next");
                case "jump" -> {
                    String npc = n.param("npc");
                    Graph target = npc.isBlank() ? g : fx.graph(npc);
                    if (target == null) return new End();
                    g = target;
                    if (!npc.isBlank()) owner = npc;
                    at = n.param("node");
                }
                default -> { return new End(); } // "end", notes, frames and unknown kinds stop the talk
            }
        }
        return new End();
    }

    /** The block after a line that has no player answers (its automatic transition), or null. */
    static String autoNext(Graph g, Node line) {
        for (Edge e : g.out(line.id)) {
            Node t = g.node(e.target);
            if (t != null && !"player".equals(t.kind)) return t.id;
        }
        return null;
    }

    /** The text to show: main text or one of the variants. */
    static String text(Node line, Effects fx) {
        List<String> all = new ArrayList<>();
        if (!line.text().isBlank()) all.add(line.text());
        for (String v : line.data.variants) if (v != null && !v.isBlank()) all.add(v);
        return all.isEmpty() ? "" : all.size() == 1 ? all.get(0) : fx.pick(all);
    }

    /** Skill check chance: base + skill × % per level + variable × % per point, kept within 5–95 %. */
    static int chance(Node answer, Effects fx) {
        double bonus = (answer.param("checkSkill").isBlank() ? 0 : fx.skill(answer.param("checkSkill")) * answer.number("checkSkillPer", 10))
                + (answer.param("checkVar").isBlank() ? 0 : fx.variable(answer.param("checkVar")) * answer.number("checkPer", 0));
        return (int) Math.max(5, Math.min(95, Math.round(answer.number("checkBase", 50) + bonus)));
    }

    /**
     * Answers the player sees: hidden ones (unmet «показывать, только если») are left out, «один раз» answers
     * disappear after use, locked ones are shown greyed with a reason, skill checks show their chance.
     */
    public static List<Option> options(Graph g, Node line, Effects fx) {
        List<Option> result = new ArrayList<>();
        boolean auto = false;
        for (Edge e : g.out(line.id)) {
            Node t = g.node(e.target);
            if (t == null) continue;
            if (!"player".equals(t.kind)) { auto = true; continue; }
            boolean chosen = fx.wasSeen(t.id);
            if (t.flag("once") && chosen) continue;
            boolean visible = fx.visible(t);
            if (!visible && !t.flag("locked")) continue;
            String locked = visible ? null : t.param("lockText").isBlank() ? "недоступно" : t.param("lockText");
            int chance = t.flag("check") ? chance(t, fx) : -1;
            String text = chance >= 0 ? "[" + checkName(t, fx) + " " + chance + "%] " + t.text() : t.text();
            // A skill requirement is shown on the answer: "[Авторитет 4] Открой ворота!"
            if ("skillAtLeast".equals(t.param("when")) && !t.flag("invert"))
                text = "[" + fx.skillName(t.param("skill")) + " " + (int) t.number("value", 0) + "] " + text;
            result.add(new Option(t.id, text, chosen, locked, chance));
        }
        if (result.isEmpty() && auto) result.add(new Option(CONTINUE, "Продолжить"));
        return result;
    }

    public static Step choose(Graph g, String lineId, String optionId, Effects fx) {
        Node line = g.node(lineId);
        if (line == null) return new End();
        return choose(g, lineId, optionId, fx, selectable(options(g, line, fx)));
    }

    public static Step choose(Graph g, String lineId, String optionId, Effects fx, Collection<String> shown) {
        return choose(g, "", lineId, optionId, fx, shown);
    }

    /**
     * Applies the player's choice on the line shown before. Only answers that were shown and selectable are
     * accepted; anything else ends the talk instead of trusting the client.
     */
    public static Step choose(Graph g, String owner, String lineId, String optionId, Effects fx, Collection<String> shown) {
        Node line = g.node(lineId);
        if (line == null || !"npc".equals(line.kind) || !shown.contains(optionId)) return new End();
        if (CONTINUE.equals(optionId)) {
            for (Edge e : g.out(line.id)) {
                Node t = g.node(e.target);
                if (t != null && !"player".equals(t.kind)) return enter(g, owner, t.id, fx);
            }
            return new End();
        }
        Node answer = g.node(optionId);
        if (answer == null || !"player".equals(answer.kind) || g.out(line.id).stream().noneMatch(e -> optionId.equals(e.target))) return new End();
        fx.seen(answer);
        String port = "next";
        if (answer.flag("check")) {
            int chance = chance(answer, fx);
            boolean ok = fx.roll(chance);
            fx.checked(answer, checkName(answer, fx), chance, ok);
            port = ok ? "yes" : "no";
        }
        return enter(g, owner, g.next(answer.id, port), fx);
    }

    /** Name shown for a skill check: its own name, else the skill's name, else «Проверка». */
    static String checkName(Node answer, Effects fx) {
        if (!answer.param("checkName").isBlank()) return answer.param("checkName");
        return answer.param("checkSkill").isBlank() ? "Проверка" : fx.skillName(answer.param("checkSkill"));
    }

    /** Ids of the options a player may pick (locked ones excluded). */
    public static List<String> selectable(List<Option> options) {
        List<String> ids = new ArrayList<>();
        for (Option o : options) if (o.selectable()) ids.add(o.id());
        return ids;
    }

    // ---------------------------------------------------------------- behavior

    /** Event node ids of {@code g} whose "event" parameter equals {@code event}. */
    public static List<Node> events(Graph g, String event) {
        List<Node> result = new ArrayList<>();
        for (Node n : g.nodes) if ("event".equals(n.kind) && event.equals(n.param("event"))) result.add(n);
        return result;
    }

    /** Runs every event node of the given type. Returns true if at least one exists. */
    public static boolean fire(Graph g, String event, Effects fx) {
        List<Node> starts = events(g, event);
        for (Node n : starts) run(g, g.next(n.id, "next"), fx);
        return !starts.isEmpty();
    }

    /** Runs a behavior chain from {@code nodeId}; a delay hands the rest of the chain to the scheduler. */
    public static void run(Graph g, String nodeId, Effects fx) {
        String at = nodeId;
        for (int i = 0; i < MAX_STEPS && at != null; i++) {
            Node n = g.node(at);
            if (n == null) return;
            switch (n.kind) {
                case "condition" -> at = g.next(n.id, fx.holds(n, "test") ? "yes" : "no");
                case "action" -> { fx.act(n); if ("disappearNpc".equals(n.param("action"))) return; at = g.next(n.id, "next"); }
                case "delay" -> {
                    String rest = g.next(n.id, "next");
                    if (rest != null) fx.schedule(Math.max(1, (int) n.number("ticks", 20)), rest);
                    return;
                }
                default -> at = g.next(n.id, "next");
            }
        }
    }
}
