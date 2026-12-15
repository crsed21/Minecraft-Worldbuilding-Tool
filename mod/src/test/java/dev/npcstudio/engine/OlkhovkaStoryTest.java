package dev.npcstudio.engine;

import dev.npcstudio.pack.PackLoader;
import dev.npcstudio.pack.PackModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Plays the example story "Тень над Ольховкой" through the same engine the mod uses. */
class OlkhovkaStoryTest {
    private PackModel.Project p;
    private PackModel.Npc miron, vera;
    private String night, cleanse;

    /** Simulated player: quest states and flags, mutated by actions exactly like the game rules. */
    private final Set<String> active = new HashSet<>(), ready = new HashSet<>(), finished = new HashSet<>(), flags = new HashSet<>();
    private final Set<String> seenNodes = new HashSet<>();
    private final GraphEngine.Effects fx = new GraphEngine.Effects() {
        public boolean test(PackModel.Node n) {
            String q = n.param("questId");
            return switch (n.param("test")) {
                case "questActive" -> active.contains(q);
                case "questReady" -> active.contains(q) && ready.contains(q);
                case "questFinished" -> finished.contains(q);
                case "flagSet" -> flags.contains(n.param("flag"));
                default -> false;
            };
        }

        /** Variants are random in the game; the test always takes the main text. */
        public String pick(java.util.List<String> texts) { return texts.get(0); }

        /** Skill names come from the pack, as in the game. */
        public String skillName(String id) { return p.skills.list.stream().filter(k -> k.id.equals(id)).map(k -> k.name).findFirst().orElse(id); }

        public void seen(PackModel.Node n) { seenNodes.add(n.id); }

        public boolean wasSeen(String id) { return seenNodes.contains(id); }

        public void act(PackModel.Node n) {
            String q = n.param("questId");
            switch (n.param("action")) {
                case "startQuest" -> { if (!finished.contains(q)) active.add(q); }
                case "finishQuest" -> { if (ready.remove(q) && active.remove(q)) finished.add(q); }
                case "setFlag" -> flags.add(n.param("flag"));
                case "clearFlag" -> flags.remove(n.param("flag"));
                default -> {}
            }
        }
    };

    private PackModel.Npc current;
    private GraphEngine.Step step;

    @BeforeEach
    void load() throws Exception {
        p = PackLoader.load(Path.of("../editor/examples/olkhovka.npcpack"));
        miron = p.npcs.stream().filter(n -> n.name.equals("Мирон")).findFirst().orElseThrow();
        vera = p.npcs.stream().filter(n -> n.name.equals("Вера")).findFirst().orElseThrow();
        night = p.quests.stream().filter(q -> q.title.equals("Ночные гости")).findFirst().orElseThrow().id;
        cleanse = p.quests.stream().filter(q -> q.title.equals("Очищение")).findFirst().orElseThrow().id;
    }

    private void talk(PackModel.Npc npc) { current = npc; step = GraphEngine.start(npc.dialogue, fx); }

    private void expect(String fragment) {
        var show = assertInstanceOf(GraphEngine.Show.class, step, "ожидалась реплика с «" + fragment + "»");
        assertTrue(show.line().text().contains(fragment), "ожидалось «" + fragment + "», а NPC сказал: " + show.line().text());
    }

    private void answer(String fragment) {
        var show = (GraphEngine.Show) step;
        var option = show.options().stream().filter(o -> o.text().contains(fragment)).findFirst()
                .orElseThrow(() -> new AssertionError("нет ответа «" + fragment + "» в " + show.options()));
        step = GraphEngine.choose(current.dialogue, show.line().id, option.id(), fx);
    }

    @Test
    void promiseThenBetrayal() {
        talk(miron); expect("По ночам из леса");
        answer("Кто ещё живёт"); expect("Травница Вера");           // loop back to the greeting
        answer("Продолжить"); expect("По ночам из леса");
        answer("Чем я могу помочь"); answer("Берусь"); expect("Удачи");
        assertTrue(active.contains(night));

        talk(miron); expect("всё ещё бродят");

        talk(vera); expect("Нечасто ко мне заходят");
        answer("Мирон говорит"); expect("понижает голос");
        answer("Продолжить"); expect("проклятый амулет");
        answer("Продолжить"); expect("не говори Мирону");
        answer("Обещаю молчать");
        assertTrue(flags.containsAll(Set.of("узнал_тайну", "обещал_вере")));

        talk(vera); expect("Сначала разберись с мертвецами");

        ready.add(night);                                          // three zombies defeated
        talk(miron); expect("Ты справился"); answer("непросто"); expect("вернутся");
        assertTrue(finished.contains(night));

        talk(miron); expect("ты что-то узнал");
        answer("Беда в амулете"); expect("Отнеси его Вере");
        assertTrue(flags.contains("нарушил_обещание"));
        answer("Отнесу");
        assertTrue(active.contains(cleanse));

        talk(vera); expect("Ты обещал молчать");                   // reproach only once
        answer("Продолжить"); expect("4 осколка аметиста");
        talk(vera); expect("4 осколка аметиста");

        ready.add(cleanse);
        talk(vera); expect("Аметисты!"); answer("Держи"); expect("Амулет чист");
        talk(vera); expect("спит спокойно");
        talk(miron); expect("Ян снова смеётся");
    }

