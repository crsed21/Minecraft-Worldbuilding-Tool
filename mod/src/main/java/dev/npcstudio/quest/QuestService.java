package dev.npcstudio.quest;

import dev.npcstudio.pack.PackModel;
import dev.npcstudio.pack.PackModel.Quest;
import net.minecraft.world.World;
import dev.npcstudio.pack.PackRegistry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Quest rules: starting, progress tracking, completion checks and rewards. Server thread only. */
public final class QuestService {
    private QuestService() {}

    private static QuestState state(ServerPlayerEntity p) { return QuestState.get(p.getServer()); }
    private static QuestState.PlayerQuests of(ServerPlayerEntity p) { return state(p).of(p.getUuid()); }

    public static boolean isActive(ServerPlayerEntity p, String questId) { return of(p).active.contains(questId); }
    public static boolean isFinished(ServerPlayerEntity p, String questId) { return of(p).finished.contains(questId); }

    public static boolean hasFlag(ServerPlayerEntity p, String flag) { return of(p).flags.contains(flag); }

    public static void setFlag(ServerPlayerEntity p, String flag, boolean on) {
        if (flag.isBlank() || flag.length() > 60) return;
        Set<String> flags = of(p).flags;
        if (on ? (flags.size() < 1000 && flags.add(flag)) : flags.remove(flag)) state(p).markDirty();
    }

    public static Set<String> flags(ServerPlayerEntity p) { return Set.copyOf(of(p).flags); }

    public static int getVar(ServerPlayerEntity p, String name) { return of(p).vars.getOrDefault(name, 0); }

    // ---------------------------------------------------------------- skills

    /** Gives the starting skill points once. */
    private static QuestState.PlayerQuests skillsOf(ServerPlayerEntity p) {
        QuestState.PlayerQuests data = of(p);
        if (!data.skillsStarted && !PackRegistry.skills().isEmpty()) {
            data.skillsStarted = true;
            data.skillPoints += PackRegistry.startPoints();
            state(p).markDirty();
        }
        return data;
    }

    public static int skillLevel(ServerPlayerEntity p, String id) {
        PackModel.Skill def = PackRegistry.skill(id);
        return skillsOf(p).skills.getOrDefault(id, def == null ? 0 : (int) def.start);
    }

    public static int skillPoints(ServerPlayerEntity p) { return skillsOf(p).skillPoints; }

    public static String skillName(String id) {
        PackModel.Skill def = PackRegistry.skill(id);
        return def == null ? id : def.name;
    }

    /** op: "add", "sub" or "set"; kept within 0..max. Tells the player about the change. */
    public static void changeSkill(ServerPlayerEntity p, String id, String op, int value) {
        PackModel.Skill def = PackRegistry.skill(id);
        if (def == null) return;
        int before = skillLevel(p, id);
        int after = switch (op) { case "set" -> value; case "sub" -> before - value; default -> before + value; };
        after = Math.max(0, Math.min((int) def.max, after));
        if (after == before) return;
        skillsOf(p).skills.put(id, after);
        state(p).markDirty();
        int diff = after - before;
        p.sendMessage(Text.literal(def.name + " " + (diff > 0 ? "+" : "") + diff + " → " + after).formatted(diff > 0 ? Formatting.GREEN : Formatting.RED), false);
    }

    public static void giveSkillPoints(ServerPlayerEntity p, int count) {
        if (count <= 0) return;
        skillsOf(p).skillPoints += Math.min(count, 1000);
        state(p).markDirty();
        p.sendMessage(Text.literal("Очки навыков: +" + count + " — распределите их в окне персонажа (клавиша K)").formatted(Formatting.GOLD), false);
    }

    /** Spends one free point on a skill (from the character window). Returns false when not possible. */
    public static boolean spendPoint(ServerPlayerEntity p, String id) {
        PackModel.Skill def = PackRegistry.skill(id);
        QuestState.PlayerQuests data = skillsOf(p);
        if (def == null || data.skillPoints <= 0 || skillLevel(p, id) >= def.max) return false;
        data.skillPoints--;
        data.skills.put(id, skillLevel(p, id) + 1);
        state(p).markDirty();
        return true;
    }

    public static void setSkillPoints(ServerPlayerEntity p, int points) {
        skillsOf(p).skillPoints = Math.max(0, points);
        state(p).markDirty();
    }

    /** op: "add", "sub" or "set". */
    public static void changeVar(ServerPlayerEntity p, String name, String op, int value) {
        if (name.isBlank() || name.length() > 40) return;
        Map<String, Integer> vars = of(p).vars;
        if (!vars.containsKey(name) && vars.size() >= 1000) return;
        int now = vars.getOrDefault(name, 0);
        vars.put(name, switch (op) { case "set" -> value; case "sub" -> now - value; default -> now + value; });
        state(p).markDirty();
    }

    public static Map<String, Integer> vars(ServerPlayerEntity p) { return Map.copyOf(of(p).vars); }

    public static boolean wasSeen(ServerPlayerEntity p, String nodeId) { return of(p).seen.contains(nodeId); }

