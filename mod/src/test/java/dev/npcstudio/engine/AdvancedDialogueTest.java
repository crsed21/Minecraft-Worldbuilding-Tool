package dev.npcstudio.engine;

import com.google.gson.JsonObject;
import dev.npcstudio.pack.PackModel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Memory, variables, AND/OR, locked answers, skill checks, variants and jumps — same rules as editor/shared/dialogue.mjs. */
class AdvancedDialogueTest {
    /** A simulated player. */
    static class Player implements GraphEngine.Effects {
        final Set<String> flags = new HashSet<>(), seen = new HashSet<>();
        final Map<String, Integer> vars = new HashMap<>(), skills = new HashMap<>();
        final Map<String, PackModel.Graph> graphs = new HashMap<>();
        final List<String> log = new ArrayList<>();
        boolean luck = true;
        int pick;

        public boolean test(PackModel.Node n) {
            return switch (n.param("test")) {
                case "flagSet" -> flags.contains(n.param("flag"));
                case "varCompare" -> vars.getOrDefault(n.param("var"), 0) >= n.number("value", 0);
                case "seenNode" -> seen.contains(n.param("node"));
                case "skillAtLeast" -> skills.getOrDefault(n.param("skill"), 0) >= n.number("value", 0);
                default -> false;
            };
        }
        public void act(PackModel.Node n) {
            if ("setVar".equals(n.param("action"))) vars.merge(n.param("var"), (int) n.number("value", 0), Integer::sum);
            log.add(n.param("action"));
        }
        public void seen(PackModel.Node n) { seen.add(n.id); }
        public boolean wasSeen(String id) { return seen.contains(id); }
        public int variable(String name) { return vars.getOrDefault(name, 0); }
        public int skill(String id) { return skills.getOrDefault(id, 0); }
        public String skillName(String id) { return Map.of("perception", "Внимательность", "authority", "Авторитет", "persuasion", "Убеждение").getOrDefault(id, id); }
        public boolean roll(int chance) { log.add("roll " + chance); return luck; }
        public PackModel.Graph graph(String npcId) { return graphs.get(npcId); }
        public String pick(List<String> texts) { return texts.get(pick % texts.size()); }
    }

    private final PackModel.Graph g = new PackModel.Graph();

    private PackModel.Node node(String id, String kind, String text, String... params) {
        PackModel.Node n = new PackModel.Node();
        n.id = id;
        n.kind = kind;
        n.data.text = text;
        for (int i = 0; i + 1 < params.length; i += 2) {
            String v = params[i + 1];
            if (v.equals("true") || v.equals("false")) n.data.params.addProperty(params[i], Boolean.parseBoolean(v));
            else if (v.matches("-?\\d+")) n.data.params.addProperty(params[i], Integer.parseInt(v));
            else n.data.params.addProperty(params[i], v);
        }
        g.nodes.add(n);
        return n;
    }

    private void link(String from, String to, String port) {
        PackModel.Edge e = new PackModel.Edge();
        e.id = from + "-" + to + "-" + port;
        e.source = from;
        e.target = to;
        e.port = port;
        g.edges.add(e);
    }

    private static List<String> texts(GraphEngine.Step step) {
        return ((GraphEngine.Show) step).options().stream().map(o -> o.text() + (o.chosen() ? " ✓" : "") + (o.locked() != null ? " [" + o.locked() + "]" : "")).toList();
    }

    @Test
    void answersRememberChoicesDisappearWhenOnceAndShowLocked() {
        node("hi", "npc", "Слушаю");
        node("a", "player", "Кто ты?");
        node("b", "player", "Дай денег", "once", "true");
        node("c", "player", "Я принёс амулет", "when", "flagSet", "flag", "амулет", "locked", "true", "lockText", "нужен амулет");
        for (String id : List.of("a", "b", "c")) { link("hi", id, "next"); link(id, "hi", "next"); }
        g.startNodeId = "hi";
        Player p = new Player();
        var first = GraphEngine.start(g, p);
        assertEquals(List.of("Кто ты?", "Дай денег", "Я принёс амулет [нужен амулет]"), texts(first));
        var shown = GraphEngine.selectable(((GraphEngine.Show) first).options());
        assertFalse(shown.contains("c"));                                      // locked answers cannot be picked
        var again = GraphEngine.choose(g, "hi", "b", p, shown);
        assertEquals(List.of("Кто ты?", "Я принёс амулет [нужен амулет]"), texts(again));
        GraphEngine.choose(g, "hi", "a", p, List.of("a"));
        p.flags.add("амулет");
        assertEquals(List.of("Кто ты? ✓", "Я принёс амулет"), texts(GraphEngine.start(g, p)));
    }

