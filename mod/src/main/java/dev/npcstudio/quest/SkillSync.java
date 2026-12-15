package dev.npcstudio.quest;

import dev.npcstudio.NpcStudioMod;
import dev.npcstudio.pack.PackModel;
import dev.npcstudio.pack.PackRegistry;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;

/** Sends the character window its data: free points and every skill with its level. */
public final class SkillSync {
    private SkillSync() {}

    public static void send(ServerPlayerEntity player) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeVarInt(QuestService.skillPoints(player));
        buf.writeVarInt(PackRegistry.skills().size());
        for (PackModel.Skill s : PackRegistry.skills()) {
            buf.writeString(s.id);
            buf.writeString(s.name);
            buf.writeString(s.group);
            buf.writeString(s.description.length() > 500 ? s.description.substring(0, 500) : s.description);
            buf.writeVarInt(QuestService.skillLevel(player, s.id));
            buf.writeVarInt((int) s.max);
        }
        ServerPlayNetworking.send(player, NpcStudioMod.SKILLS, buf);
    }
}
