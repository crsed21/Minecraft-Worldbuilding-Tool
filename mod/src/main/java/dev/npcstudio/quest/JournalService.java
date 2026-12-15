package dev.npcstudio.quest;

import com.google.gson.Gson;
import dev.npcstudio.pack.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import java.util.*;

/** Authoritative quest journal; clients can only mark read, track and save view preferences. */
public final class JournalService {
    public static final Identifier ENTRY=new Identifier("npcstudio","journal_entry"), META=new Identifier("npcstudio","journal_meta"), ACTION=new Identifier("npcstudio","journal_action");
    public static final Gson JSON=new Gson();
    private static final Map<UUID,Map<String,String>> SENT=new HashMap<>();
    private static QuestState state(ServerPlayerEntity p){return QuestState.get(p.getServer());}
    private static QuestState.PlayerQuests data(ServerPlayerEntity p){return state(p).of(p.getUuid());}
    private static long time(ServerPlayerEntity p){return p.getServerWorld().getTime();}
    public static void init(){
        ServerTickEvents.END_SERVER_TICK.register(server->{if(server.getTicks()%20==0)for(var p:server.getPlayerManager().getPlayerList()){reconcile(p);sync(p,false);}});
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->SENT.remove(h.player.getUuid()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(s->SENT.clear());
        ServerPlayNetworking.registerGlobalReceiver(ACTION,(server,p,h,b,s)->{
            String action=b.readString(16),payload=b.readString(131072);
            server.execute(()->{
                var d=data(p);
                switch(action){
                    case "open"->{reconcile(p);sync(p,true);return;}
                    case "track"->{if(payload.isEmpty()||d.active.contains(payload))d.trackedQuest=payload;}
                    case "read"->{int sep=payload.lastIndexOf('|');if(sep<0)return;var e=d.journal.get(payload.substring(0,sep));try{if(e!=null)e.read(Integer.parseInt(payload.substring(sep+1)));}catch(NumberFormatException ex){return;}}
                    case "view"->{try{var v=JSON.fromJson(payload,JournalData.View.class);if(v==null||!Set.of("active","finished","failed").contains(v.tab)||v.selected==null||v.search==null||v.expanded==null)return;v.search=v.search.substring(0,Math.min(100,v.search.length()));v.listScroll=Math.max(0,Math.min(100000,v.listScroll));v.detailScroll=Math.max(0,Math.min(100000,v.detailScroll));v.expanded.removeIf(id->!d.journal.containsKey(id));if(v.categorySelections==null)v.categorySelections=new LinkedHashMap<>();v.categorySelections.entrySet().removeIf(entry->{var quest=d.journal.get(entry.getValue());return quest==null||!quest.status.equals(entry.getKey());});d.journalView=v;}catch(RuntimeException ex){return;}}
                    default->{return;}
                }
                state(p).markDirty();sync(p,false);
            });
        });
    }
    public static void reset(ServerPlayerEntity p){SENT.remove(p.getUuid());sync(p,false);}
    public static void started(ServerPlayerEntity p,PackModel.Quest q){
        var e=snapshot(p,q);e.record(time(p),"Получено задание");data(p).journal.put(q.id,e);state(p).markDirty();
    }
    private static JournalData.Entry snapshot(ServerPlayerEntity p,PackModel.Quest q){
        var e=new JournalData.Entry();e.id=q.id;e.title=q.title;e.type="main".equals(q.type)?"main":"side";e.description=q.description;
        var o=new JournalData.Objective();o.id=q.id+":goal";o.text=goalText(q);o.required=QuestService.required(q);o.current=Math.min(o.required,QuestService.current(p,q));o.state=o.current>=o.required?"complete":"pending";e.objectives.add(o);
        var rewards=new ArrayList<String>();if(q.reward.count>0&&!q.reward.item.isBlank())rewards.add(q.reward.item+" ×"+(int)q.reward.count);if(q.reward.xp>0)rewards.add("Опыт: "+(int)q.reward.xp);if(q.reward.skillPoints>0)rewards.add("Очки навыков: "+(int)q.reward.skillPoints);e.reward=String.join(" • ",rewards);return e;
    }
    private static String goalText(PackModel.Quest q){
        return switch(q.objective.kind){
            case "collect"->"Собрать "+q.objective.target;
            case "kill"->"Победить "+q.objective.target;
            case "talk"->{var n=PackRegistry.npc(q.objective.target);yield "Поговорить с "+(n==null?q.objective.target:n.name);}
            default->"Дойти до точки "+(int)q.objective.area.x+" "+(int)q.objective.area.y+" "+(int)q.objective.area.z;
        };
    }
    public static void ended(ServerPlayerEntity p,PackModel.Quest q,String status){
        var d=data(p);var e=d.journal.computeIfAbsent(q.id,id->snapshot(p,q));e.end(status,time(p));if(q.id.equals(d.trackedQuest))d.trackedQuest="";state(p).markDirty();
    }
    public static void reconcile(ServerPlayerEntity p){
        var d=data(p);var ids=new LinkedHashSet<String>();ids.addAll(d.active);ids.addAll(d.finished);ids.addAll(d.failed);
        for(String id:ids){var q=PackRegistry.quest(id);var e=d.journal.get(id);
            if(e==null&&q!=null){e=snapshot(p,q);e.record(time(p),"Запись восстановлена из сохранённого прогресса");d.journal.put(id,e);state(p).markDirty();}
            if(e==null)continue;
            if(d.finished.contains(id)){if(e.end("finished",time(p)))state(p).markDirty();}
            else if(d.failed.contains(id)){if(e.end("failed",time(p)))state(p).markDirty();}
            else if(q!=null&&e.progress(QuestService.current(p,q),time(p)))state(p).markDirty();
        }
        if(!d.trackedQuest.isEmpty()&&!d.active.contains(d.trackedQuest)){d.trackedQuest="";state(p).markDirty();}
    }
    public static void sync(ServerPlayerEntity p,boolean open){
        if(!ServerPlayNetworking.canSend(p,ENTRY))return;
        boolean reset=!SENT.containsKey(p.getUuid());var cache=SENT.computeIfAbsent(p.getUuid(),id->new HashMap<>());var d=data(p);
        if(reset)meta(p,false,true);
        for(var e:d.journal.values()){
            String json=JSON.toJson(e);if(json.equals(cache.get(e.id)))continue;
            var b=PacketByteBufs.create();b.writeString(json,262144);ServerPlayNetworking.send(p,ENTRY,b);cache.put(e.id,json);
        }
        String meta=d.trackedQuest+JSON.toJson(d.journalView);if(open||reset||!meta.equals(cache.get("#meta"))){meta(p,open,false);cache.put("#meta",meta);}
    }
    private static void meta(ServerPlayerEntity p,boolean open,boolean reset){var d=data(p);var b=PacketByteBufs.create();b.writeBoolean(open);b.writeBoolean(reset);b.writeString(d.trackedQuest,120);b.writeString(JSON.toJson(d.journalView),131072);ServerPlayNetworking.send(p,META,b);}
}
