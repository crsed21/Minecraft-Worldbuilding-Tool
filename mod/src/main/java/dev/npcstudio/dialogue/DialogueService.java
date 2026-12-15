package dev.npcstudio.dialogue;

import dev.npcstudio.NpcStudioMod;
import dev.npcstudio.engine.GraphEngine;
import dev.npcstudio.entity.NpcEffects;
import dev.npcstudio.entity.StudioNpcEntity;
import dev.npcstudio.pack.PackModel;
import dev.npcstudio.pack.PackRegistry;
import dev.npcstudio.quest.QuestService;
import dev.npcstudio.util.Ids;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side conversations. The client only displays lines and sends the chosen option id; every rule
 * (conditions, quests, which options exist, skill checks) is evaluated here.
 */
public final class DialogueService {
    /** Max distance (blocks) between player and NPC while talking. */
    private static final double TALK_RANGE = 8;
    private static final int MAX_TEXT = 32000;
    private static final int NARRATOR_COLOR = 0x9A9286;

    /**
     * {@code owner}: NPC whose dialogue graph the current line is in ("" = the NPC being talked to);
     * {@code options}: ids of the answers that were shown and may be picked.
     */
    private record Session(int entityId, String owner, String lineId, List<String> options) {}

    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    private DialogueService() {}

    public static void open(ServerPlayerEntity player, StudioNpcEntity npc) {
        PackModel.Npc def = npc.definition();
        if (def == null) return;
        if (def.dialogue.node(def.dialogue.startNodeId) == null) {
            player.sendMessage(Text.literal(npc.getName().getString() + ": у этого NPC нет диалога.").formatted(Formatting.GRAY), true);
            return;
        }
        SESSIONS.remove(player.getUuid());
        npc.playTalkSound();
        NpcEffects fx = npc.effects(player, true);
        GraphEngine.Step step = resumed(player, def, fx);
        if (step == null) step = GraphEngine.start(def.dialogue, fx);
        show(player, npc, step, fx, true);
    }

    /** «Продолжать с места, где разговор оборвался»: the line where the last conversation stopped, if any. */
    private static GraphEngine.Step resumed(ServerPlayerEntity player, PackModel.Npc def, NpcEffects fx) {
        if (!def.dialogue.resume) return null;
        String where = QuestService.resumeAt(player, def.id);
        if (where == null) return null;
        int bar = where.indexOf('|');
        String owner = bar < 0 ? "" : where.substring(0, bar), lineId = where.substring(bar + 1);
        PackModel.Graph g = graphOf(def, owner);
        if (g == null || g.node(lineId) == null || !"npc".equals(g.node(lineId).kind)) return null;
        return GraphEngine.enter(g, owner, lineId, fx);
    }

    private static PackModel.Graph graphOf(PackModel.Npc talking, String owner) {
        if (owner == null || owner.isBlank()) return talking.dialogue;
        PackModel.Npc other = PackRegistry.npc(owner);
        return other == null ? null : other.dialogue;
    }

    /** Handles the client's choice. Stale or forged requests just close the conversation. */
    public static void choose(ServerPlayerEntity player, int entityId, String lineId, String optionId) {
        Session session = SESSIONS.get(player.getUuid());
        Entity entity = player.getServerWorld().getEntityById(entityId);
        if (session == null || session.entityId() != entityId || !session.lineId().equals(lineId)
                || !(entity instanceof StudioNpcEntity npc) || !npc.isAlive()
                || player.squaredDistanceTo(npc) > TALK_RANGE * TALK_RANGE || npc.definition() == null) {
            close(player, true);
            return;
        }
        PackModel.Graph g = graphOf(npc.definition(), session.owner());
        if (g == null) {
            close(player, true);
            return;
        }
        NpcEffects fx = npc.effects(player, true);
        show(player, npc, GraphEngine.choose(g, session.owner(), lineId, optionId, fx, session.options()), fx, false);
    }

    public static void close(ServerPlayerEntity player, boolean notifyClient) {
        SESSIONS.remove(player.getUuid());
        if (notifyClient) ServerPlayNetworking.send(player, NpcStudioMod.CLOSE_DIALOGUE, PacketByteBufs.empty());
    }

    public static boolean isTalkingTo(ServerPlayerEntity player, StudioNpcEntity npc) {
        Session s = SESSIONS.get(player.getUuid());
        return s != null && s.entityId() == npc.getId() && player.getWorld() == npc.getWorld();
    }
    public static void forget(UUID player) { SESSIONS.remove(player); }
    public static void clear() { SESSIONS.clear(); }

