package dev.npcstudio.engine;

import dev.npcstudio.pack.PackLoader;
import dev.npcstudio.pack.PackModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Plays the test pack «Полигон» (editor/scripts/test-polygon.mjs) through the engine the mod uses. */
class PolygonPackTest {
    private PackModel.Project p;

    /** A simulated player with the same rules as the game for everything the pack uses. */
    private final Set<String> flags = new HashSet<>(), seen = new HashSet<>(), active = new HashSet<>(), ready = new HashSet<>(), finished = new HashSet<>();
    private final Map<String, Integer> vars = new HashMap<>(), skills = new HashMap<>();
    private final Set<String> facts = new HashSet<>();
    private final List<String> log = new ArrayList<>();
    private boolean luck = true;

    private final GraphEngine.Effects fx = new GraphEngine.Effects() {
        public boolean test(PackModel.Node n) {
            String q = n.param("questId");
            return switch (n.param("test")) {
                case "flagSet" -> flags.contains(n.param("flag"));
                case "varCompare" -> compare(vars.getOrDefault(n.param("var"), 0), n.param("cmp"), (int) n.number("value", 0));
                case "seenNode" -> seen.contains(n.param("node"));
                case "skillAtLeast" -> skill(n.param("skill")) >= n.number("value", 0);
                case "questActive" -> active.contains(q);
                case "questReady" -> active.contains(q) && ready.contains(q);
                case "questFinished" -> finished.contains(q);
                default -> facts.contains(n.param("test"));
            };
        }

        public void act(PackModel.Node n) {
            String a = n.param("action"), q = n.param("questId");
            int v = (int) n.number("value", 0);
            switch (a) {
                case "setFlag" -> flags.add(n.param("flag"));
                case "clearFlag" -> flags.remove(n.param("flag"));
                case "setVar" -> vars.put(n.param("var"), apply(vars.getOrDefault(n.param("var"), 0), n.param("op"), v));
                case "changeSkill" -> {
                    int max = p.skills.list.stream().filter(s -> s.id.equals(n.param("skill"))).mapToInt(s -> (int) s.max).findFirst().orElse(100);
                    skills.put(n.param("skill"), Math.max(0, Math.min(max, apply(skill(n.param("skill")), n.param("op"), v))));
                }
                case "startQuest" -> { if (!finished.contains(q)) active.add(q); }
                case "finishQuest" -> { if (ready.remove(q) && active.remove(q)) finished.add(q); }
                default -> {}
            }
            log.add(a + (n.param("command").isBlank() ? "" : " " + n.param("command")));
        }

        public void seen(PackModel.Node n) { seen.add(n.id); }
        public boolean wasSeen(String id) { return seen.contains(id); }
        public int variable(String name) { return vars.getOrDefault(name, 0); }
        public int skill(String id) { return skills.getOrDefault(id, 0); }
        public String skillName(String id) { return p.skills.list.stream().filter(s -> s.id.equals(id)).map(s -> s.name).findFirst().orElse(id); }
        public boolean roll(int chance) { log.add("roll " + chance); return luck; }
        public void schedule(int ticks, String next) { log.add("delay " + ticks); }
        public PackModel.Graph graph(String npcId) { return npc(npcId).dialogue; }
        public String pick(List<String> texts) { return texts.get(0); }
    };

    private static boolean compare(int a, String cmp, int b) {
        return switch (cmp) {
            case ">" -> a > b;
            case "==" -> a == b;
            case "<=" -> a <= b;
            case "<" -> a < b;
            case "!=" -> a != b;
            default -> a >= b;
        };
    }

    private static int apply(int cur, String op, int v) {
        return switch (op) { case "set" -> v; case "sub" -> cur - v; default -> cur + v; };
    }

    private PackModel.Npc npc(String idOrName) {
        return p.npcs.stream().filter(n -> n.id.equals(idOrName) || n.name.equals(idOrName)).findFirst().orElseThrow(() -> new AssertionError("нет NPC " + idOrName));
    }