    public static void markSeen(ServerPlayerEntity p, String nodeId) {
        Set<String> seen = of(p).seen;
        if (seen.size() < 50000 && seen.add(nodeId)) state(p).markDirty();
    }

    /** "graphOwner|lineId" where the conversation with this NPC stopped, or null. */
    public static String resumeAt(ServerPlayerEntity p, String npcId) { return of(p).resume.get(npcId); }

    public static void setResume(ServerPlayerEntity p, String npcId, String where) {
        Map<String, String> resume = of(p).resume;
        if (where == null ? resume.remove(npcId) != null : !where.equals(resume.put(npcId, where))) state(p).markDirty();
    }

    public static void start(ServerPlayerEntity p, String questId) {
        Quest q = PackRegistry.quest(questId);
        QuestState.PlayerQuests data = of(p);
        if (q == null || data.active.contains(questId) || data.finished.contains(questId) || data.failed.contains(questId)) return;
        data.active.add(questId);
        JournalService.started(p,q);
        data.progress.remove(questId);
        state(p).markDirty();
        p.sendMessage(Text.literal("Новое задание: ").formatted(Formatting.GOLD)
                .append(Text.literal(q.title).formatted(Formatting.YELLOW)), false);
        p.sendMessage(Text.literal(q.description + " — " + goal(p, q)).formatted(Formatting.GRAY), false);
    }

    /** True when the quest is active and its objective is met right now. */
    public static boolean isReady(ServerPlayerEntity p, String questId) {
        Quest q = PackRegistry.quest(questId);
        return q != null && isActive(p, questId) && current(p, q) >= required(q);
    }

    /** Completes an active quest whose objective is met: takes items, gives the reward, starts the next quest. */
    public static void finish(ServerPlayerEntity p, String questId) {
        Quest q = PackRegistry.quest(questId);
        if (q == null || !isActive(p, questId)) return;
        if (!isReady(p, questId)) {
            p.sendMessage(Text.literal("Задание «" + q.title + "» ещё не выполнено: " + goal(p, q)).formatted(Formatting.RED), false);
            return;
        }
        if ("collect".equals(q.objective.kind)) take(p, item(q.objective.target), required(q));
        QuestState.PlayerQuests data = of(p);
        data.active.remove(questId);
        data.progress.remove(questId);
        data.finished.add(questId);
        JournalService.ended(p,q,"finished");
        state(p).markDirty();
        p.sendMessage(Text.literal("Задание выполнено: ").formatted(Formatting.GREEN)
                .append(Text.literal(q.title).formatted(Formatting.YELLOW)), false);
        giveReward(p, q);
        if (q.nextQuestId != null) start(p, q.nextQuestId);
        // Defer until the current graph and conversation have finished updating.
        p.getServer().send(new net.minecraft.server.ServerTask(p.getServer().getTicks(), () -> {
            if (!p.isAlive() || p.isDisconnected()) return;
            java.util.List<dev.npcstudio.entity.StudioNpcEntity> targets = new java.util.ArrayList<>();
            for (var world : p.getServer().getWorlds())
                for (Entity entity : world.iterateEntities())
                    if (entity instanceof dev.npcstudio.entity.StudioNpcEntity npc) targets.add(npc);
            for (var npc : targets) {
                var def = npc.definition();
                if (npc.isAlive() && def != null)
                    dev.npcstudio.engine.GraphEngine.fire(def.behavior, "questFinished", npc.effects(p, false));
            }
        }));
    }

    public static void fail(ServerPlayerEntity p,String questId) {
        Quest q=PackRegistry.quest(questId);var d=of(p);if(q==null||!d.active.remove(questId))return;
        d.failed.add(questId);JournalService.ended(p,q,"failed");state(p).markDirty();
    }
    public static boolean isFailed(ServerPlayerEntity p,String id){return of(p).failed.contains(id);}
    public static void onKill(ServerPlayerEntity p, Entity killed) {
        String type = EntityType.getId(killed.getType()).toString();
        bump(p, "kill", type, 1);
    }

    /** Called when the player talks to NPC {@code npcId}: completes "talk to" objectives. */
    public static void onTalk(ServerPlayerEntity p, String npcId) {
        bump(p, "talk", npcId, 1);
    }

    private static void bump(ServerPlayerEntity p, String kind, String target, int by) {
        QuestState.PlayerQuests data = of(p);
        for (String id : data.active) {
            Quest q = PackRegistry.quest(id);
            if (q == null || !kind.equals(q.objective.kind) || !matches(kind, q.objective.target, target)) continue;
            int before = data.progress.getOrDefault(id, 0);
            if (before >= required(q)) continue;
            int now = Math.min(required(q), before + by);
            data.progress.put(id, now);
            state(p).markDirty();
            Formatting color = now >= required(q) ? Formatting.GREEN : Formatting.GRAY;
            String suffix = now >= required(q) ? " — цель выполнена, вернитесь к NPC" : "";
            p.sendMessage(Text.literal(q.title + ": " + now + "/" + required(q) + suffix).formatted(color), true);
        }
    }

    private static boolean matches(String kind, String wanted, String actual) {
        if ("talk".equals(kind)) return wanted.equals(actual);
        return normalize(wanted).equals(normalize(actual));
    }

