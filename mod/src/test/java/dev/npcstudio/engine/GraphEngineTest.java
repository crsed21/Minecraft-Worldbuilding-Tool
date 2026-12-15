package dev.npcstudio.engine;

import dev.npcstudio.pack.PackLoader;
import dev.npcstudio.pack.PackModel;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GraphEngineTest {
    private static final Path EXAMPLE = Path.of("../editor/examples/quiet-valley.npcpack");

    /** Records actions and answers quest conditions from a set, like the editor preview. */
    static class Fake implements GraphEngine.Effects {
        final List<String> log = new ArrayList<>();
        final Set<String> finished = new HashSet<>();
        final List<String> scheduled = new ArrayList<>();
        public boolean test(PackModel.Node n) { return finished.contains(n.param("questId")); }
        public void act(PackModel.Node n) { log.add(n.param("action") + ":" + n.param("questId")); }
        public void schedule(int ticks, String next) { scheduled.add(ticks + ">" + next); }
    }

    @Test
    void loadsTheEditorExamplePack() throws IOException {
        PackModel.Project p = PackLoader.load(EXAMPLE);
        assertEquals(1, p.npcs.size());
        assertEquals("Элиас", p.npcs.get(0).name);
        assertEquals(1, p.quests.size());
    }

    @Test
    void walksTheExampleDialogueAndGivesTheQuest() throws IOException {
        PackModel.Project p = PackLoader.load(EXAMPLE);
        PackModel.Graph g = p.npcs.get(0).dialogue;
        Fake fx = new Fake();
        var first = assertInstanceOf(GraphEngine.Show.class, GraphEngine.start(g, fx));
        assertEquals(2, first.options().size());
        GraphEngine.Option work = first.options().stream().filter(o -> o.text().contains("работа")).findFirst().orElseThrow();
        var ask = assertInstanceOf(GraphEngine.Show.class, GraphEngine.choose(g, first.line().id, work.id(), fx));
        assertEquals(1, ask.options().size());
        GraphEngine.Step end = GraphEngine.choose(g, ask.line().id, ask.options().get(0).id(), fx);
        assertInstanceOf(GraphEngine.End.class, end);
        assertEquals(List.of("startQuest:" + p.quests.get(0).id), fx.log);
    }

    @Test
    void returningWithTheApplesHandsTheQuestIn() throws IOException {
        PackModel.Project p = PackLoader.load(EXAMPLE);
        PackModel.Graph g = p.npcs.get(0).dialogue;
        Set<String> trueTests = new HashSet<>();
        List<String> log = new ArrayList<>();
        GraphEngine.Effects fx = new GraphEngine.Effects() {
            public boolean test(PackModel.Node n) { return trueTests.contains(n.param("test")); }
            public void act(PackModel.Node n) { log.add(n.param("action")); }
        };
        trueTests.add("questActive"); // quest taken, apples not collected yet
        var waiting = (GraphEngine.Show) GraphEngine.start(g, fx);
        assertTrue(waiting.line().text().contains("Как успехи"));
        trueTests.add("questReady");
        var thanks = (GraphEngine.Show) GraphEngine.start(g, fx);
        assertInstanceOf(GraphEngine.End.class, GraphEngine.choose(g, thanks.line().id, thanks.options().get(0).id(), fx));
        assertEquals(List.of("finishQuest"), log);
    }

    @Test
    void forgedOptionsEndTheConversation() throws IOException {
        PackModel.Graph g = PackLoader.load(EXAMPLE).npcs.get(0).dialogue;
        Fake fx = new Fake();
        var first = (GraphEngine.Show) GraphEngine.start(g, fx);
        assertInstanceOf(GraphEngine.End.class, GraphEngine.choose(g, first.line().id, "node_that_is_not_an_option", fx));
        assertTrue(fx.log.isEmpty());
    }

    @Test
    void startingConditionPicksABranchAndLinesWithoutRepliesContinue() throws IOException {
        String json = """
            {"format":"npc-studio","version":1,"id":"p","name":"t","quests":[],
             "npcs":[{"id":"n","name":"N","role":"","appearance":{"skin":"","accent":"#000000"},"stats":{"health":20,"speed":0.25},
              "dialogue":{"startNodeId":"c","nodes":[
                {"id":"c","kind":"condition","position":{"x":0,"y":0},"data":{"title":"","text":"","params":{"test":"questFinished","questId":"q"}}},
                {"id":"a","kind":"npc","position":{"x":0,"y":0},"data":{"title":"","text":"before","params":{}}},
                {"id":"b","kind":"npc","position":{"x":0,"y":0},"data":{"title":"","text":"after","params":{}}},
                {"id":"b2","kind":"npc","position":{"x":0,"y":0},"data":{"title":"","text":"thanks","params":{}}}],
               "edges":[{"id":"e1","source":"c","target":"b","port":"yes"},{"id":"e2","source":"c","target":"a","port":"no"},
                        {"id":"e3","source":"b","target":"b2","port":"next"}]},
              "behavior":{"startNodeId":null,"nodes":[],"edges":[]}}]}
            """;
        PackModel.Graph g = PackLoader.parseProject(json).npcs.get(0).dialogue;
        Fake fx = new Fake();
        assertEquals("before", ((GraphEngine.Show) GraphEngine.start(g, fx)).line().text());
        fx.finished.add("q");
        var after = (GraphEngine.Show) GraphEngine.start(g, fx);
        assertEquals("after", after.line().text());
        assertEquals(GraphEngine.CONTINUE, after.options().get(0).id());
        var thanks = (GraphEngine.Show) GraphEngine.choose(g, "b", GraphEngine.CONTINUE, fx);
        assertTrue(thanks.options().isEmpty());
    }

    @Test
    void behaviorRunsEventsAndHandsDelaysToTheScheduler() throws IOException {
        String json = """
            {"format":"npc-studio","version":1,"id":"p","name":"t","quests":[],
             "npcs":[{"id":"n","name":"N","role":"","appearance":{"skin":"","accent":"#000000"},"stats":{"health":20,"speed":0.25},
              "dialogue":{"startNodeId":null,"nodes":[],"edges":[]},
              "behavior":{"startNodeId":"ev","nodes":[
                {"id":"ev","kind":"event","position":{"x":0,"y":0},"data":{"title":"","text":"","params":{"event":"interact"}}},
                {"id":"s","kind":"action","position":{"x":0,"y":0},"data":{"title":"","text":"hi","params":{"action":"say"}}},
                {"id":"d","kind":"delay","position":{"x":0,"y":0},"data":{"title":"","text":"","params":{"ticks":40}}},
                {"id":"s2","kind":"action","position":{"x":0,"y":0},"data":{"title":"","text":"bye","params":{"action":"say"}}}],
               "edges":[{"id":"e1","source":"ev","target":"s","port":"next"},{"id":"e2","source":"s","target":"d","port":"next"},
                        {"id":"e3","source":"d","target":"s2","port":"next"}]}}]}
            """;
        PackModel.Graph g = PackLoader.parseProject(json).npcs.get(0).behavior;
        Fake fx = new Fake();
        assertFalse(GraphEngine.fire(g, "died", fx));
        assertTrue(GraphEngine.fire(g, "interact", fx));
        assertEquals(List.of("say:"), fx.log);
        assertEquals(List.of("40>s2"), fx.scheduled);
        GraphEngine.run(g, "s2", fx);
        assertEquals(2, fx.log.size());
    }

    @Test
    void answersWithShowOnlyIfAreHiddenUntilTheConditionHolds() throws IOException {
        String json = """
            {"format":"npc-studio","version":1,"id":"p","name":"t","quests":[],
             "npcs":[{"id":"n","name":"N","role":"","appearance":{"skin":"","accent":"#000000"},"stats":{"health":20,"speed":0.25},
              "dialogue":{"startNodeId":"hi","nodes":[
                {"id":"hi","kind":"npc","position":{"x":0,"y":0},"data":{"title":"","text":"Слушаю","params":{}}},
                {"id":"a","kind":"player","position":{"x":0,"y":0},"data":{"title":"","text":"Расскажи о деревне","params":{}}},
                {"id":"b","kind":"player","position":{"x":0,"y":0},"data":{"title":"","text":"Я принёс амулет","params":{"when":"flagSet","flag":"нашёл_амулет"}}},
                {"id":"c","kind":"player","position":{"x":0,"y":0},"data":{"title":"","text":"Где амулет?","params":{"when":"flagSet","flag":"нашёл_амулет","invert":true}}},
                {"id":"thanks","kind":"npc","position":{"x":0,"y":0},"data":{"title":"","text":"Спасибо!","params":{}}}],
               "edges":[{"id":"e1","source":"hi","target":"a","port":"next"},{"id":"e2","source":"hi","target":"b","port":"next"},
                        {"id":"e3","source":"hi","target":"c","port":"next"},{"id":"e4","source":"b","target":"thanks","port":"next"}]},
              "behavior":{"startNodeId":null,"nodes":[],"edges":[]}}]}
            """;
        PackModel.Graph g = PackLoader.parseProject(json).npcs.get(0).dialogue;
        Fake fx = new Fake() {
            @Override public boolean test(PackModel.Node n) { return finished.contains(n.param("flag")); }
        };
        var before = (GraphEngine.Show) GraphEngine.start(g, fx);
        assertEquals(List.of("Расскажи о деревне", "Где амулет?"), before.options().stream().map(GraphEngine.Option::text).toList());
        List<String> shown = before.options().stream().map(GraphEngine.Option::id).toList();
        // A hidden answer cannot be chosen even if the client sends its id.
        assertInstanceOf(GraphEngine.End.class, GraphEngine.choose(g, "hi", "b", fx, shown));

        fx.finished.add("нашёл_амулет");
        var after = (GraphEngine.Show) GraphEngine.start(g, fx);
        assertEquals(List.of("Расскажи о деревне", "Я принёс амулет"), after.options().stream().map(GraphEngine.Option::text).toList());
        var thanks = (GraphEngine.Show) GraphEngine.choose(g, "hi", "b", fx, after.options().stream().map(GraphEngine.Option::id).toList());
        assertEquals("Спасибо!", thanks.line().text());
    }

    @Test
    void rejectsArchivesWithExtraFiles(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
        Path bad = dir.resolve("bad.npcpack");
        try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(bad))) {
            for (String name : List.of("manifest.json", "project.json", "evil.txt")) {
                zip.putNextEntry(new java.util.zip.ZipEntry(name));
                zip.write("{}".getBytes());
                zip.closeEntry();
            }
        }
        assertThrows(IOException.class, () -> PackLoader.load(bad));
    }
}
