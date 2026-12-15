package dev.npcstudio.entity;

import dev.npcstudio.NpcStudioMod;
import dev.npcstudio.dialogue.DialogueService;
import dev.npcstudio.engine.GraphEngine;
import dev.npcstudio.pack.PackModel.Node;
import dev.npcstudio.quest.QuestService;
import dev.npcstudio.util.Ids;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.DefaultParticleType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Game-side meaning of every condition and action from the editor catalog
 * (editor/shared/catalog.mjs). {@code player} may be null for events without a player.
 */
public final class NpcEffects implements GraphEngine.Effects {
    private final StudioNpcEntity npc;
    private final ServerPlayerEntity player;
    private final boolean inDialogue;
    /** Outcome of the last skill check in this step, shown in the dialogue window: "Убеждение 45%" and success. */
    private String checkLabel;
    private boolean checkSuccess;

    public String checkLabel() { return checkLabel; }
    public boolean checkSuccess() { return checkSuccess; }

    /** Set by "openTrade" inside a dialogue: the conversation ends and the trade window opens. */
    private boolean tradeRequested;

    public NpcEffects(StudioNpcEntity npc, ServerPlayerEntity player, boolean inDialogue) {
        this.npc = npc;
        this.player = player;
        this.inDialogue = inDialogue;
    }

    public boolean tradeRequested() { return tradeRequested; }

    private static final java.util.regex.Pattern VAR = java.util.regex.Pattern.compile("\\{var:([^}]+)\\}");

    /** Replaces {player}, {npc} and {var:name} in texts and commands. */
    public static String fill(String text, StudioNpcEntity npc, ServerPlayerEntity player) {
        String s = text.replace("{npc}", npc.getName().getString())
                .replace("{player}", player == null ? "путник" : player.getName().getString());
        if (!s.contains("{var:")) return s;
        return VAR.matcher(s).replaceAll(m -> String.valueOf(player == null ? 0 : QuestService.getVar(player, m.group(1).trim())));
    }

    private static boolean compare(int a, String cmp, double b) {
        return switch (cmp) {
            case ">" -> a > b;
            case "==" -> a == b;
            case "<=" -> a <= b;
            case "<" -> a < b;
            case "!=" -> a != b;
            default -> a >= b;
        };
    }

    @Override
    public void seen(Node node) { if (player != null) QuestService.markSeen(player, node.id); }

    @Override
    public boolean wasSeen(String nodeId) { return player != null && QuestService.wasSeen(player, nodeId); }

    @Override
    public int variable(String name) { return player == null ? 0 : QuestService.getVar(player, name); }

    @Override
    public int skill(String id) { return player == null ? 0 : QuestService.skillLevel(player, id); }

    @Override
    public String skillName(String id) { return QuestService.skillName(id); }

    @Override
    public void checked(Node answer, String name, int chance, boolean success) {
        checkLabel = name + " " + chance + "%";
        checkSuccess = success;
        if (player == null) return;
        player.sendMessage(Text.literal("[" + name + " " + chance + "%] ").formatted(Formatting.GRAY)
                .append(Text.literal(success ? "Успех" : "Провал").formatted(success ? Formatting.GREEN : Formatting.RED)), true);
    }

    @Override
    public dev.npcstudio.pack.PackModel.Graph graph(String npcId) {
        var def = dev.npcstudio.pack.PackRegistry.npc(npcId);
        return def == null ? null : def.dialogue;
    }

    @Override
    public boolean test(Node n) {
        String quest = n.param("questId");
        ServerWorld world = (ServerWorld) npc.getWorld();
        return switch (n.param("test")) {
            case "healthBelow" -> npc.getHealth() < n.number("value", 0);
            case "timeIs" -> world.isDay() == "day".equals(n.param("value"));
            case "raining" -> world.isRaining();
            case "chance" -> npc.getRandom().nextDouble() * 100 < n.number("value", 50);
            case "questActive" -> player != null && QuestService.isActive(player, quest);
            case "questFailed" -> player != null && QuestService.isFailed(player, n.param("questId"));
            case "questFinished" -> player != null && QuestService.isFinished(player, quest);
            case "questReady" -> player != null && QuestService.isReady(player, quest);
            case "flagSet" -> player != null && QuestService.hasFlag(player, n.param("flag"));
            case "hasItem" -> player != null && count(Ids.item(n.param("item"))) >= n.number("count", 1);
            case "levelAtLeast" -> player != null && player.experienceLevel >= n.number("value", 0);
            case "varCompare" -> compare(player == null ? 0 : QuestService.getVar(player, n.param("var")), n.param("cmp"), n.number("value", 0));
            case "seenNode" -> player != null && QuestService.wasSeen(player, n.param("node"));
            case "skillAtLeast" -> player != null && QuestService.skillLevel(player, n.param("skill")) >= n.number("value", 0);
            default -> false;
        };
    }

