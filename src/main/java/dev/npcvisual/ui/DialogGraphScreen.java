package dev.npcvisual.ui;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import noppes.npcs.client.gui.global.GuiDialogEdit;
import noppes.npcs.client.gui.global.SubGuiNpcDialogOption;
import noppes.npcs.controllers.DialogController;
import noppes.npcs.controllers.data.*;
import noppes.npcs.packets.Packets;
import noppes.npcs.packets.server.SPacketDialogSave;
import noppes.npcs.shared.client.gui.components.GuiTextFieldNop;
import java.util.*;

public class DialogGraphScreen extends GraphScreen {
    private final Map<Integer,Dialog> drafts=new LinkedHashMap<>();
    private final Map<Integer,NbtCompound> baseline=new HashMap<>();
    private final Set<Integer> dirty=new LinkedHashSet<>();
    private final DialogCategory category;
    private int nextId=-2;
    private final Deque<Map<Integer,NbtCompound>> undo=new ArrayDeque<>();
    private final Map<Integer,DialogCategory> categories=new HashMap<>();
    private final Deque<Integer> pending=new ArrayDeque<>();
    private boolean saving, allocating, uncertain;
    private Integer waiting;
    private long deadline;
    private Set<Integer> knownIds;
    private NbtCompound expected;

    public DialogGraphScreen(Screen parent,DialogCategory category) {
        super("Диалоги",parent); this.category=category;
        DialogController.instance.dialogs.values().stream().sorted(Comparator.comparingInt(d->d.id)).forEach(d->{
            Dialog copy=copy(d); drafts.put(d.id,copy); categories.put(d.id,d.category); baseline.put(d.id,nbt(d));
        });
        rebuild(); arrange(); zoom=0.8;
    }
    private static NbtCompound nbt(Dialog d) { return d.save(new NbtCompound()); }
    private static Dialog copy(Dialog d) { Dialog c=new Dialog(d.category); c.readNBT(nbt(d)); return c; }
    private int owner(String id) { return Integer.parseInt(id.split(":")[0]); }
    private int slot(String id) { return id.contains(":")?Integer.parseInt(id.split(":")[1]):-1; }
    private Dialog current() { return selected==null?null:drafts.get(owner(selected)); }
    private void remember() {
        Map<Integer,NbtCompound> snap=new LinkedHashMap<>(); drafts.forEach((id,d)->snap.put(id,nbt(d))); undo.push(snap);
        if(undo.size()>30)undo.removeLast();
    }
    private void changed(Dialog d) { dirty.add(d.id); rebuild(); }
    private void rebuild() {
        Map<String,Node> old=new HashMap<>(nodes); nodes.clear(); edges.clear(); int row=0;
        for(Dialog d:drafts.values()) {
            // Include every category, since edges may cross category boundaries.
            double x=0,y=row++*145;
            put(old,new Node(""+d.id,"NPC #"+d.id+" · "+d.title,d.text,0xff326fa7,x,y));
            for(var entry:new TreeMap<>(d.options).entrySet()) {
                int s=entry.getKey(); DialogOption o=entry.getValue();
                if(o.optionType==2) continue;
                String key=d.id+":"+s;
                String suffix=switch(o.optionType) {case 0->"\n[Конец разговора]";case 3->"\n[Открыть роль]";case 4->"\n[Команда]";default->"";};
                put(old,new Node(key,"Игрок · ответ "+(s+1),o.title+suffix,0xff3c803f,230,y+s*110));
                edges.add(new Edge(""+d.id,key,""));
                if(o.optionType==1)edges.add(new Edge(key,""+o.dialogId,""));
            }
        }
    }
    private void put(Map<String,Node> old,Node n) {
        Node prev=old.get(n.id); if(prev!=null){n.x=prev.x;n.y=prev.y;} nodes.put(n.id,n);
    }
    private void arrange() {
        Map<Integer,Integer> depth=new HashMap<>();Set<Integer> incoming=new HashSet<>();
        for(Dialog d:drafts.values())for(DialogOption o:d.options.values())if(o.optionType==1)incoming.add(o.dialogId);
        Deque<Integer> queue=new ArrayDeque<>();
        for(Dialog d:drafts.values())if(!incoming.contains(d.id)){depth.put(d.id,0);queue.add(d.id);}
        for(Dialog seed:drafts.values()){
            if(queue.isEmpty()&&!depth.containsKey(seed.id)){depth.put(seed.id,0);queue.add(seed.id);}
            while(!queue.isEmpty()){
                int id=queue.removeFirst();Dialog d=drafts.get(id);
                for(DialogOption o:d.options.values())if(o.optionType==1&&drafts.containsKey(o.dialogId)&&!depth.containsKey(o.dialogId)){depth.put(o.dialogId,depth.get(id)+1);queue.add(o.dialogId);}
            }
        }
        Map<Integer,Double> heights=new HashMap<>();
        for(Dialog d:drafts.values()){
            int level=depth.getOrDefault(d.id,0);double y=heights.getOrDefault(level,0.0),x=level*460;
            Node n=nodes.get(""+d.id);n.x=x;n.y=y;int count=0;
            for(int s:new TreeSet<>(d.options.keySet())){Node answer=nodes.get(d.id+":"+s);if(answer!=null){answer.x=x+230;answer.y=y+count++*110;}}
            heights.put(level,y+Math.max(140,count*110+30));
        }
    }
    @Override protected boolean editable(){return !saving&&!uncertain;}
    @Override protected void toolbar() {
        top("+ NPC",6,65,()->{if(editable())addDialog();});
        top("Сохранить",75,82,()->{if(editable())saveAll();});
        top("Отменить",161,72,()->{if(editable())undo();});
        top("Обзор",237,58,this::resetView);
        top("Назад",299,58,this::onClose);
    }
    @Override protected void inspector() {
        if(!editable()) { action("Ожидание сервера",()->{});return; }
        Dialog d=current(); if(d==null){action("Выберите узел",()->{});return;}
        int slot=slot(selected);
        if(slot<0) {
            action("Название",()->editText(d.title,t->{remember();d.title=t.replace('\n',' ').trim();changed(d);}));
            action("Текст реплики",()->editText(d.text,t->{remember();d.text=t;changed(d);}));
            action("+ Ответ игрока",()->{
                for(int s=0;s<6;s++)if(!d.options.containsKey(s)||d.options.get(s).optionType==2){remember();DialogOption o=new DialogOption();o.slot=s;o.title="Новый ответ";o.optionType=0;d.options.put(s,o);changed(d);refresh();return;}
                status="В оригинальном моде максимум 6 ответов на реплику.";
            });
            action("Все свойства диалога",()->{
                remember(); client.setScreen(new GuiDialogEdit(d){
                    @Override public void save(){GuiTextFieldNop.unfocus();}
                    @Override public void close(){save();changed(d);client.setScreen(DialogGraphScreen.this);}
                });
            });
        }else {
            DialogOption o=d.options.get(slot);
            action("Текст ответа",()->editText(o.title,t->{remember();o.title=t;changed(d);}));
            action("Соединить с NPC",this::startLink);
            action("Завершить разговор",()->{remember();o.optionType=0;o.dialogId=-1;changed(d);});
            action("Все свойства ответа",()->{
                remember(); client.setScreen(new SubGuiNpcDialogOption(o){
                    @Override public void close(){GuiTextFieldNop.unfocus();changed(d);client.setScreen(DialogGraphScreen.this);}
                });
            });
            action("Удалить ответ",()->{remember();d.options.remove(slot);selected=""+d.id;changed(d);refresh();});
        }
    }
    @Override protected void connect(String from,String to) {
        if(slot(from)<0 || slot(to)>=0){status="Соедините ответ игрока с репликой NPC.";return;}
        remember();Dialog d=drafts.get(owner(from));DialogOption o=d.options.get(slot(from));
        o.optionType=1;o.dialogId=owner(to);changed(d);status="Переход изменён в черновике";
    }
    private void addDialog() {
        DialogCategory cat=current()!=null?current().category:category;
        if(cat==null){status="Сначала выберите категорию в обычном списке диалогов.";return;}
        remember();Dialog d=new Dialog(cat);d.id=nextId--;d.title="Новая реплика "+(-d.id);d.text="Текст NPC";
        while(drafts.values().stream().anyMatch(x->x.category.id==cat.id&&x.title.equalsIgnoreCase(d.title)))d.title+="_";
        drafts.put(d.id,d);categories.put(d.id,cat);changed(d);selected=""+d.id;
        Node n=nodes.get(selected);n.x=(sidebar/2.0-panX)/zoom-85;n.y=(height/2.0-panY)/zoom;
        refresh();
    }
    private void undo() {
        if(undo.isEmpty())return;
        Map<Integer,NbtCompound> snap=undo.pop();drafts.clear();
        snap.forEach((id,data)->{Dialog d=new Dialog(categories.get(id));d.readNBT(data);drafts.put(id,d);});
        dirty.clear();drafts.forEach((id,d)->{if(!nbt(d).equals(baseline.get(id)))dirty.add(id);});
        selected=null;rebuild();refresh();status="Последнее изменение отменено";
    }
    private void saveAll() {
        if(dirty.isEmpty()){status="Нет изменений";return;}
        for(int id:dirty){
            Dialog d=drafts.get(id);
            if(d.title.isBlank()){status="Название реплики не должно быть пустым";return;}
            for(Dialog other:drafts.values())if(other.id!=id&&other.category.id==d.category.id&&other.title.equalsIgnoreCase(d.title)){status="Названия в категории должны быть уникальными";return;}
            for(DialogOption o:d.options.values())if(o.optionType==1&&!drafts.containsKey(o.dialogId)){status="Есть ответ со ссылкой на отсутствующий диалог";return;}
            if(id>=0){Dialog remote=DialogController.instance.dialogs.get(id);if(remote==null||!nbt(remote).equals(baseline.get(id))){status="Диалог изменён извне. Переоткройте граф после сохранения своих текстов.";return;}}
        }
        saving=true;allocating=true;pending.clear();dirty.stream().filter(id->id<0).forEach(pending::add);sendNext();refresh();
    }
    private void sendNext() {
        if(pending.isEmpty()) {
            if(allocating){allocating=false;pending.addAll(dirty);}
            else {saving=false;undo.clear();dirty.clear();status="Данные подтверждены в синхронизированном состоянии";refresh();return;}
        }
        if(pending.isEmpty()){saving=false;return;}
        waiting=pending.removeFirst();Dialog d=copy(drafts.get(waiting));
        knownIds=new HashSet<>(DialogController.instance.dialogs.keySet());
        if(allocating){d.id=-1;d.options.clear();}
        expected=nbt(d);deadline=System.currentTimeMillis()+15000;
        Packets.sendServer(new SPacketDialogSave(d.category.id,expected));status="Отправка: "+d.title;
    }
    @Override public void tick() {
        super.tick();if(!saving||waiting==null)return;
        Dialog draft=drafts.get(waiting),remote=null;
        if(allocating){
            for(Dialog d:DialogController.instance.dialogs.values())if(!knownIds.contains(d.id)&&d.category.id==draft.category.id&&d.title.equals(draft.title)){remote=d;break;}
        }else remote=DialogController.instance.dialogs.get(waiting);
        if(remote!=null&&(allocating||nbt(remote).equals(expected))){
            if(allocating){
                int old=waiting,id=remote.id;drafts.remove(old);draft.id=id;drafts.put(id,draft);categories.put(id,draft.category);dirty.remove(old);dirty.add(id);
                for(Dialog d:drafts.values())for(DialogOption o:d.options.values())if(o.optionType==1&&o.dialogId==old){o.dialogId=id;dirty.add(d.id);}
                baseline.put(id,nbt(remote));selected=null;rebuild();
            }else baseline.put(waiting,nbt(remote));
            waiting=null;sendNext();
        }else if(System.currentTimeMillis()>deadline){saving=false;uncertain=true;status="Нет подтверждения. Возможна частичная запись: проверьте права и переоткройте граф.";refresh();}
    }
    @Override public void onClose() {
        if(saving){status="Дождитесь завершения отправки";return;}
        if(!dirty.isEmpty())client.setScreen(new ConfirmScreen(ok->{if(ok)client.setScreen(parent);else client.setScreen(this);},Text.literal("Выйти из графа?"),Text.literal(uncertain?"Часть изменений могла сохраниться. Остальные черновики будут потеряны.":"Несохранённые изменения будут потеряны.")));
        else super.onClose();
    }
}
