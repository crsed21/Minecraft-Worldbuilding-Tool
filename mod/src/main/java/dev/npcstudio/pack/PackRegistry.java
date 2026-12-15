package dev.npcstudio.pack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** All NPC and quest definitions currently loaded on the server. Replaced atomically on reload. */
public final class PackRegistry {
    private record Snapshot(Map<String, PackModel.Npc> npcs, Map<String, PackModel.Quest> quests, Map<String, PackModel.Skill> skills, int startPoints) {}

    private static volatile Snapshot current = new Snapshot(Map.of(), Map.of(), Map.of(), 0);
    private static volatile int generation;
    /** Names, sizes and modification times of the pack files at the last reload. */
    private static volatile String loadedFingerprint = "";

    private PackRegistry() {}

    public static PackModel.Npc npc(String id) { return id == null ? null : current.npcs.get(id); }
    public static PackModel.Quest quest(String id) { return id == null ? null : current.quests.get(id); }
    public static Collection<PackModel.Npc> npcs() { return current.npcs.values(); }
    public static Collection<PackModel.Quest> quests() { return current.quests.values(); }
    /** Skills of all loaded packs (a skill with the same id in a later pack replaces the earlier one). */
    public static Collection<PackModel.Skill> skills() { return current.skills.values(); }
    public static PackModel.Skill skill(String id) { return id == null ? null : current.skills.get(id); }
    public static int startPoints() { return current.startPoints; }
    /** Increases on every reload so spawned NPCs can refresh their name, skin and stats. */
    public static int generation() { return generation; }

    /** Finds an NPC by exact ID or by name (case-insensitive). */
    public static PackModel.Npc find(String idOrName) {
        PackModel.Npc byId = npc(idOrName);
        if (byId != null) return byId;
        String wanted = idOrName.trim().toLowerCase(Locale.ROOT);
        for (PackModel.Npc n : npcs()) if (n.name.trim().toLowerCase(Locale.ROOT).equals(wanted)) return n;
        return null;
    }

    /** Loads every .npcpack / .npcproj in {@code dir}. Returns human-readable report lines. */
    public static List<String> reload(Path dir) {
        List<String> report = new ArrayList<>();
        Map<String, PackModel.Npc> npcs = new LinkedHashMap<>();
        Map<String, PackModel.Quest> quests = new LinkedHashMap<>();
        Map<String, PackModel.Skill> skills = new LinkedHashMap<>();
        int startPoints = 0;
        try {
            Files.createDirectories(dir);
            Path readme = dir.resolve("README.txt");
            if (!Files.exists(readme)) Files.writeString(readme,
                    "Положите сюда файлы .npcpack (экспорт NPC Studio) или .npcproj.\n" +
                    "Затем выполните в игре /npcstudio reload и /npcstudio spawn <имя NPC>.\n", StandardCharsets.UTF_8);
            List<Path> files = new ArrayList<>();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.{npcpack,npcproj}")) {
                stream.forEach(files::add);
            }
            files.sort(null);
            loadedFingerprint = fingerprint(files);
            for (Path file : files) {
                try {
                    PackModel.Project p = PackLoader.load(file);
                    for (PackModel.Npc n : p.npcs) if (npcs.put(n.id, n) != null) report.add("Повтор NPC " + n.name + " (" + n.id + ") в " + file.getFileName() + ": используется последний");
                    for (PackModel.Skill s : p.skills.list) skills.put(s.id, s);
                    startPoints = Math.max(startPoints, (int) p.skills.startPoints);
                    for (PackModel.Quest q : p.quests) if (quests.put(q.id, q) != null) report.add("Повтор задания " + q.title + " в " + file.getFileName() + ": используется последнее");
                    report.add(0, "Загружен " + file.getFileName() + ": «" + p.name + "», NPC: " + p.npcs.size() + ", заданий: " + p.quests.size());
                } catch (IOException | RuntimeException e) {
                    report.add("Ошибка в " + file.getFileName() + ": " + e.getMessage());
                }
            }
            if (files.isEmpty()) report.add("Пакетов нет. Папка: " + dir.toAbsolutePath());
        } catch (IOException e) {
            report.add("Не удалось прочитать папку пакетов: " + e.getMessage());
        }
        current = new Snapshot(Collections.unmodifiableMap(npcs), Collections.unmodifiableMap(quests), Collections.unmodifiableMap(skills), startPoints);
        generation++;
        return report;
    }

    /** True when pack files were added, removed or changed since the last reload (e.g. sent from NPC Studio). */
    public static boolean changedOnDisk(Path dir) {
        if (!Files.isDirectory(dir)) return false;
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.{npcpack,npcproj}")) {
            stream.forEach(files::add);
        } catch (IOException e) {
            return false;
        }
        files.sort(null);
        return !fingerprint(files).equals(loadedFingerprint);
    }

    private static String fingerprint(List<Path> files) {
        StringBuilder sb = new StringBuilder();
        for (Path f : files) {
            try {
                sb.append(f.getFileName()).append(':').append(Files.size(f)).append(':').append(Files.getLastModifiedTime(f).toMillis()).append('|');
            } catch (IOException e) {
                sb.append(f.getFileName()).append(":?|");
            }
        }
        return sb.toString();
    }

    /** Test hook: installs definitions directly. */
    public static void install(PackModel.Project p) {
        Map<String, PackModel.Npc> npcs = new LinkedHashMap<>();
        Map<String, PackModel.Quest> quests = new LinkedHashMap<>();
        p.npcs.forEach(n -> npcs.put(n.id, n));
        p.quests.forEach(q -> quests.put(q.id, q));
        Map<String, PackModel.Skill> skills = new LinkedHashMap<>();
        p.skills.list.forEach(s -> skills.put(s.id, s));
        current = new Snapshot(npcs, quests, skills, (int) p.skills.startPoints);
        generation++;
    }
}
