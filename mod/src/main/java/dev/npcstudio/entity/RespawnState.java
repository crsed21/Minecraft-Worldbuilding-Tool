package dev.npcstudio.entity;

import dev.npcstudio.NpcStudioMod;
import dev.npcstudio.pack.PackModel;
import dev.npcstudio.pack.PackRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** NPCs waiting to come back after death. Stored in the world save, so it survives restarts. */
public final class RespawnState extends PersistentState {
    private record Entry(String npcId, Identifier world, double x, double y, double z, float yaw, long due, NbtCompound home) {}

    private final List<Entry> entries = new ArrayList<>();

    public static RespawnState get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager()
                .getOrCreate(RespawnState::fromNbt, RespawnState::new, "npcstudio_respawn");
    }

    /** Remembers a dead NPC; it returns to its home after the delay set in the editor. */
    public static void schedule(StudioNpcEntity npc, PackModel.Npc def) {
        MinecraftServer server = npc.getServer();
        long due = server.getOverworld().getTime() + (long) (Math.max(1, Math.min(3600, def.life.respawnDelay)) * 20);
        var home = npc.home();
        RespawnState state = get(server);
        state.entries.add(new Entry(def.id, npc.getWorld().getRegistryKey().getValue(), home.x, home.y, home.z,
                npc.getYaw(), due, npc.writeHome(new NbtCompound())));
        state.markDirty();
    }

    /** Called every second from the server tick. Waits until the home chunk is loaded. */
    public static void tick(MinecraftServer server) {
        RespawnState state = get(server);
        if (state.entries.isEmpty()) return;
        long now = server.getOverworld().getTime();
        for (Iterator<Entry> it = state.entries.iterator(); it.hasNext(); ) {
            Entry e = it.next();
            if (e.due() > now) continue;
            ServerWorld world = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, e.world()));
            PackModel.Npc def = PackRegistry.npc(e.npcId());
            if (world == null || def == null) {
                if (world == null || PackRegistry.generation() > 0) { // pack loaded and NPC is gone: forget it
                    NpcStudioMod.LOG.info("NPC {} не возрождён: нет мира или определения в пакетах", e.npcId());
                    it.remove();
                    state.markDirty();
                }
                continue;
            }
            if (!world.isChunkLoaded(ChunkSectionPos.getSectionCoord(e.x()), ChunkSectionPos.getSectionCoord(e.z()))) continue;
            StudioNpcEntity npc = NpcStudioMod.NPC.create(world);
            if (npc == null) continue;
            npc.refreshPositionAndAngles(e.x(), e.y(), e.z(), e.yaw(), 0);
            npc.readHome(e.home());
            npc.applyDefinition(def, true);
            world.spawnEntity(npc);
            it.remove();
            state.markDirty();
        }
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        NbtList list = new NbtList();
        for (Entry e : entries) {
            NbtCompound c = new NbtCompound();
            c.putString("Npc", e.npcId());
            c.putString("World", e.world().toString());
            c.putDouble("X", e.x());
            c.putDouble("Y", e.y());
            c.putDouble("Z", e.z());
            c.putFloat("Yaw", e.yaw());
            c.putLong("Due", e.due());
            c.put("Home", e.home());
            list.add(c);
        }
        nbt.put("Entries", list);
        return nbt;
    }

    public static RespawnState fromNbt(NbtCompound nbt) {
        RespawnState state = new RespawnState();
        NbtList list = nbt.getList("Entries", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound c = list.getCompound(i);
            Identifier world = Identifier.tryParse(c.getString("World"));
            if (world == null) continue;
            state.entries.add(new Entry(c.getString("Npc"), world, c.getDouble("X"), c.getDouble("Y"), c.getDouble("Z"),
                    c.getFloat("Yaw"), c.getLong("Due"), c.getCompound("Home")));
        }
        return state;
    }
}
