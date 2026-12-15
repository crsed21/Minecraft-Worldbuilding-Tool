package dev.npcvisual.mixin;

import dev.npcvisual.ui.BehaviorGraphScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import noppes.npcs.client.gui.script.GuiScript;
import noppes.npcs.client.gui.script.GuiScriptInterface;
import noppes.npcs.client.gui.util.GuiNPCInterface;
import noppes.npcs.shared.client.gui.components.GuiButtonNop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiScriptInterface.class)
public abstract class ScriptMenuMixin extends GuiNPCInterface {
    @Inject(method="init",at=@At("TAIL"))
    private void button(CallbackInfo ci){
        if((Object)this instanceof GuiScript)addButton(new GuiButtonNop(this,902,guiLeft+imageWidth-160,guiTop-38,155,20,"Граф поведения NPC"));
    }
    @Inject(method="buttonEvent",at=@At("HEAD"),cancellable=true,remap=false)
    private void open(GuiButtonNop button,CallbackInfo ci){
        if(button.id==902&&(Object)this instanceof GuiScript script){
            script.save();
            MinecraftClient.getInstance().setScreen(new BehaviorGraphScreen((Screen)(Object)this));ci.cancel();
        }
    }
}