    // ---------------------------------------------------------------- conversation helpers

    private PackModel.Npc talking;
    private GraphEngine.Step step;

    private void talk(String name) { talking = npc(name); step = GraphEngine.start(talking.dialogue, fx); }

    private GraphEngine.Show show() { return assertInstanceOf(GraphEngine.Show.class, step, "разговор закончился"); }

    private void expect(String fragment) {
        assertTrue(show().text().contains(fragment), "ожидалось «" + fragment + "», а было: " + show().text());
    }

    private List<String> options() { return show().options().stream().map(o -> o.text() + (o.locked() != null ? " [" + o.locked() + "]" : "")).toList(); }

    private boolean offers(String fragment) { return options().stream().anyMatch(o -> o.contains(fragment)); }

    private void answer(String fragment) {
        GraphEngine.Show s = show();
        GraphEngine.Option o = s.options().stream().filter(x -> x.text().contains(fragment)).findFirst()
                .orElseThrow(() -> new AssertionError("нет ответа «" + fragment + "» в " + options()));
        PackModel.Graph g = s.owner().isBlank() ? talking.dialogue : npc(s.owner()).dialogue;
        step = GraphEngine.choose(g, s.owner(), s.line().id, o.id(), fx, GraphEngine.selectable(s.options()));
    }

    @BeforeEach
    void load() throws Exception {
        p = PackLoader.load(Path.of("../editor/examples/polygon.npcpack"));
    }

    // ---------------------------------------------------------------- tests

    @Test
    void everyCharacterLoadsAndStartsTalking() {
        assertEquals(List.of("Гид", "Хранитель", "Мастер", "Заказчик", "Посыльный", "Торговец", "Стражник", "Бродяга", "Статуя", "Маг", "Кот", "Скелет", "Призрак", "Проходимый", "Путник", "Исчезающий"),
                p.npcs.stream().map(n -> n.name).toList());
        for (PackModel.Npc n : p.npcs) assertInstanceOf(GraphEngine.Show.class, GraphEngine.start(n.dialogue, fx), n.name);
        assertEquals(8, p.quests.size());
        assertEquals(List.of("logic", "encyclopedia", "perception", "persuasion", "authority", "deception", "empathy", "intuition", "occultism", "luck"),
                p.skills.list.stream().map(s -> s.id).toList());
        assertTrue(npc("Гид").dialogue.resume);
        assertEquals("minecraft:wandering_trader", npc("Торговец").appearance.model);
        assertEquals(4, npc("Торговец").trade.offers.size());
        assertTrue(npc("Призрак").appearance.invisible);
        assertFalse(npc("Призрак").appearance.hideName);
    }

    @Test
    void guideSpawnsEveryoneAndShowsTextFeatures() {
        talk("Гид"); expect("Я **{npc}**");
        answer("Расставь всех");
        assertEquals(15, log.stream().filter(l -> l.startsWith("runCommand execute positioned")).count());
        assertTrue(log.contains("runCommand execute positioned ~7 ~ ~0 run npcstudio spawn " + npc("Хранитель").id), log.toString());
        expect("Готово"); answer("Продолжить"); expect("Я **{npc}**");
        answer("оформление"); expect("[красный]");
        answer("Продолжить"); expect("рассказчика");
        assertEquals("narrator", show().line().param("speaker"));
        answer("Продолжить"); assertEquals(npc("Стражник").id, show().line().param("speaker"));
        answer("Продолжить"); assertEquals("minecraft:block.bell.use", show().line().param("sound"));
        answer("Продолжить"); answer("Продолжить"); expect("Я **{npc}**");
        answer("Перенеси меня"); expect("Я помню всё");                 // jump into the keeper's dialogue
        answer("Отметки"); expect("Отметки — это");                    // answers are chosen in the keeper's graph
        talk("Скелет"); answer("Переход внутри"); expect("внутри моего");
        answer("Продолжить"); answer("диалог Гида"); expect("**Хранитель** — отметки");
        talk("Гид"); answer("(Уйти молча)");
        assertInstanceOf(GraphEngine.End.class, step);
    }

