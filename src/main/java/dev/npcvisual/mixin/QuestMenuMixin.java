package dev.npcvisual.mixin;

import dev.npcvisual.ui.QuestGraphScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import noppes.npcs.client.gui.global.GuiNPCManageQuest;
import noppes.npcs.client.gui.util.GuiNPCInterface2;
import noppes.npcs.entity.EntityNPCInterface;
import noppes.npcs.shared.client.gui.components.GuiButtonNop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiNPCManageQuest.class)
public abstract class QuestMenuMixin extends GuiNPCInterface2 {
    protected QuestMenuMixin(EntityNPCInterface npc){super(npc);}
    @Inject(method="init",at=@At("TAIL"))
    private void button(CallbackInfo ci){addButton(new GuiButtonNop(this,903,guiLeft+285,guiTop-41,130,20,"Граф квестов"));}
    @Inject(method="buttonEvent",at=@At("HEAD"),cancellable=true,remap=false)
    private void open(GuiButtonNop button,CallbackInfo ci){if(button.id==903){MinecraftClient.getInstance().setScreen(new QuestGraphScreen((Screen)(Object)this));ci.cancel();}}
}