    /** The player currently talking to {@code npc}, or null. */
    public static ServerPlayerEntity talkingTo(StudioNpcEntity npc) {
        for (Map.Entry<UUID, Session> e : SESSIONS.entrySet()) {
            if (e.getValue().entityId() != npc.getId()) continue;
            ServerPlayerEntity p = npc.getServer().getPlayerManager().getPlayer(e.getKey());
            if (p != null && p.getWorld() == npc.getWorld()) return p;
        }
        return null;
    }

    /** {@code fresh}: a new conversation, so the client clears its transcript. */
    private static void show(ServerPlayerEntity player, StudioNpcEntity npc, GraphEngine.Step step, NpcEffects fx, boolean fresh) {
        PackModel.Npc def = npc.definition();
        if (fx.tradeRequested()) { // "Открыть торговлю": the talk ends, the trading window replaces it
            SESSIONS.remove(player.getUuid());
            if (def != null) QuestService.setResume(player, def.id, null);
            npc.openTrade(player);
            return;
        }
        if (!(step instanceof GraphEngine.Show show) || !player.isAlive()) {
            if (def != null) QuestService.setResume(player, def.id, null); // finished conversations start over
            close(player, true);
            return;
        }
        SESSIONS.put(player.getUuid(), new Session(npc.getId(), show.owner(), show.line().id, GraphEngine.selectable(show.options())));
        // Remember where we are, unless this is the last line (then the next talk starts from the beginning).
        if (def != null && def.dialogue.resume)
            QuestService.setResume(player, def.id, show.options().isEmpty() ? null : show.owner() + "|" + show.line().id);

        Speaker speaker = speaker(npc, def, show.line());
        SoundEvent lineSound = Ids.sound(show.line().param("sound"));
        if (lineSound != null) npc.getWorld().playSound(null, npc.getX(), npc.getY(), npc.getZ(), lineSound, SoundCategory.NEUTRAL, 1f, 1f);

        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeVarInt(npc.getId());
        buf.writeBoolean(fresh);
        buf.writeInt(speaker.color());
        buf.writeString(show.line().id);
        buf.writeString(limit(speaker.name()));
        buf.writeString(limit(NpcEffects.fill(show.text(), npc, player)));
        buf.writeInt(speaker.entityId());
        buf.writeBoolean(speaker.narration());
        buf.writeString(speaker.voice());
        buf.writeByte(fx.checkLabel() == null ? 0 : fx.checkSuccess() ? 1 : 2);
        buf.writeString(fx.checkLabel() == null ? "" : fx.checkLabel());
        buf.writeVarInt(show.options().size());
        for (GraphEngine.Option o : show.options()) {
            buf.writeString(o.id());
            buf.writeString(limit(NpcEffects.fill(o.text(), npc, player)));
            buf.writeBoolean(o.chosen());
            buf.writeString(o.locked() == null ? "" : limit(NpcEffects.fill(o.locked(), npc, player)));
            buf.writeVarInt(o.chance() + 1); // 0 = no skill check
        }
        ServerPlayNetworking.send(player, NpcStudioMod.OPEN_DIALOGUE, buf);
    }

    /** Who says a line: this NPC (default), the narrator, or another NPC of the project (param "speaker"). */
    private record Speaker(String name, int color, int entityId, boolean narration, String voice) {}

    private static Speaker speaker(StudioNpcEntity npc, PackModel.Npc def, PackModel.Node line) {
        String who = line.param("speaker");
        if ("narrator".equals(who)) return new Speaker("", NARRATOR_COLOR, -1, true, "");
        PackModel.Npc other = who.isBlank() ? null : PackRegistry.npc(who);
        if (other == null) return new Speaker(npc.getName().getString(), accent(def), npc.getId(), false, def == null ? "" : def.sounds.voice);
        // The other character's portrait is shown if it stands nearby.
        int entity = -1;
        double best = 24 * 24;
        for (StudioNpcEntity e : npc.getWorld().getEntitiesByClass(StudioNpcEntity.class, npc.getBoundingBox().expand(24), x -> other.id.equals(x.getNpcId()))) {
            double d = e.squaredDistanceTo(npc);
            if (d < best) { best = d; entity = e.getId(); }
        }
        return new Speaker(other.name.isBlank() ? "NPC" : other.name, accent(other), entity, false, other.sounds.voice);
    }

    /** NPC colour from the editor ("#rrggbb"), used for the speaker's name. */
    private static int accent(PackModel.Npc def) {
        String hex = def == null || def.appearance.accent == null ? "" : def.appearance.accent;
        try {
            return hex.matches("#[0-9a-fA-F]{6}") ? Integer.parseInt(hex.substring(1), 16) : 0xD6AA69;
        } catch (NumberFormatException e) {
            return 0xD6AA69;
        }
    }

    private static String limit(String s) { return s.length() > MAX_TEXT ? s.substring(0, MAX_TEXT) : s; }
}