    @Test
    void keeperRemembersFlagsVariablesAndAnswerConditions() {
        talk("Хранитель"); answer("Отметки");
        assertTrue(options().contains("Сними отметку. [отметки нет]"), options().toString());
        assertTrue(offers("пока отметки НЕТ"));
        answer("Блок условия"); expect("ни отметки");
        answer("Продолжить"); answer("Поставь отметку"); expect("поставлена");
        answer("Продолжить");
        assertTrue(options().contains("Сними отметку."));
        assertFalse(offers("пока отметки НЕТ"));
        answer("Есть ли у меня"); expect("Да, отметка есть");
        answer("Продолжить"); answer("Блок условия"); expect("Да: есть отметка");
        answer("Продолжить"); answer("Назад");

        answer("Счётчик"); answer("Сравни"); expect("равен 0");
        answer("Продолжить"); answer("Прибавь"); answer("Прибавь"); answer("Сравни"); expect("1 или 2");
        answer("Продолжить"); answer("Отними"); answer("Отними"); answer("Отними"); answer("Сравни"); expect("отрицательный");
        answer("Продолжить"); answer("Сделай 5"); answer("Сравни"); expect("от 3 до 5");
        answer("Продолжить"); answer("Сделай 5"); answer("Прибавь"); answer("Сравни"); expect("больше 5");
        answer("Продолжить"); expect("Счётчик — число");
        answer("Назад"); expect("Счётчик сейчас: **{var:счётчик}**");   // the mod fills {var:…}

        answer("Условия у ответов");
        assertTrue(offers("виден при счётчике ≥ 3"));
        assertTrue(options().contains("(Запертый ответ: нужен счётчик 5)"));
        assertTrue(options().contains("(И: отметка И счётчик ≥ 2)"));
        answer("Слышал ли"); expect("ещё не слышал");
        answer("Продолжить"); answer("Расскажи тайну"); expect("один раз");
        answer("Продолжить");
        assertFalse(offers("Расскажи тайну"));
        answer("Слышал ли"); expect("уже слышал");

        flags.clear(); vars.clear();
        talk("Хранитель"); answer("Условия у ответов");
        assertFalse(offers("виден при счётчике"));
        assertTrue(options().contains("(И: отметка И счётчик ≥ 2) [нужны отметка и счётчик ≥ 2]"));
        assertTrue(options().contains("(ИЛИ: отметка ИЛИ счётчик ≠ 0) [нужна отметка или счётчик не 0]"));
    }

    @Test
    void masterTeachesSkillsChecksAndPassiveLines() {
        skills.put("persuasion", 1);
        talk("Мастер"); answer("Проверки");
        assertTrue(offers("[Убеждение 30%] Уговорить тебя."), options().toString());
        assertTrue(offers("[Удача 10%] Испытать удачу"));
        assertFalse(offers("Именем закона"));
        assertTrue(options().contains("[Логика 5] Это же очевидно. [нужна Логика 5]"));
        luck = false; answer("Уговорить"); expect("провалена");
        luck = true; answer("Продолжить"); answer("Уговорить"); expect("пройдена");
        answer("Продолжить"); answer("Назад");

        answer("Пассивные"); expect("Посмотри на меня");
        answer("Продолжить"); expect("Если выше были строки");        // both passive lines skipped
        answer("Продолжить");
        answer("Подними Внимательность"); answer("Подними Внимательность"); answer("Подними Внимательность");
        assertEquals(3, skills.get("perception"));
        answer("Сделай Удачу"); answer("Продолжить");
        answer("Подними Оккультизм"); assertEquals(10, skills.get("occultism"));
        answer("Продолжить"); answer("Пассивные"); answer("Продолжить"); expect("[Внимательность] *У Мастера");
        skills.put("authority", 3); skills.put("logic", 5);
        answer("Продолжить"); expect("Если выше"); answer("Продолжить");
        answer("Проверки");
        assertTrue(offers("[Авторитет 3] Именем закона!"));
        assertTrue(options().contains("[Логика 5] Это же очевидно."));
        assertTrue(offers("[Удача 31%]"));                              // 10 + 7 × 3
    }

