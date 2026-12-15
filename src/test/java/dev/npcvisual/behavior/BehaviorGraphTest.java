package dev.npcvisual.behavior;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import dev.npcvisual.behavior.BehaviorGraph.Kind;

class BehaviorGraphTest {
    @Test void generatedProgramRunsBothBranchesInNashorn() throws Exception {
        BehaviorGraph g=new BehaviorGraph();var event=g.add(Kind.INTERACT);var condition=g.add(Kind.HEALTH_BELOW);var yes=g.add(Kind.SAY);var no=g.add(Kind.SAY);
        event.next=condition.id;condition.value="10";condition.next=yes.id;condition.otherwise=no.id;
        yes.value="Нужно лечение";no.value="Всё хорошо";
        var engine=new javax.script.ScriptEngineManager().getEngineByName("nashorn");assertNotNull(engine,"Original mod's Nashorn must be available");
        engine.eval(g.compile());engine.eval("var result='';var hp=5;var event={npc:{getHealth:function(){return hp;},say:function(s){result=s;}}};interact(event);");
        assertEquals(yes.value,engine.get("result"));engine.eval("hp=20;interact(event);");assertEquals(no.value,engine.get("result"));
    }
    @Test void graphRoundTripsWithoutExecutingText(){
        BehaviorGraph g=new BehaviorGraph();var event=g.add(Kind.INTERACT);var say=g.add(Kind.SAY);event.next=say.id;
        say.value="Привет\n\"; throw new Error('not code'); // */";
        String code=g.compile();assertEquals(code,BehaviorGraph.fromScript(code).compile());
        assertTrue(code.contains("\\n\\\"; throw"));assertTrue(code.contains("function interact(event)"));
    }
    @Test void branchesCompileAndCyclesAreRejected(){
        BehaviorGraph g=new BehaviorGraph();var event=g.add(Kind.TICK);var condition=g.add(Kind.HEALTH_BELOW);var action=g.add(Kind.SAY);
        event.next=condition.id;condition.next=action.id;condition.otherwise=-1;
        assertTrue(g.compile().contains("? "+action.id+" : -1"));
        action.next=condition.id;assertThrows(IllegalArgumentException.class,g::compile);
    }
    @Test void invalidNumbersDanglingLinksAndEventTargetsAreRejected(){
        BehaviorGraph g=new BehaviorGraph();var e=g.add(Kind.INIT);var h=g.add(Kind.HEALTH);e.next=h.id;
        h.value="NaN";assertThrows(IllegalArgumentException.class,g::compile);
        h.value="20";h.next=999;assertThrows(IllegalArgumentException.class,g::compile);
        h.next=e.id;assertThrows(IllegalArgumentException.class,g::compile);
    }
    @Test void manualScriptChangesCannotBeSilentlyOverwritten(){
        BehaviorGraph g=new BehaviorGraph();g.add(Kind.INTERACT);
        assertThrows(IllegalArgumentException.class,()->BehaviorGraph.fromScript(g.compile()+"\n// manual"));
    }
    @Test void timerParametersAreValidated(){
        BehaviorGraph g=new BehaviorGraph();var t=g.add(Kind.TIMER_START);t.value="1, 100, true";assertTrue(g.compile().contains("forceStart(1, 100, true)"));
        t.value="1, 0, true";assertThrows(IllegalArgumentException.class,g::compile);
        t.value="1, 100, alert(1)";assertThrows(IllegalArgumentException.class,g::compile);
    }
}