    private static String normalize(String id) {
        String s = id.trim().toLowerCase();
        return s.contains(":") ? s : "minecraft:" + s;
    }

    /** "Talk" and "visit" are done once; the count only matters for collecting and killing. */
    public static int required(Quest q) {
        return "talk".equals(q.objective.kind) || "visit".equals(q.objective.kind) ? 1 : Math.max(1, (int) q.objective.count);
    }

    /** Called every second: completes "visit" objectives when the player is inside the area (overworld). */
    public static void checkVisits(ServerPlayerEntity p) {
        if (p.getWorld().getRegistryKey() != World.OVERWORLD || !p.isAlive()) return;
        QuestState.PlayerQuests data = of(p);
        for (String id : data.active) {
            Quest q = PackRegistry.quest(id);
            if (q == null || !"visit".equals(q.objective.kind) || data.progress.getOrDefault(id, 0) >= 1) continue;
            PackModel.Area a = q.objective.area;
            double r = Math.max(1, a.radius);
            if (p.squaredDistanceTo(a.x + 0.5, a.y, a.z + 0.5) > r * r) continue;
            data.progress.put(id, 1);
            state(p).markDirty();
            p.sendMessage(Text.literal(q.title + ": место найдено — вернитесь к NPC").formatted(Formatting.GREEN), true);
        }
    }

    public static int current(ServerPlayerEntity p, Quest q) {
        return switch (q.objective.kind) {
            case "collect" -> {
                Item item = item(q.objective.target);
                yield item == Items.AIR ? 0 : p.getInventory().count(item);
            }
            case "kill", "talk", "visit" -> of(p).progress.getOrDefault(q.id, 0);
            default -> 0;
        };
    }

    /** Human-readable objective with current progress. */
    public static String goal(ServerPlayerEntity p, Quest q) {
        int have = Math.min(current(p, q), required(q)), need = required(q);
        String target = q.objective.target;
        return switch (q.objective.kind) {
            case "collect" -> "собрать " + itemName(target) + " " + have + "/" + need;
            case "kill" -> "победить " + entityName(target) + " " + have + "/" + need;
            case "talk" -> {
                var npc = PackRegistry.npc(target);
                yield "поговорить с " + (npc == null ? target : npc.name) + (have >= need ? " ✔" : "");
            }
            default -> {
                PackModel.Area a = q.objective.area;
                yield "дойти до точки " + (int) a.x + " " + (int) a.y + " " + (int) a.z + (have >= need ? " ✔" : "");
            }
        };
    }

    public static List<Text> describe(ServerPlayerEntity p) {
        List<Text> lines = new ArrayList<>();
        QuestState.PlayerQuests data = of(p);
        for (String id : data.active) {
            Quest q = PackRegistry.quest(id);
            if (q == null) continue;
            lines.add(Text.literal("• " + q.title).formatted(Formatting.YELLOW)
                    .append(Text.literal(" — " + goal(p, q)).formatted(Formatting.GRAY)));
        }
        if (lines.isEmpty()) lines.add(Text.literal("Активных заданий нет.").formatted(Formatting.GRAY));
        lines.add(Text.literal("Выполнено заданий: " + data.finished.size()).formatted(Formatting.DARK_GRAY));
        return lines;
    }

    private static Item item(String id) {
        Identifier parsed = Identifier.tryParse(id.trim());
        return parsed == null ? Items.AIR : Registries.ITEM.get(parsed);
    }

    private static String itemName(String id) {
        Item item = item(id);
        return item == Items.AIR ? id : item.getName().getString();
    }

    private static String entityName(String id) {
        Identifier parsed = Identifier.tryParse(normalize(id));
        if (parsed == null || !Registries.ENTITY_TYPE.containsId(parsed)) return id;
        return Registries.ENTITY_TYPE.get(parsed).getName().getString();
    }

    private static void take(ServerPlayerEntity p, Item item, int amount) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.size() && amount > 0; i++) {
            ItemStack stack = inv.getStack(i);
            if (!stack.isOf(item)) continue;
            int used = Math.min(amount, stack.getCount());
            stack.decrement(used);
            amount -= used;
        }
        inv.markDirty();
    }

    private static void giveReward(ServerPlayerEntity p, Quest q) {
        Item item = item(q.reward.item);
        int count = (int) Math.max(0, Math.min(6400, q.reward.count));
        if (item != Items.AIR && count > 0) {
            while (count > 0) {
                int size = Math.min(count, item.getMaxCount());
                p.getInventory().offerOrDrop(new ItemStack(item, size));
                count -= size;
            }
            p.sendMessage(Text.literal("Награда: " + item.getName().getString() + " ×" + (int) q.reward.count).formatted(Formatting.AQUA), false);
        }
        giveSkillPoints(p, (int) Math.max(0, Math.min(100, q.reward.skillPoints)));
        int xp = (int) Math.max(0, Math.min(100000, q.reward.xp));
        if (xp > 0) {
            p.addExperience(xp);
            p.sendMessage(Text.literal("Опыт: +" + xp).formatted(Formatting.AQUA), false);
        }
    }
}
