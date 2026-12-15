package dev.npcstudio.pack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** Mirror of the NPC Studio project.json format (version 1). Field names must match the editor. */
public final class PackModel {
    private PackModel() {}

    public static final class Project {
        public String format;
        public int version;
        public String id;
        public String name;
        public List<Npc> npcs = new ArrayList<>();
        public List<Quest> quests = new ArrayList<>();
        public SkillSet skills = new SkillSet();
    }

    /** Character skills of the project (tab «Навыки» in Studio). */
    public static final class SkillSet {
        /** Free points every player starts with. */
        public double startPoints;
        public List<Skill> list = new ArrayList<>();
    }

    public static final class Skill {
        public String id, name = "", group = "", description = "";
        public double start = 1, max = 10;
    }

    public static final class Npc {
        public String id;
        public String name = "";
        public String role = "";
        public Appearance appearance = new Appearance();
        public Stats stats = new Stats();
        public Equipment equipment = new Equipment();
        public Life life = new Life();
        public Movement movement = new Movement();
        public Sounds sounds = new Sounds();
        public Trade trade = new Trade();
        public Graph dialogue = new Graph();
        public Graph behavior = new Graph();
    }

    public static final class Appearance {
        public String skin = "";
        public String accent = "#6e9fff";
        /** "player" or an entity id such as "minecraft:villager". */
        public String model = "player";
        public boolean slim;
        /** No body, gear or shadow; still clickable. */
        public boolean invisible;
        /** No name tag or bubbles (creative players still see the name). */
        public boolean hideName;
    }

    public static final class Equipment {
        public String mainHand = "", offHand = "", head = "", chest = "", legs = "", feet = "";
    }

    public static final class Life {
        public boolean invulnerable = true;
        public boolean respawn = true;
        public double respawnDelay = 30;
    }

    public static final class Movement {
        /** stand, wander or patrol. */
        public String mode = "stand";
        public double radius = 8;
        public boolean frozen;
        public String collision = "pushable";
    }

    public static final class Sounds {
        public String ambient = "", hurt = "", death = "", talk = "";
        /** Short sound played while a line is being typed in the dialogue window. */
        public String voice = "";
        public double interval = 20;
    }

    public static final class Trade {
        public double restockMinutes = 20;
        public List<Offer> offers = new ArrayList<>();
    }

    public static final class Offer {
        public String id;
        public Stack buy = new Stack(), buy2 = new Stack(), sell = new Stack();
        /** 0 = unlimited. */
        public double stock;
    }

    public static final class Stack {
        public String item = "";
        public double count = 1;
    }

    public static final class Stats {
        public double health = 20;
        public double speed = 0.25;
    }

    public static final class Graph {
        public String startNodeId;
        /** Continue an interrupted conversation from the line where it stopped. */
        public boolean resume;
        public List<Node> nodes = new ArrayList<>();
        public List<Edge> edges = new ArrayList<>();

        public Node node(String id) {
            if (id == null) return null;
            for (Node n : nodes) if (id.equals(n.id)) return n;
            return null;
        }

        public List<Edge> out(String source) {
            List<Edge> result = new ArrayList<>();
            for (Edge e : edges) if (e.source != null && e.source.equals(source)) result.add(e);
            return result;
        }

        /** Target of the first edge leaving {@code source} through {@code port}, or null. */
        public String next(String source, String port) {
            for (Edge e : edges) if (source.equals(e.source) && port.equals(e.port)) return e.target;
            return null;
        }
    }

    public static final class Node {
        public String id;
        public String kind;
        public NodeData data = new NodeData();

        public String text() { return data.text == null ? "" : data.text; }
        public String title() { return data.title == null ? "" : data.title; }

        public String param(String key) {
            JsonElement v = data.params == null ? null : data.params.get(key);
            return v == null || v.isJsonNull() ? "" : v.getAsString();
        }

        public boolean flag(String key) { return "true".equals(param(key)); }

        public double number(String key, double fallback) {
            JsonElement v = data.params == null ? null : data.params.get(key);
            if (v == null || !v.isJsonPrimitive() || !v.getAsJsonPrimitive().isNumber()) return fallback;
            return v.getAsDouble();
        }
    }

    public static final class NodeData {
        public String title = "";
        public String text = "";
        public JsonObject params = new JsonObject();
        /** Other texts of an NPC line; one is picked at random. */
        public List<String> variants = new ArrayList<>();
        /** More conditions, joined with params.join ("and" / "or"). */
        public List<JsonObject> extra = new ArrayList<>();
    }

    public static final class Edge {
        public String id;
        public String source;
        public String target;
        public String port = "next";
    }

    public static final class Quest {
        public String id;
        public String title = "";
        public String type = "side";
        public String description = "";
        public String npcId;
        public Objective objective = new Objective();
        public Reward reward = new Reward();
        public String nextQuestId;
    }

    public static final class Objective {
        public String kind = "collect";
        public String target = "";
        public double count = 1;
        /** "visit": a point in the overworld and a radius in blocks. */
        public Area area = new Area();
    }

    public static final class Area {
        public double x, y = 64, z, radius = 5;
    }

    public static final class Reward {
        public String item = "";
        public double count;
        public double xp;
        /** Skill points given with the reward. */
        public double skillPoints;
    }
}
