package dev.npcstudio.quest;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Per-player quest progress, stored in the world save (data/npcstudio_quests.dat). */
public final class QuestState extends PersistentState {
    public static final class PlayerQuests {
        public final Set<String> active = new LinkedHashSet<>();
        public final Set<String> finished = new LinkedHashSet<>();
        public final Set<String> failed = new LinkedHashSet<>();
        public final Map<String,JournalData.Entry> journal = new LinkedHashMap<>();
        public String trackedQuest = "";
        public JournalData.View journalView = new JournalData.View();
        /** Kill counters and "talked to" flags, keyed by quest id. */
        public final Map<String, Integer> progress = new LinkedHashMap<>();
        /** Player flags set by dialogue/behavior actions; shared by all NPCs. */
        public final Set<String> flags = new LinkedHashSet<>();
        /** Number variables set by «Изменить переменную». */
        public final Map<String, Integer> vars = new LinkedHashMap<>();
        /** Ids of NPC lines the player has seen and answers the player has chosen. */
        public final Set<String> seen = new LinkedHashSet<>();
        /** Where an interrupted conversation stopped: NPC id → "graphOwner|lineId". */
        public final Map<String, String> resume = new LinkedHashMap<>();
        /** Skill levels the player has (missing = the skill's starting value) and unspent points. */
        public final Map<String, Integer> skills = new LinkedHashMap<>();
        public int skillPoints;
        /** Starting points are given once, the first time skills are used. */
        public boolean skillsStarted;
    }

    private final Map<UUID, PlayerQuests> players = new HashMap<>();

    public static QuestState get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager()
                .getOrCreate(QuestState::fromNbt, QuestState::new, "npcstudio_quests");
    }

    public PlayerQuests of(UUID player) {
        return players.computeIfAbsent(player, id -> new PlayerQuests());
    }

    public void reset(UUID player) {
        players.remove(player);
        markDirty();
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        NbtList list = new NbtList();
        players.forEach((uuid, q) -> {
            NbtCompound entry = new NbtCompound();
            entry.putUuid("Player", uuid);
            entry.put("Active", strings(q.active));
            entry.put("Finished", strings(q.finished));
            entry.put("Failed", strings(q.failed));
            entry.putString("TrackedQuest", q.trackedQuest);
            entry.putByteArray("JournalView", JournalService.JSON.toJson(q.journalView).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            NbtList journal = new NbtList();
            q.journal.values().forEach(e -> {var saved=new NbtCompound();saved.putByteArray("Data",JournalService.JSON.toJson(e).getBytes(java.nio.charset.StandardCharsets.UTF_8));journal.add(saved);});
            entry.put("Journal",journal);
            entry.put("Flags", strings(q.flags));
            entry.put("Seen", strings(q.seen));
            NbtCompound vars = new NbtCompound();
            q.vars.forEach(vars::putInt);
            entry.put("Vars", vars);
            NbtCompound resume = new NbtCompound();
            q.resume.forEach(resume::putString);
            entry.put("Resume", resume);
            NbtCompound skills = new NbtCompound();
            q.skills.forEach(skills::putInt);
            entry.put("Skills", skills);
            entry.putInt("SkillPoints", q.skillPoints);
            entry.putBoolean("SkillsStarted", q.skillsStarted);
            NbtCompound progress = new NbtCompound();
            q.progress.forEach(progress::putInt);
            entry.put("Progress", progress);
            list.add(entry);
        });
        nbt.put("Players", list);
        return nbt;
    }

    public static QuestState fromNbt(NbtCompound nbt) {
        QuestState state = new QuestState();
        NbtList list = nbt.getList("Players", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            if (!entry.containsUuid("Player")) continue;
            PlayerQuests q = state.of(entry.getUuid("Player"));
            read(entry.getList("Active", NbtElement.STRING_TYPE), q.active);
            read(entry.getList("Finished", NbtElement.STRING_TYPE), q.finished);
            read(entry.getList("Failed", NbtElement.STRING_TYPE), q.failed);
            q.trackedQuest=entry.getString("TrackedQuest");
            try { var v=JournalService.JSON.fromJson(new String(entry.getByteArray("JournalView"),java.nio.charset.StandardCharsets.UTF_8),JournalData.View.class);if(v!=null)q.journalView=v; } catch(RuntimeException ignored) {}
            NbtList journal=entry.getList("Journal",NbtElement.COMPOUND_TYPE);
            for(int j=0;j<journal.size();j++)try { var e=JournalService.JSON.fromJson(new String(journal.getCompound(j).getByteArray("Data"),java.nio.charset.StandardCharsets.UTF_8),JournalData.Entry.class);if(e!=null&&!e.id.isBlank())q.journal.put(e.id,e); }catch(RuntimeException ignored) {}
            read(entry.getList("Flags", NbtElement.STRING_TYPE), q.flags);
            read(entry.getList("Seen", NbtElement.STRING_TYPE), q.seen);
            NbtCompound vars = entry.getCompound("Vars");
            for (String key : vars.getKeys()) q.vars.put(key, vars.getInt(key));
            NbtCompound resume = entry.getCompound("Resume");
            for (String key : resume.getKeys()) q.resume.put(key, resume.getString(key));
            NbtCompound skills = entry.getCompound("Skills");
            for (String key : skills.getKeys()) q.skills.put(key, skills.getInt(key));
            q.skillPoints = entry.getInt("SkillPoints");
            q.skillsStarted = entry.getBoolean("SkillsStarted");
            NbtCompound progress = entry.getCompound("Progress");
            for (String key : progress.getKeys()) q.progress.put(key, progress.getInt(key));
        }
        return state;
    }

    private static NbtList strings(Set<String> values) {
        NbtList list = new NbtList();
        values.forEach(v -> list.add(NbtString.of(v)));
        return list;
    }

    private static void read(NbtList list, Set<String> into) {
        for (int i = 0; i < list.size(); i++) into.add(list.getString(i));
    }
}
