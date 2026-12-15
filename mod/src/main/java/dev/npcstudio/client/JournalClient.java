package dev.npcstudio.client;
import dev.npcstudio.quest.*;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import java.util.*;

public final class JournalClient {
 public static final Map<String,JournalData.Entry> entries=new LinkedHashMap<>();
 public static JournalData.View view=new JournalData.View();public static String tracked="";
 private static boolean loading=true;
 private static final Deque<String> notices=new ArrayDeque<>();private static String notice="";private static long until;
 public static void action(String a,String payload){if(MinecraftClient.getInstance().getNetworkHandler()==null)return;var b=PacketByteBufs.create();b.writeString(a,16);b.writeString(payload,131072);ClientPlayNetworking.send(JournalService.ACTION,b);}
 public static void read(JournalData.Entry e){if(e!=null&&e.unread){action("read",e.id+"|"+e.revision);e.unread=false;}}
 public static void init(){
  var key=net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(new KeyBinding("key.npcstudio.journal",InputUtil.Type.KEYSYM,GLFW.GLFW_KEY_J,"category.npcstudio"));
  ClientTickEvents.END_CLIENT_TICK.register(c->{while(key.wasPressed())if(c.player!=null&&c.currentScreen==null)action("open","");});
  ClientPlayConnectionEvents.DISCONNECT.register((h,c)->{entries.clear();tracked="";view=new JournalData.View();loading=true;notices.clear();notice="";});
  ClientPlayNetworking.registerGlobalReceiver(JournalService.ENTRY,(c,h,b,s)->{String json=b.readString(262144);c.execute(()->{var e=JournalService.JSON.fromJson(json,JournalData.Entry.class);var prev=entries.put(e.id,e);if(!loading&&e.unread&&(prev==null||prev.revision!=e.revision)){if(notices.size()<8)notices.add((prev==null?"Новое задание: ":"Обновлено: ")+e.title);}if(c.currentScreen instanceof JournalScreen screen)screen.updated(e);});});
  ClientPlayNetworking.registerGlobalReceiver(JournalService.META,(c,h,b,s)->{boolean open=b.readBoolean(),reset=b.readBoolean();String t=b.readString(120),v=b.readString(131072);c.execute(()->{if(reset){entries.clear();loading=true;notices.clear();notice="";}else loading=false;String previous=tracked;tracked=t;if(!reset&&c.currentScreen instanceof JournalScreen screen)screen.trackingChanged(previous,t);if(!(c.currentScreen instanceof JournalScreen))view=JournalService.JSON.fromJson(v,JournalData.View.class);if(open&&!(c.currentScreen instanceof JournalScreen))c.setScreen(new JournalScreen());});});
  HudRenderCallback.EVENT.register((ctx,delta)->{
   var c=MinecraftClient.getInstance();if(c.player==null||c.options.hudHidden||c.currentScreen!=null)return;
   int sw=c.getWindow().getScaledWidth();var e=entries.get(tracked);
   if(e!=null&&e.status.equals("active")){
    int w=Math.min(210,sw/2),x=sw-w-8,y=12;var lines=c.textRenderer.wrapLines(Text.literal(e.objectives.isEmpty()?"":e.objectives.get(0).text+" "+e.objectives.get(0).current+"/"+e.objectives.get(0).required),w-26);int h=32+Math.min(3,lines.size())*10;
    JournalSprites.panel(ctx,"button",x,y,w,h);JournalSprites.draw(ctx,"track",x+6,y+7,12,12);ctx.drawText(c.textRenderer,c.textRenderer.trimToWidth(e.title,w-30),x+22,y+9,0xDFBE78,false);for(int i=0;i<Math.min(3,lines.size());i++)ctx.drawText(c.textRenderer,lines.get(i),x+12,y+26+i*10,0xDED0B6,false);
   }
   long now=System.currentTimeMillis();if(now>=until&&!notices.isEmpty()){notice=notices.remove();until=now+3500;}
   if(now<until&&!notice.isEmpty()){int w=Math.min(290,sw-20),x=(sw-w)/2;JournalSprites.panel(ctx,"button_gold",x,8,w,31);ctx.drawText(c.textRenderer,c.textRenderer.trimToWidth(notice,w-20),x+10,19,0xE7D3AB,false);}
  });
 }
}
