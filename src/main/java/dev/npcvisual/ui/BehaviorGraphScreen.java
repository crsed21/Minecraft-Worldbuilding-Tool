package dev.npcvisual.ui;

import dev.npcvisual.behavior.BehaviorGraph;
import dev.npcvisual.behavior.BehaviorGraph.Block;
import dev.npcvisual.behavior.BehaviorGraph.Kind;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.nbt.*;
import net.minecraft.text.Text;
import noppes.npcs.packets.Packets;
import noppes.npcs.packets.server.SPacketScriptGet;
import noppes.npcs.packets.server.SPacketScriptSave;
import noppes.npcs.shared.client.gui.listeners.IGuiData;
import java.util.*;

public class BehaviorGraphScreen extends GraphScreen implements IGuiData {
    private BehaviorGraph graph=new BehaviorGraph();
    private NbtCompound baseline,expected;
    private boolean requested,dirty,pending,preflight,falseBranch,failed;
    private long deadline;
    private final Deque<String> undo=new ArrayDeque<>();
    public BehaviorGraphScreen(Screen parent){super("Поведение NPC",parent);status="Загрузка данных NPC...";}
    @Override protected boolean editable(){return baseline!=null&&!pending&&!failed;}
    private void snapshot(){syncPositions();undo.push(graph.json());if(undo.size()>30)undo.removeLast();}
    private void syncPositions(){for(Block b:graph.blocks){Node n=nodes.get(""+b.id);if(n!=null){b.x=n.x;b.y=n.y;}}}
    private void rebuild(){
        nodes.clear();edges.clear();
        for(Block b:graph.blocks){Kind k=Kind.valueOf(b.kind);nodes.put(""+b.id,new Node(""+b.id,k.label,b.value,k.category==0?0xff9565c1:k.category==1?0xffa57628:0xff326fa7,b.x,b.y));
            if(b.next!=-1)edges.add(new Edge(""+b.id,""+b.next,k.category==1?"да":""));
            if(k.category==1&&b.otherwise!=-1)edges.add(new Edge(""+b.id,""+b.otherwise,"нет"));
        }
    }
    @Override protected void toolbar(){
        top("+ Блок",6,70,()->{if(editable())palette();});
        top("Сохранить",80,82,()->{if(editable())saveGraph();});
        top("Отменить",166,72,()->{if(editable()&&!undo.isEmpty()){graph=BehaviorGraph.fromJson(undo.pop());dirty=true;selected=null;rebuild();refresh();}});
        top("Обзор",242,58,this::resetView);top("Назад",304,58,this::onClose);
    }
    private Block current(){return selected==null?null:graph.get(Integer.parseInt(selected));}
    @Override protected void inspector(){
        if(!editable()){action("Ожидание данных",()->{});return;}
        Block b=current();if(b==null){action("Добавить блок",this::palette);return;}
        Kind kind=Kind.valueOf(b.kind);
        if(!kind.initial.isBlank())action("Изменить: "+b.value,()->editText(b.value,t->{snapshot();b.value=t;dirty=true;rebuild();}));
        action(kind.category==1?"Связать ветку ДА":"Связать следующий",()->{falseBranch=false;startLink();});
        if(kind.category==1)action("Связать ветку НЕТ",()->{falseBranch=true;startLink();});
        action("Разорвать связи",()->{snapshot();b.next=-1;b.otherwise=-1;dirty=true;rebuild();});
        action("Удалить блок",()->{snapshot();graph.blocks.remove(b);for(Block other:graph.blocks){if(other.next==b.id)other.next=-1;if(other.otherwise==b.id)other.otherwise=-1;}selected=null;dirty=true;rebuild();refresh();});
    }
    private void palette(){
        client.setScreen(new Screen(Text.literal("Блоки поведения")){
            private int page;
            @Override protected void init(){
                clearChildren();Kind[] kinds=Kind.values();int rows=Math.max(1,(height-65)/25),perPage=rows*2;
                for(int i=page*perPage;i<Math.min(kinds.length,(page+1)*perPage);i++){
                    Kind k=kinds[i];int index=i-page*perPage;int w=Math.min(220,(width-30)/2);
                    addDrawableChild(ButtonWidget.builder(Text.literal(k.label),button->{snapshot();Block b=graph.add(k);b.x=(sidebar/2.0-panX)/zoom;b.y=(height/2.0-panY)/zoom;dirty=true;selected=""+b.id;rebuild();client.setScreen(BehaviorGraphScreen.this);}).dimensions(10+(index/rows)*(w+8),35+(index%rows)*25,w,20).build());
                }
                addDrawableChild(ButtonWidget.builder(Text.literal("Назад"),b->onClose()).dimensions(10,height-25,80,20).build());
                if(kinds.length>perPage)addDrawableChild(ButtonWidget.builder(Text.literal("Следующая страница"),b->{page=(page+1)%((kinds.length+perPage-1)/perPage);init();}).dimensions(100,height-25,165,20).build());
            }
            @Override public void render(net.minecraft.client.gui.DrawContext c,int x,int y,float d){renderBackground(c);c.drawText(textRenderer,"События • условия • действия",10,12,0xffffffff,false);super.render(c,x,y,d);}
            @Override public void onClose(){client.setScreen(BehaviorGraphScreen.this);}
        });
    }
    @Override protected void connect(String from,String to){
        Block a=graph.get(Integer.parseInt(from)),b=graph.get(Integer.parseInt(to));
        snapshot();int prev=falseBranch?a.otherwise:a.next;
        if(falseBranch&&Kind.valueOf(a.kind).category==1)a.otherwise=b.id;else a.next=b.id;
        try{graph.validate();dirty=true;status="Связь добавлена";}
        catch(IllegalArgumentException e){if(falseBranch&&Kind.valueOf(a.kind).category==1)a.otherwise=prev;else a.next=prev;status=e.getMessage();undo.pop();}
        falseBranch=false;syncPositions();rebuild();
    }
    private NbtCompound relevant(NbtCompound data){NbtCompound result=new NbtCompound();result.put("Scripts",data.getList("Scripts",10).copy());result.putString("ScriptLanguage",data.getString("ScriptLanguage"));result.putBoolean("ScriptEnabled",data.getBoolean("ScriptEnabled"));return result;}
    @Override public void setGuiData(NbtCompound data){
        NbtCompound server=relevant(data);
        if(preflight){
            preflight=false;
            if(!server.equals(baseline)){pending=false;failed=true;status="Скрипты изменены извне. Переоткройте граф.";refresh();return;}
            Packets.sendServer(new SPacketScriptSave(0,expected));Packets.sendServer(new SPacketScriptGet(0));deadline=System.currentTimeMillis()+15000;return;
        }
        if(pending){
            pending=false;
            if(server.equals(expected)){baseline=server;dirty=false;undo.clear();status="Граф сохранён и прочитан с сервера";if(parent instanceof noppes.npcs.client.gui.script.GuiScript p)p.setGuiData(data);}
            else {failed=true;status="Сервер не подтвердил запись. Проверьте права на скрипты.";}
            refresh();return;
        }
        if(baseline!=null)return;
        baseline=server;
        String lang=server.getString("ScriptLanguage");
        if(!lang.equalsIgnoreCase("ECMAScript")&&!lang.equalsIgnoreCase("JavaScript")&&!lang.equalsIgnoreCase("nashorn")){failed=true;status="Граф требует JavaScript. Смена языка существующих скриптов отключена.";refresh();return;}
        try{
            int count=0;
            for(NbtElement el:server.getList("Scripts",10)) {String code=((NbtCompound)el).getString("Script");if(code.startsWith(BehaviorGraph.PREFIX)){graph=BehaviorGraph.fromScript(code);count++;}}
            if(count>1)throw new IllegalArgumentException("Несколько вкладок графа: сначала устраните дубликаты");
            if(count==0){Block a=graph.add(Kind.INTERACT);Block b=graph.add(Kind.SAY);a.next=b.id;dirty=true;}
            status="Граф: событие → условие → действие. Другие вкладки скриптов сохраняются.";rebuild();
        }catch(Exception e){failed=true;status=e.getMessage();}
        refresh();
    }
    private void saveGraph(){
        try{
            syncPositions();String code=graph.compile();expected=baseline.copy();NbtList scripts=expected.getList("Scripts",10);boolean replaced=false;
            for(NbtElement el:scripts){NbtCompound entry=(NbtCompound)el;if(entry.getString("Script").startsWith(BehaviorGraph.PREFIX)){entry.putString("Script",code);replaced=true;}}
            if(!replaced){if(scripts.size()>=40)throw new IllegalArgumentException("Достигнут лимит 40 вкладок скриптов");NbtCompound entry=new NbtCompound();entry.putString("Script",code);entry.put("ScriptList",new NbtList());entry.put("Console",new NbtList());scripts.add(entry);}
            expected.put("Scripts",scripts);expected.putBoolean("ScriptEnabled",true);
            Runnable save=()->{pending=true;preflight=true;deadline=System.currentTimeMillis()+15000;Packets.sendServer(new SPacketScriptGet(0));status="Проверка и отправка...";refresh();};
            if(!baseline.getBoolean("ScriptEnabled"))client.setScreen(new ConfirmScreen(ok->{client.setScreen(this);if(ok)save.run();},Text.literal("Включить скрипты NPC?"),Text.literal("Это включит граф и все существующие вкладки скриптов этого NPC.")));
            else save.run();
        }catch(IllegalArgumentException e){status=e.getMessage();}
    }
    @Override public void tick(){
        super.tick();if(!requested){requested=true;deadline=System.currentTimeMillis()+15000;Packets.sendServer(new SPacketScriptGet(0));}
        if((baseline==null||pending)&&System.currentTimeMillis()>deadline){pending=false;preflight=false;failed=true;status="Нет ответа сервера. Проверьте подключение и права, затем переоткройте граф.";refresh();}
    }
    @Override public void onClose(){
        if(pending){status="Дождитесь ответа сервера";return;}
        if(dirty)client.setScreen(new ConfirmScreen(ok->{if(ok)client.setScreen(parent);else client.setScreen(this);},Text.literal("Выйти без сохранения?"),Text.literal("Черновик поведения будет потерян.")));
        else super.onClose();
    }
}