    @Test
    void variablesAndOrConditionsAndSeenMemoryBranchTheTalk() {
        node("start", "condition", "", "test", "varCompare", "var", "доверие", "value", "2", "join", "or");
        JsonObject orSeen = new JsonObject();
        orSeen.addProperty("test", "seenNode");
        orSeen.addProperty("node", "secret");
        g.node("start").data.extra.add(orSeen);
        node("friend", "npc", "Друг!");
        node("stranger", "npc", "Кто ты?");
        node("secret", "npc", "Тайна");
        link("start", "friend", "yes");
        link("start", "stranger", "no");
        g.startNodeId = "start";
        Player p = new Player();
        assertEquals("Кто ты?", ((GraphEngine.Show) GraphEngine.start(g, p)).text());
        p.seen.add("secret");                                                  // OR: seeing the secret is enough
        assertEquals("Друг!", ((GraphEngine.Show) GraphEngine.start(g, p)).text());
        g.node("start").data.params.addProperty("join", "and");
        assertEquals("Кто ты?", ((GraphEngine.Show) GraphEngine.start(g, p)).text());
        p.vars.put("доверие", 2);
        assertEquals("Друг!", ((GraphEngine.Show) GraphEngine.start(g, p)).text());
    }

    @Test
    void skillChecksShowTheirChanceAndBranchOnTheRoll() {
        node("hi", "npc", "Ключ не отдам");
        node("try", "player", "Отдай ключ", "check", "true", "checkName", "Убеждение", "checkBase", "40", "checkVar", "харизма", "checkPer", "10");
        node("win", "npc", "Ладно, держи");
        node("lose", "npc", "Нет!");
        link("hi", "try", "next");
        link("try", "win", "yes");
        link("try", "lose", "no");
        g.startNodeId = "hi";
        Player p = new Player();
        p.vars.put("харизма", 3);
        var show = (GraphEngine.Show) GraphEngine.start(g, p);
        assertEquals("[Убеждение 70%] Отдай ключ", show.options().get(0).text());
        assertEquals("Ладно, держи", ((GraphEngine.Show) GraphEngine.choose(g, "hi", "try", p, List.of("try"))).text());
        p.luck = false;
        assertEquals("Нет!", ((GraphEngine.Show) GraphEngine.choose(g, "hi", "try", p, List.of("try"))).text());
        assertTrue(p.log.contains("roll 70"));
    }

    @Test
    void linesPickAVariantAndJumpsContinueInAnotherDialogue() {
        node("hi", "npc", "Привет");
        g.node("hi").data.variants.add("Здравствуй");
        node("ask", "player", "Покажи товары");
        node("go", "jump", "", "npc", "shop", "node", "wares");
        link("hi", "ask", "next");
        link("ask", "go", "next");
        g.startNodeId = "hi";

        PackModel.Graph shop = new PackModel.Graph();
        PackModel.Node wares = new PackModel.Node();
        wares.id = "wares";
        wares.kind = "npc";
        wares.data.text = "Что желаете?";
        shop.nodes.add(wares);

        Player p = new Player();
        p.graphs.put("shop", shop);
        p.pick = 1;
        assertEquals("Здравствуй", ((GraphEngine.Show) GraphEngine.start(g, p)).text());
        var jumped = (GraphEngine.Show) GraphEngine.choose(g, "hi", "ask", p, List.of("ask"));
        assertEquals("Что желаете?", jumped.text());
        assertEquals("shop", jumped.owner());                                  // later choices use the shop's graph
        p.graphs.clear();
        assertInstanceOf(GraphEngine.End.class, GraphEngine.choose(g, "hi", "ask", p, List.of("ask")));
    }

    @Test
    void skillsDrivePassiveLinesChecksAndRequirements() {
        node("look", "npc", "*Свежая земля на её сапогах.*", "speaker", "narrator", "passiveSkill", "perception", "passiveValue", "3");
        node("hi", "npc", "Чего тебе?");
        node("talk", "player", "Отдай ключ", "check", "true", "checkSkill", "persuasion", "checkSkillPer", "10", "checkBase", "20");
        node("order", "player", "Открой ворота!", "when", "skillAtLeast", "skill", "authority", "value", "4", "locked", "true", "lockText", "нужен Авторитет 4");
        link("look", "hi", "next");
        link("hi", "talk", "next");
        link("hi", "order", "next");
        g.startNodeId = "look";
        Player p = new Player();
        p.skills.put("persuasion", 3);
        var first = (GraphEngine.Show) GraphEngine.start(g, p);                 // perception 0 < 3: the passive line is skipped
        assertEquals("Чего тебе?", first.text());
        assertEquals(List.of("[Убеждение 50%] Отдай ключ", "[Авторитет 4] Открой ворота! [нужен Авторитет 4]"), texts(first));
        p.skills.put("perception", 3);
        p.skills.put("authority", 4);
        var noticed = (GraphEngine.Show) GraphEngine.start(g, p);
        assertEquals("[Внимательность] *Свежая земля на её сапогах.*", noticed.text());
        var after = GraphEngine.choose(g, "look", GraphEngine.CONTINUE, p, List.of(GraphEngine.CONTINUE));
        assertEquals(List.of("[Убеждение 50%] Отдай ключ", "[Авторитет 4] Открой ворота!"), texts(after));
    }
}
