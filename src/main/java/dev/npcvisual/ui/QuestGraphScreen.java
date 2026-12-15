package dev.npcvisual.ui;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import noppes.npcs.controllers.QuestController;
import noppes.npcs.controllers.data.Quest;
import noppes.npcs.packets.Packets;
import noppes.npcs.packets.server.SPacketQuestSave;
import java.util.*;

/** Edits links/text without modifying objectives, rewards or repeat semantics. */
public class QuestGraphScreen extends GraphScreen {
    private final Map<Integer,Quest> drafts=new LinkedHashMap<>();
    private final Map<Integer,NbtCompound> baseline=new HashMap<>();
    private final Set<Integer> dirty=new LinkedHashSet<>();
    private final Deque<Map<Integer,NbtCompound>> undo=new ArrayDeque<>();
    private final Deque<Integer> pending=new ArrayDeque<>();
    private Integer waiting;
    private long deadline;
    private boolean uncertain;
    public QuestGraphScreen(Screen parent){
        super("Квесты",parent);
        QuestController.instance.quests.values().stream().sorted(Comparator.comparingInt(q->q.id)).forEach(q->{Quest d=new Quest(q.category);d.readNBT(nbt(q));drafts.put(d.id,d);baseline.put(d.id,nbt(q));});
        rebuild();status="Связи задают следующий квест. Цели и награды доступны в исходном редакторе.";
    }
    private static NbtCompound nbt(Quest q){return q.save(new NbtCompound());}
    private void snapshot(){Map<Integer,NbtCompound> snap=new HashMap<>();drafts.forEach((id,q)->snap.put(id,nbt(q)));undo.push(snap);if(undo.size()>30)undo.removeLast();}
    private void rebuild(){Map<String,Node> old=new HashMap<>(nodes);nodes.clear();edges.clear();int index=0;for(Quest q:drafts.values()){
        Node n=new Node(""+q.id,"#"+q.id+" · "+q.title,q.logText,0xff9a772c,(index%3)*230,(index/3)*140);index++;
        Node prev=old.get(n.id);if(prev!=null){n.x=prev.x;n.y=prev.y;}nodes.put(n.id,n);
        if(q.nextQuestid>=0)edges.add(new Edge(n.id,""+q.nextQuestid,"далее"));
    }}
    @Override protected boolean editable(){return waiting==null&&pending.isEmpty()&&!uncertain;}
    @Override protected void toolbar(){
        top("Сохранить",6,82,()->{if(editable())saveAll();});
        top("Отменить",92,72,()->{if(editable()&&!undo.isEmpty()){var snap=undo.pop();snap.forEach((id,data)->drafts.get(id).readNBT(data));dirty.clear();drafts.forEach((id,q)->{if(!nbt(q).equals(baseline.get(id)))dirty.add(id);});rebuild();}});
        top("Обзор",168,58,this::resetView);top("Назад",230,58,this::onClose);
    }
    @Override protected void inspector(){
        if(!editable())return;
        Quest q=selected==null?null:drafts.get(Integer.parseInt(selected));if(q==null)return;
        action("Название",()->editText(q.title,t->{snapshot();q.title=t.replace('\n',' ').trim();changed(q);}));
        action("Текст в журнале",()->editText(q.logText,t->{snapshot();q.logText=t;changed(q);}));
        action("Текст завершения",()->editText(q.completeText,t->{snapshot();q.completeText=t;changed(q);}));
        action("Связать следующий квест",this::startLink);
        action("Завершить цепочку",()->{snapshot();q.nextQuestid=-1;changed(q);});
        action("Цели / награды: назад",this::onClose);
    }
    private void changed(Quest q){dirty.add(q.id);rebuild();}
    @Override protected void connect(String from,String to){snapshot();Quest q=drafts.get(Integer.parseInt(from));q.nextQuestid=Integer.parseInt(to);changed(q);status="Связь изменена. Повторяемость квестов остаётся исходной.";}
    private void saveAll(){
        for(int id:dirty){Quest q=drafts.get(id),remote=QuestController.instance.quests.get(id);
            if(q.title.isBlank()){status="Название не должно быть пустым";return;}
            if(remote==null||!nbt(remote).equals(baseline.get(id))){status="Квест изменён извне. Переоткройте граф.";return;}
            if(q.nextQuestid>=0&&!drafts.containsKey(q.nextQuestid)){status="Следующий квест не существует";return;}
            for(Quest other:drafts.values())if(other.id!=id&&other.category.id==q.category.id&&other.title.equalsIgnoreCase(q.title)){status="Названия квестов в категории должны быть уникальными";return;}
        }
        pending.addAll(dirty);sendNext();refresh();
    }
    private void sendNext(){
        if(pending.isEmpty()){waiting=null;dirty.clear();undo.clear();status="Изменения подтверждены";refresh();return;}
        waiting=pending.removeFirst();Quest q=drafts.get(waiting);Packets.sendServer(new SPacketQuestSave(q.category.id,nbt(q)));deadline=System.currentTimeMillis()+15000;status="Отправка: "+q.title;
    }
    @Override public void tick(){super.tick();if(waiting==null)return;Quest remote=QuestController.instance.quests.get(waiting);
        if(remote!=null&&nbt(remote).equals(nbt(drafts.get(waiting)))){baseline.put(waiting,nbt(remote));sendNext();}
        else if(System.currentTimeMillis()>deadline){waiting=null;pending.clear();uncertain=true;status="Нет подтверждения; возможна частичная запись. Переоткройте граф.";refresh();}
    }
    @Override public void onClose(){
        if(waiting!=null){status="Дождитесь ответа сервера";return;}
        if(!dirty.isEmpty())client.setScreen(new ConfirmScreen(ok->{if(ok)client.setScreen(parent);else client.setScreen(this);},Text.literal("Выйти из графа?"),Text.literal("Несохранённые черновики будут потеряны; отправленные изменения остаются на сервере.")));
        else super.onClose();
    }
}
