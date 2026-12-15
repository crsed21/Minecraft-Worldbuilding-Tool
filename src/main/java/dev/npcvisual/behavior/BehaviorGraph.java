package dev.npcvisual.behavior;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Portable visual document, stored in the generated script's first comment. */
public class BehaviorGraph {
    public static final String PREFIX="// NPCVISUAL:1:";
    private static final Gson JSON=new Gson();
    public int version=1;
    public int nextId=1;
    public List<Block> blocks=new ArrayList<>();
    public static class Block {
        public int id;
        public String kind, value="";
        public int next=-1, otherwise=-1;
        public double x,y;
    }
    public enum Kind {
        INIT("Появление NPC",0,""), INTERACT("Игрок взаимодействует",0,""), TICK("Периодическое обновление",0,""), DAMAGED("NPC получает урон",0,""), DIED("NPC погибает",0,""), TIMER("Срабатывает таймер",0,""),
        PLAYER("Есть игрок в событии?",1,""), HEALTH_BELOW("Здоровье меньше?",1,"10"), QUEST_ACTIVE("Квест активен у игрока?",1,"1"), QUEST_FINISHED("Квест выполнен?",1,"1"), TIMER_ID("Номер таймера равен?",1,"1"),
        SAY("NPC говорит",2,"Привет!"), MESSAGE("Сообщение игроку",2,"Добро пожаловать"), HEALTH("Установить здоровье",2,"20"), COMMAND("Выполнить команду",2,"say Привет"), START_QUEST("Начать квест",2,"1"), FINISH_QUEST("Завершить квест",2,"1"), TIMER_START("Таймер: ID, тики, повтор",2,"1, 100, false"), TIMER_STOP("Остановить таймер",2,"1");
        public final String label,initial; public final int category;
        Kind(String label,int category,String initial){this.label=label;this.category=category;this.initial=initial;}
    }
    public Block add(Kind kind) { Block b=new Block();b.id=nextId++;b.kind=kind.name();b.value=kind.initial;b.x=blocks.size()*210;b.y=40;blocks.add(b);return b; }
    public Block get(int id){return blocks.stream().filter(b->b.id==id).findFirst().orElse(null);}
    public String json(){return JSON.toJson(this);}
    public static BehaviorGraph fromJson(String json){BehaviorGraph g=JSON.fromJson(json,BehaviorGraph.class);if(g==null||g.version!=1||g.blocks==null||g.blocks.size()>500)throw new IllegalArgumentException("Неподдерживаемый граф");return g;}
    public static BehaviorGraph fromScript(String script){
        if(!script.startsWith(PREFIX))throw new IllegalArgumentException("Это не визуальный граф");
        int end=script.indexOf('\n');if(end<0)throw new IllegalArgumentException("Повреждены данные графа");
        BehaviorGraph g=fromJson(new String(Base64.getDecoder().decode(script.substring(PREFIX.length(),end)),StandardCharsets.UTF_8));
        if(!g.compile().equals(script))throw new IllegalArgumentException("Скрипт изменён вручную: автоматическая перезапись отключена");return g;
    }
    private static String quote(String s){return JSON.toJson(s).replace("\u2028","\\u2028").replace("\u2029","\\u2029");}
    private static String number(String s,boolean integer){
        try { double n=Double.parseDouble(s.trim());if(!Double.isFinite(n)||n<0||n>Integer.MAX_VALUE||(integer&&n!=Math.rint(n)))throw new NumberFormatException();return integer?Integer.toString((int)n):Double.toString(n); }
        catch(Exception e){throw new IllegalArgumentException("Ожидается "+(integer?"целое ":"")+"неотрицательное число: "+s);}
    }
    private static final String HAS_PLAYER="(typeof event.player !== 'undefined' && event.player != null)";
    private String expression(Block b){return switch(Kind.valueOf(b.kind)) {
        case PLAYER->HAS_PLAYER;
        case HEALTH_BELOW->"event.npc.getHealth() < "+number(b.value,false);
        case QUEST_ACTIVE->HAS_PLAYER+" && event.player.hasActiveQuest("+number(b.value,true)+")";
        case QUEST_FINISHED->HAS_PLAYER+" && event.player.hasFinishedQuest("+number(b.value,true)+")";
        case TIMER_ID->"typeof event.id !== 'undefined' && event.id === "+number(b.value,true);
        default->throw new IllegalArgumentException("Не условие");
    };}
    private String action(Block b){return switch(Kind.valueOf(b.kind)) {
        case SAY->"event.npc.say("+quote(b.value)+");";
        case MESSAGE->"if "+HAS_PLAYER+" event.player.message("+quote(b.value)+");";
        case HEALTH->"event.npc.setHealth("+number(b.value,false)+");";
        case COMMAND->"event.npc.executeCommand("+quote(b.value)+");";
        case START_QUEST->"if "+HAS_PLAYER+" event.player.startQuest("+number(b.value,true)+");";
        case FINISH_QUEST->"if "+HAS_PLAYER+" event.player.finishQuest("+number(b.value,true)+");";
        case TIMER_STOP->"event.npc.getTimers().stop("+number(b.value,true)+");";
        case TIMER_START->{String[] p=b.value.split(",");if(p.length!=3||!(p[2].trim().equals("true")||p[2].trim().equals("false")))throw new IllegalArgumentException("Таймер: ID, тики, true/false");String ticks=number(p[1],true);if(ticks.equals("0"))throw new IllegalArgumentException("Интервал таймера должен быть больше нуля");yield "event.npc.getTimers().forceStart("+number(p[0],true)+", "+ticks+", "+p[2].trim()+");";}
        default->throw new IllegalArgumentException("Не действие");
    };}
    public void validate(){
        if(blocks.size()>500)throw new IllegalArgumentException("Максимум 500 блоков");
        Set<Integer> ids=new HashSet<>();
        for(Block b:blocks){
            if(b==null||b.id<0||!ids.add(b.id)||b.value==null)throw new IllegalArgumentException("Некорректные ID или значения блоков");
            Kind k=Kind.valueOf(b.kind);if(k.category==1)expression(b);if(k.category==2)action(b);
        }
        for(Block b:blocks)for(int target:new int[]{b.next,b.otherwise})if(target!=-1){Block t=get(target);if(t==null)throw new IllegalArgumentException("Связь ведёт к отсутствующему блоку");if(Kind.valueOf(t.kind).category==0)throw new IllegalArgumentException("Событие может быть только началом цепочки");}
        Set<Integer> done=new HashSet<>(),active=new HashSet<>();for(Block b:blocks)visit(b.id,done,active);
    }
    private void visit(int id,Set<Integer> done,Set<Integer> active){if(id==-1||done.contains(id))return;if(!active.add(id))throw new IllegalArgumentException("Цикл в графе. Для повторения используйте таймер.");Block b=get(id);visit(b.next,done,active);if(Kind.valueOf(b.kind).category==1)visit(b.otherwise,done,active);active.remove(id);done.add(id);}
    public String compile(){
        validate();StringBuilder out=new StringBuilder(PREFIX).append(Base64.getEncoder().encodeToString(json().getBytes(StandardCharsets.UTF_8))).append('\n');
        out.append("// Generated by NPC Visual Editor. Edit through the graph.\n");
        for(Kind kind:Kind.values())if(kind.category==0){
            List<Block> roots=blocks.stream().filter(b->b.kind.equals(kind.name())).toList();if(roots.isEmpty())continue;
            out.append("function ").append(kind.name().toLowerCase(Locale.ROOT)).append("(event) {\n");
            for(Block root:roots)out.append("  npcvisual_run(event, ").append(root.next).append(");\n");out.append("}\n");
        }
        out.append("function npcvisual_run(event, pc) {\n  var budget = 501;\n  while (pc !== -1 && budget-- > 0) {\n    switch (pc) {\n");
        for(Block b:blocks){Kind k=Kind.valueOf(b.kind);if(k.category==0)continue;out.append("      case ").append(b.id).append(": ");
            if(k.category==1)out.append("pc = (").append(expression(b)).append(") ? ").append(b.next).append(" : ").append(b.otherwise).append("; break;\n");
            else out.append(action(b)).append(" pc = ").append(b.next).append("; break;\n");
        }
        return out.append("      default: return;\n    }\n  }\n}\n").toString();
    }
}
