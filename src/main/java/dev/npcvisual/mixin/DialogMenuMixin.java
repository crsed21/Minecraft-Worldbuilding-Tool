package dev.npcvisual.mixin;

import dev.npcvisual.ui.DialogGraphScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import noppes.npcs.client.gui.global.GuiNPCManageDialogs;
import noppes.npcs.client.gui.util.GuiNPCInterface2;
import noppes.npcs.controllers.data.DialogCategory;
import noppes.npcs.entity.EntityNPCInterface;
import noppes.npcs.shared.client.gui.components.GuiButtonNop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiNPCManageDialogs.class)
public abstract class DialogMenuMixin extends GuiNPCInterface2 {
    @Shadow(remap=false) private DialogCategory selectedCategory;
    protected DialogMenuMixin(EntityNPCInterface npc) { super(npc); }
    @Inject(method="init",at=@At("TAIL"))
    private void visualButton(CallbackInfo ci) {
        addButton(new GuiButtonNop(this,901,guiLeft+285,guiTop-41,130,20,"Визуальный граф"));
    }
    @Inject(method="buttonEvent",at=@At("HEAD"),cancellable=true,remap=false)
    private void openGraph(GuiButtonNop button,CallbackInfo ci) {
        if(button.id==901) {
            MinecraftClient.getInstance().setScreen(new DialogGraphScreen((Screen)(Object)this,selectedCategory)); ci.cancel();
        }
    }
}