    @Test
    void clientHandsOutAndTakesBackEveryQuestKind() {
        PackModel.Quest bread = p.quests.get(0), news = p.quests.get(3), trip = p.quests.get(4);
        assertEquals(p.quests.get(1).id, bread.nextQuestId);
        assertEquals("chicken", p.quests.get(2).objective.target);
        assertEquals(npc("Посыльный").id, news.objective.target);
        assertEquals("visit", trip.objective.kind);

        talk("Заказчик"); answer("«Хлеб»"); expect("Принеси 3 хлеба"); answer("Беру");
        assertTrue(active.contains(bread.id));
        answer("сдать «Хлеб» без хлеба"); expect("не выполнено");
        assertTrue(active.contains(bread.id));
        answer("Продолжить"); answer("«Хлеб»"); expect("Жду 3 хлеба");
        ready.add(bread.id);
        answer("Продолжить"); answer("«Хлеб»"); expect("Держи награду"); answer("Сдать");
        assertTrue(finished.contains(bread.id));
        answer("«Пшеница»"); expect("выдаётся само");                  // the mod starts it automatically

        talk("Посыльный"); expect("Я просто гуляю");
        talk("Заказчик"); answer("«Весточка»"); answer("Беру");
        talk("Посыльный"); expect("ты от Заказчика");
    }

    @Test
    void behaviorUsesEveryEvent() {
        PackModel.Graph statue = npc("Статуя").behavior;
        for (String e : List.of("init", "tick", "interact", "damaged")) assertFalse(GraphEngine.events(statue, e).isEmpty(), e);
        assertTrue(GraphEngine.fire(statue, "interact", fx));
        assertEquals(List.of("say", "delay 40"), log);
        assertFalse(GraphEngine.events(npc("Стражник").behavior, "died").isEmpty());

        log.clear();
        GraphEngine.fire(npc("Торговец").behavior, "interact", fx);
        assertEquals(List.of("openDialogue"), log);
        facts.add("hasItem"); log.clear();
        GraphEngine.fire(npc("Торговец").behavior, "interact", fx);
        assertEquals(List.of("openTrade"), log);

        talk("Торговец"); expect("нет изумрудов");
        answer("Продолжить"); expect("Теперь торгуем");
        assertEquals(List.of("openTrade", "giveItem"), log);
        answer("Покажи товары");
        assertEquals("openTrade", log.get(log.size() - 1));
    }

    @Test void questCompletionMovesAndRemovesOnlyOnce() {
        String q=p.quests.stream().filter(x->x.title.equals("Пропуск на перемещение")).findFirst().orElseThrow().id;
        for(String name:List.of("Путник","Исчезающий")) {
            var g=npc(name).behavior;log.clear();
            GraphEngine.fire(g,"questFinished",fx);
            assertTrue(log.isEmpty(), "unrelated quest must not trigger actions");
        }
        finished.add(q);
        for(String name:List.of("Путник","Исчезающий")) {
            var g=npc(name).behavior;log.clear();GraphEngine.fire(g,"questFinished",fx);
            assertTrue(log.contains(name.equals("Путник")?"moveNpc":"disappearNpc"));
            log.clear();GraphEngine.fire(g,"questFinished",fx);assertTrue(log.isEmpty(), "must not repeat");
        }
        assertTrue(npc("Статуя").movement.frozen);
        assertEquals("solid",npc("Статуя").movement.collision);
        assertEquals("ghost",npc("Проходимый").movement.collision);
        assertTrue(npc("Исчезающий").life.respawn);
    }
}
