package dev.npcstudio.pack;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads .npcpack archives and .npcproj files produced by NPC Studio. Same limits as the editor. */
public final class PackLoader {
    public static final long MAX_BYTES = 8L * 1024 * 1024;
    private static final Gson GSON = new Gson();

    private PackLoader() {}

    public static PackModel.Project load(Path file) throws IOException {
        if (Files.size(file) > MAX_BYTES) throw new IOException("файл больше 8 МБ");
        String name = file.getFileName().toString().toLowerCase();
        String json = name.endsWith(".npcpack") ? readPack(file) : Files.readString(file, StandardCharsets.UTF_8);
        return parseProject(json);
    }

    public static PackModel.Project parseProject(String json) throws IOException {
        PackModel.Project p;
        try {
            p = GSON.fromJson(json, PackModel.Project.class);
        } catch (JsonParseException e) {
            throw new IOException("повреждённый project.json: " + e.getMessage());
        }
        if (p == null || !"npc-studio".equals(p.format) || p.version != 1)
            throw new IOException("это не проект NPC Studio версии 1");
        if (p.npcs == null) p.npcs = new ArrayList<>();
        if (p.quests == null) p.quests = new ArrayList<>();
        p.npcs.removeIf(n -> n == null || n.id == null);
        if (p.skills == null) p.skills = new PackModel.SkillSet(); // packs made before skills existed
        if (p.skills.list == null) p.skills.list = new ArrayList<>();
        p.skills.list.removeIf(s -> s == null || s.id == null || s.id.isBlank());
        for (PackModel.Skill s : p.skills.list) {
            if (s.name == null || s.name.isBlank()) s.name = s.id;
            if (s.group == null) s.group = "";
            if (s.description == null) s.description = "";
        }
        p.quests.removeIf(q -> q == null || q.id == null);
        for (PackModel.Npc n : p.npcs) {
            if (n.name == null) n.name = "";
            if (n.appearance == null) n.appearance = new PackModel.Appearance();
            if (n.stats == null) n.stats = new PackModel.Stats();
            if (n.appearance.model == null || n.appearance.model.isBlank()) n.appearance.model = "player";
            if (n.equipment == null) n.equipment = new PackModel.Equipment();
            if (n.life == null) n.life = new PackModel.Life();
            if (n.movement == null) n.movement = new PackModel.Movement();
            if (n.sounds == null) n.sounds = new PackModel.Sounds();
            if (n.sounds.voice == null) n.sounds.voice = "";
            if (n.trade == null) n.trade = new PackModel.Trade();
            if (n.trade.offers == null) n.trade.offers = new ArrayList<>();
            n.trade.offers.removeIf(o -> o == null || o.id == null || o.buy == null || o.sell == null);
            for (PackModel.Offer o : n.trade.offers) if (o.buy2 == null) o.buy2 = new PackModel.Stack();
            n.dialogue = clean(n.dialogue);
            n.behavior = clean(n.behavior);
        }
        for (PackModel.Quest q : p.quests) {
            if (q.objective == null) q.objective = new PackModel.Objective();
            if (q.objective.area == null) q.objective.area = new PackModel.Area();
            if (q.reward == null) q.reward = new PackModel.Reward();
            if (q.title == null) q.title = "";
        }
        return p;
    }

    private static PackModel.Graph clean(PackModel.Graph g) {
        if (g == null) g = new PackModel.Graph();
        if (g.nodes == null) g.nodes = new ArrayList<>();
        if (g.edges == null) g.edges = new ArrayList<>();
        g.nodes.removeIf(n -> n == null || n.id == null || n.kind == null);
        g.edges.removeIf(e -> e == null || e.source == null || e.target == null);
        for (PackModel.Node n : g.nodes) {
            if (n.data == null) n.data = new PackModel.NodeData();
            if (n.data.params == null) n.data.params = new JsonObject();
            if (n.data.variants == null) n.data.variants = new ArrayList<>();
            n.data.variants.removeIf(v -> v == null || v.isBlank());
            if (n.data.extra == null) n.data.extra = new ArrayList<>();
            n.data.extra.removeIf(e -> e == null);
        }
        for (PackModel.Edge e : g.edges) if (e.port == null) e.port = "next";
        return g;
    }

    private static String readPack(Path file) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile(), StandardCharsets.UTF_8)) {
            List<String> names = new ArrayList<>();
            for (Enumeration<? extends ZipEntry> en = zip.entries(); en.hasMoreElements(); ) names.add(en.nextElement().getName());
            if (names.size() != 2 || !names.contains("manifest.json") || !names.contains("project.json"))
                throw new IOException("в пакете должны быть только manifest.json и project.json");
            JsonObject manifest;
            try {
                manifest = GSON.fromJson(readBounded(zip, "manifest.json"), JsonObject.class);
            } catch (JsonParseException e) {
                throw new IOException("повреждённый manifest.json");
            }
            if (manifest == null || !"npcpack".equals(str(manifest, "format")) || !manifest.has("version")
                    || manifest.get("version").getAsInt() != 1 || !"project.json".equals(str(manifest, "project")))
                throw new IOException("версия пакета не поддерживается");
            return readBounded(zip, "project.json");
        }
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : null;
    }

    /** Reads an entry without trusting its declared size (protects against zip bombs). */
    private static String readBounded(ZipFile zip, String name) throws IOException {
        try (InputStream in = zip.getInputStream(zip.getEntry(name))) {
            byte[] data = in.readNBytes((int) MAX_BYTES + 1);
            if (data.length > MAX_BYTES) throw new IOException("распакованные данные слишком велики");
            return new String(data, StandardCharsets.UTF_8);
        }
    }
}