    @Test
    void keepingThePromiseLeadsToTheCharm() {
        active.add(night);
        talk(vera); answer("Мирон говорит"); answer("Продолжить"); answer("Продолжить"); answer("Обещаю молчать");
        ready.add(night);
        talk(miron); answer("непросто");
        talk(miron); answer("Нет, ничего"); expect("Если что-то узнаешь");
        assertFalse(flags.contains("рассказал_мирону"));

        talk(vera); expect("Ты сдержал слово");
        answer("Принесу");
        assertTrue(active.contains(cleanse));
        talk(miron); expect("ты что-то узнал");                    // Miron still suspects but was never told
    }

    @Test
    void rudenessCanBeForgiven() {
        talk(vera); answer("бабкины сказки"); expect("некогда с тобой говорить");
        talk(vera); expect("не разговариваю с грубиянами");
        answer("Ну и ладно");
        assertInstanceOf(GraphEngine.End.class, step);
        talk(vera); answer("Прости"); expect("Забудем");
        assertFalse(flags.contains("нагрубил_вере"));
        answer("Продолжить"); expect("Нечасто ко мне заходят");
    }

    @Test
    void borisForgesASwordFromIronAndTalksAboutTheWeather() throws Exception {
        PackModel.Npc boris = p.npcs.stream().filter(n -> n.name.equals("Борис")).findFirst().orElseThrow();
        Set<String> facts = new HashSet<>();
        java.util.List<String> log = new java.util.ArrayList<>();
        GraphEngine.Effects world = new GraphEngine.Effects() {
            public boolean test(PackModel.Node n) { return facts.contains(n.param("test")); }
            public void act(PackModel.Node n) { log.add(n.param("action") + ":" + n.param("item") + n.param("sound") + n.param("particle")); }
        };
        current = boris;
        step = GraphEngine.start(boris.dialogue, world); expect("Спокойный сегодня");
        facts.add("raining");
        step = GraphEngine.start(boris.dialogue, world); expect("доспех ржавеет");
        facts.add("timeIs");
        step = GraphEngine.start(boris.dialogue, world); expect("{player}");   // placeholder is filled by the mod
        facts.add("hasItem");
        step = GraphEngine.start(boris.dialogue, world); expect("выкую тебе меч");
        var show = (GraphEngine.Show) step;
        step = GraphEngine.choose(boris.dialogue, show.line().id, show.options().get(0).id(), world);
        expect("Острый");
        assertEquals(java.util.List.of("takeItem:minecraft:iron_ingot", "playSound:minecraft:block.anvil.use",
                "particles:minecraft:crit", "giveItem:minecraft:iron_sword"), log);
        assertEquals("minecraft:cat", p.npcs.stream().filter(n -> n.name.equals("Пушок")).findFirst().orElseThrow().appearance.model);
        assertEquals(6, boris.equipment.getClass().getFields().length);
        assertEquals("minecraft:iron_sword", boris.equipment.mainHand);
    }

    @Test
    void borisOffersAOnceQuestionAPersuasionCheckAndALockedAnswer() {
        PackModel.Npc boris = p.npcs.stream().filter(n -> n.name.equals("Борис")).findFirst().orElseThrow();
        var calm = (GraphEngine.Show) GraphEngine.start(boris.dialogue, fx);
        assertEquals(java.util.List.of("Как служба?", "[Убеждение 30%] Одолжи мне щит на ночь.", "[Авторитет 3] Именем старосты — пропусти меня на склад.", "У меня есть железо для меча."),
                calm.options().stream().map(GraphEngine.Option::text).toList());
        assertEquals("нужен Авторитет 3", calm.options().get(2).locked());
        assertEquals("нужно 3 железных слитка", calm.options().get(3).locked());
        current = boris;
        step = calm;
        answer("Как служба?");
        expect("лучше скучно");
        var again = (GraphEngine.Show) GraphEngine.start(boris.dialogue, fx);
        assertFalse(again.options().stream().anyMatch(o -> o.text().equals("Как служба?")));   // asked once — gone
    }

    @Test
    void tellingTheTruthWithoutPromiseIsNoBetrayal() {
        talk(vera); answer("Мирон говорит"); answer("Продолжить"); answer("Продолжить"); answer("должен знать правду");
        talk(vera); expect("Ты собирался рассказать Мирону");
        finished.add(night);
        talk(miron); answer("Беда в амулете"); answer("Отнесу");
        assertFalse(flags.contains("нарушил_обещание"));
        talk(vera); expect("4 осколка аметиста");                  // no reproach
        talk(miron); expect("Вера взялась за амулет");
    }
}
