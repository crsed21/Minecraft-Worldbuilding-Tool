package dev.npcstudio.dialogue;

import dev.npcstudio.NpcStudioMod;
import dev.npcstudio.entity.StudioNpcEntity;
import dev.npcstudio.pack.PackModel;
import dev.npcstudio.pack.PackRegistry;
import dev.npcstudio.quest.QuestService;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Speech bubbles over NPC heads, computed per player: «?» a quest of this NPC can be handed in, «!» this NPC
 * gives a quest the player has not taken yet, «…» the NPC can talk, the player stands close and has never talked to it.
 */
public final class NpcMarkers {
    public static final int NONE = 0, TALK = 1, QUEST = 2, TURN_IN = 3;
    private static final double RANGE = 48, TALK_RANGE = 8;

    private NpcMarkers() {}

    /** Sends every player the bubbles of the NPCs around them. Called once a second. */
    public static void sync(MinecraftServer server) {
        // Quests that start automatically after another one are never offered by an NPC.
        Set<String> chained = new HashSet<>();
        for (PackModel.Quest q : PackRegistry.quests()) if (q.nextQuestId != null) chained.add(q.nextQuestId);
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            List<int[]> marks = new ArrayList<>();
            for (StudioNpcEntity npc : player.getServerWorld().getEntitiesByClass(StudioNpcEntity.class, player.getBoundingBox().expand(RANGE), e -> e.isAlive())) {
                int marker = marker(player, npc, chained);
                if (marker != NONE) marks.add(new int[]{npc.getId(), marker});
            }
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeVarInt(marks.size());
            for (int[] m : marks) { buf.writeVarInt(m[0]); buf.writeByte(m[1]); }
            ServerPlayNetworking.send(player, NpcStudioMod.MARKERS, buf);
        }
    }

    static int marker(ServerPlayerEntity player, StudioNpcEntity npc, Set<String> chained) {
        PackModel.Npc def = npc.definition();
        if (def == null) return NONE;
        boolean offers = false;
        for (PackModel.Quest q : PackRegistry.quests()) {
            if (!def.id.equals(q.npcId)) continue;
            if (QuestService.isReady(player, q.id)) return TURN_IN;
            if (!chained.contains(q.id) && !QuestService.isActive(player, q.id) && !QuestService.isFinished(player, q.id)) offers = true;
        }
        if (offers) return QUEST;
        boolean talks = def.dialogue.node(def.dialogue.startNodeId) != null;
        if (!talks || player.squaredDistanceTo(npc) > TALK_RANGE * TALK_RANGE || hasTalked(player, def)) return NONE;
        return TALK;
    }

    /** The player has talked to this NPC before: saw at least one of its lines (the mod remembers every line seen). */
    static boolean hasTalked(ServerPlayerEntity player, PackModel.Npc def) {
        for (PackModel.Node n : def.dialogue.nodes)
            if ("npc".equals(n.kind) && QuestService.wasSeen(player, n.id)) return true;
        return false;
    }
}