    @Override
    public void act(Node n) {
        String quest = n.param("questId");
        ServerWorld world = (ServerWorld) npc.getWorld();
        switch (n.param("action")) {
            case "say" -> npc.say(fill(n.text(), npc, player));
            case "setHealth" -> npc.setHealth((float) Math.max(1, Math.min(npc.getMaxHealth(), n.number("value", 20))));
            case "playSound" -> {
                SoundEvent sound = Ids.sound(n.param("sound"));
                if (sound != null) world.playSound(null, npc.getX(), npc.getY(), npc.getZ(), sound, SoundCategory.NEUTRAL, 1f, 1f);
            }
            case "particles" -> {
                DefaultParticleType particle = Ids.particle(n.param("particle"));
                int count = (int) Math.max(1, Math.min(200, n.number("count", 12)));
                if (particle != null) world.spawnParticles(particle, npc.getX(), npc.getY() + 1.2, npc.getZ(), count, 0.4, 0.5, 0.4, 0.02);
            }
            case "runCommand" -> runCommand(fill(n.param("command"), npc, player));
            case "goHome" -> npc.goHome();
            case "disappearNpc" -> npc.disappear();
            case "moveNpc" -> npc.relocate(n.number("x", 0), n.number("y", 64), n.number("z", 0));
            case "openTrade" -> {
                if (inDialogue) tradeRequested = true;
                else if (player != null) npc.openTrade(player);
            }
            default -> { if (player != null) actWithPlayer(n, quest); }
        }
    }

    private void actWithPlayer(Node n, String quest) {
        switch (n.param("action")) {
            case "openDialogue" -> { if (!inDialogue) DialogueService.open(player, npc); }
            case "startQuest" -> QuestService.start(player, quest);
            case "finishQuest" -> QuestService.finish(player, quest);
            case "failQuest" -> QuestService.fail(player, quest);
            case "setFlag" -> QuestService.setFlag(player, n.param("flag"), true);
            case "clearFlag" -> QuestService.setFlag(player, n.param("flag"), false);
            case "setVar" -> QuestService.changeVar(player, n.param("var"), n.param("op"), (int) n.number("value", 0));
            case "giveSkillPoints" -> QuestService.giveSkillPoints(player, (int) n.number("count", 1));
            case "changeSkill" -> QuestService.changeSkill(player, n.param("skill"), n.param("op"), (int) n.number("value", 1));
            case "giveItem" -> give(Ids.item(n.param("item")), (int) n.number("count", 1));
            case "takeItem" -> take(Ids.item(n.param("item")), (int) n.number("count", 1));
            case "teleport" -> player.teleport(player.getServerWorld(), n.number("x", 0), n.number("y", 64), n.number("z", 0),
                    player.getYaw(), player.getPitch());
            case "followPlayer" -> npc.follow(player);
            default -> {}
        }
    }

    @Override
    public void schedule(int ticks, String nextNodeId) { npc.schedule(ticks, nextNodeId, player); }

    private int count(Item item) { return item == Items.AIR ? 0 : player.getInventory().count(item); }

    private void give(Item item, int amount) {
        amount = Math.max(0, Math.min(6400, amount));
        if (item == Items.AIR || amount == 0) return;
        int given = amount;
        while (amount > 0) {
            int size = Math.min(amount, item.getMaxCount());
            player.getInventory().offerOrDrop(new ItemStack(item, size));
            amount -= size;
        }
        player.sendMessage(Text.literal("Получено: " + item.getName().getString() + " ×" + given).formatted(Formatting.AQUA), true);
    }

    private void take(Item item, int amount) {
        if (item == Items.AIR) return;
        var inv = player.getInventory();
        for (int i = 0; i < inv.size() && amount > 0; i++) {
            ItemStack stack = inv.getStack(i);
            if (!stack.isOf(item)) continue;
            int used = Math.min(amount, stack.getCount());
            stack.decrement(used);
            amount -= used;
        }
        inv.markDirty();
    }

    /** Pack authors are server operators, so commands run with operator rights at the NPC's position. */
    private void runCommand(String command) {
        String cmd = command.strip();
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        if (cmd.isEmpty()) return;
        MinecraftServer server = npc.getServer();
        ServerCommandSource source = server.getCommandSource().withWorld((ServerWorld) npc.getWorld())
                .withPosition(npc.getPos()).withEntity(npc).withLevel(2).withSilent();
        try {
            server.getCommandManager().executeWithPrefix(source, cmd);
        } catch (RuntimeException e) {
            NpcStudioMod.LOG.warn("Команда NPC {} не выполнена: {}", npc.getNpcId(), e.getMessage());
        }
    }
}
