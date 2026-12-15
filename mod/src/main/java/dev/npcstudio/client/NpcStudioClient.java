package dev.npcstudio.client;

import dev.npcstudio.NpcStudioMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

import java.util.ArrayList;
import java.util.List;

public final class NpcStudioClient implements ClientModInitializer {
    /** Entity id → bubble (1 «…», 2 «!», 3 «?»), as last sent by the server. */
    private static volatile java.util.Map<Integer, Integer> MARKERS = java.util.Map.of();

    public static int marker(int entityId) { return MARKERS.getOrDefault(entityId, 0); }

    @Override
    public void onInitializeClient() {
        JournalClient.init();
        EntityRendererRegistry.register(NpcStudioMod.NPC, NpcRenderer::new);

        // Format written by DialogueService.show (keep both sides in step).
        ClientPlayNetworking.registerGlobalReceiver(NpcStudioMod.OPEN_DIALOGUE, (client, handler, buf, sender) -> {
            int entityId = buf.readVarInt();
            boolean fresh = buf.readBoolean();
            int color = buf.readInt();
            String lineId = buf.readString(), speaker = buf.readString(), text = buf.readString();
            int speakerEntity = buf.readInt();
            boolean narration = buf.readBoolean();
            String voice = buf.readString();
            int checkResult = buf.readByte();
            String checkLabel = buf.readString();
            int count = Math.min(buf.readVarInt(), 64);
            List<DialogueScreen.Option> options = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                String id = buf.readString(), optionText = buf.readString();
                boolean chosen = buf.readBoolean();
                String locked = buf.readString();
                int chance = buf.readVarInt() - 1;
                options.add(new DialogueScreen.Option(id, optionText, chosen, locked.isEmpty() ? null : locked, chance));
            }
            DialogueScreen.Line line = new DialogueScreen.Line(entityId, lineId, speaker, color, text, speakerEntity, narration, voice, checkResult, checkLabel);
            client.execute(() -> client.setScreen(new DialogueScreen(line, options, fresh)));
        });
        // Speech bubbles over NPC heads (NpcMarkers on the server), replaced as a whole every second.
        ClientPlayNetworking.registerGlobalReceiver(NpcStudioMod.MARKERS, (client, handler, buf, sender) -> {
            int count = Math.min(buf.readVarInt(), 4096);
            java.util.Map<Integer, Integer> next = new java.util.HashMap<>();
            for (int i = 0; i < count; i++) next.put(buf.readVarInt(), (int) buf.readByte());
            client.execute(() -> MARKERS = next);
        });
        // Character window: K asks the server for skills; the answer opens or refreshes the window.
        net.minecraft.client.option.KeyBinding openCharacter = net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(
                new net.minecraft.client.option.KeyBinding("key.npcstudio.character", net.minecraft.client.util.InputUtil.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_K, "category.npcstudio"));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openCharacter.wasPressed())
                if (client.player != null && client.currentScreen == null) ClientPlayNetworking.send(NpcStudioMod.OPEN_SKILLS, net.fabricmc.fabric.api.networking.v1.PacketByteBufs.empty());
        });
        ClientPlayNetworking.registerGlobalReceiver(NpcStudioMod.SKILLS, (client, handler, buf, sender) -> {
            int points = buf.readVarInt(), count = Math.min(buf.readVarInt(), 200);
            List<CharacterScreen.Skill> skills = new ArrayList<>();
            for (int i = 0; i < count; i++)
                skills.add(new CharacterScreen.Skill(buf.readString(), buf.readString(), buf.readString(), buf.readString(), buf.readVarInt(), buf.readVarInt()));
            client.execute(() -> {
                if (client.currentScreen instanceof CharacterScreen open) open.update(points, skills);
                else client.setScreen(new CharacterScreen(points, skills));
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(NpcStudioMod.CLOSE_DIALOGUE, (client, handler, buf, sender) ->
                client.execute(() -> { if (client.currentScreen instanceof DialogueScreen) client.setScreen(null); }));
    }
}
