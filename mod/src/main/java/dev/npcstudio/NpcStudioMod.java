package dev.npcstudio;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.npcstudio.dialogue.DialogueService;
import dev.npcstudio.entity.StudioNpcEntity;
import dev.npcstudio.pack.PackModel;
import dev.npcstudio.pack.PackRegistry;
import dev.npcstudio.quest.QuestService;
import dev.npcstudio.quest.QuestState;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import dev.npcstudio.entity.RespawnState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;

public final class NpcStudioMod implements ModInitializer {
    public static final String ID = "npcstudio";
    public static final Logger LOG = LoggerFactory.getLogger(ID);
    public static final Identifier OPEN_DIALOGUE = new Identifier(ID, "open_dialogue");
    public static final Identifier CLOSE_DIALOGUE = new Identifier(ID, "close_dialogue");
    public static final Identifier CHOOSE = new Identifier(ID, "choose");
    public static final Identifier MARKERS = new Identifier(ID, "markers");
    /** Character window: client asks (OPEN_SKILLS), server answers (SKILLS); SPEND_SKILL spends one point. */
    public static final Identifier OPEN_SKILLS = new Identifier(ID, "open_skills");
    public static final Identifier SPEND_SKILL = new Identifier(ID, "spend_skill");
    public static final Identifier SKILLS = new Identifier(ID, "skills");

    public static final EntityType<StudioNpcEntity> NPC = Registry.register(Registries.ENTITY_TYPE, new Identifier(ID, "npc"),
            FabricEntityTypeBuilder.<StudioNpcEntity>create(SpawnGroup.MISC, StudioNpcEntity::new)
                    .dimensions(EntityDimensions.fixed(0.6f, 1.8f)).trackRangeBlocks(64).build());

    public static Path packDir() { return FabricLoader.getInstance().getConfigDir().resolve(ID); }

    @Override
    public void onInitialize() {
        dev.npcstudio.quest.JournalService.init();
        FabricDefaultAttributeRegistry.register(NPC, StudioNpcEntity.createAttributes());
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> commands(dispatcher));

        ServerLifecycleEvents.SERVER_STARTING.register(server -> reload().forEach(LOG::info));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> DialogueService.clear());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 20 != 0) return;
            RespawnState.tick(server);
            dev.npcstudio.dialogue.NpcMarkers.sync(server);
            // Packs sent from NPC Studio are picked up automatically, no /npcstudio reload needed.
            if (server.getTicks() % 40 == 0 && PackRegistry.changedOnDisk(packDir())) {
                List<String> report = reload();
                report.forEach(LOG::info);
                Text head = Text.literal("[NPC Studio] Пакеты обновлены").formatted(Formatting.GOLD);
                for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                    if (!p.hasPermissionLevel(2)) continue;
                    p.sendMessage(head, false);
                    report.stream().limit(4).forEach(line -> p.sendMessage(Text.literal(line).formatted(Formatting.GRAY), false));
                }
            }
            server.getPlayerManager().getPlayerList().forEach(QuestService::checkVisits);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> DialogueService.forget(handler.player.getUuid()));
        ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((world, killer, killed) -> {
            if (killer instanceof ServerPlayerEntity p) QuestService.onKill(p, killed);
        });

        ServerPlayNetworking.registerGlobalReceiver(CHOOSE, (server, player, handler, buf, sender) -> {
            int entityId = buf.readVarInt();
            String lineId = buf.readString(200), optionId = buf.readString(200);
            server.execute(() -> DialogueService.choose(player, entityId, lineId, optionId));
        });
        ServerPlayNetworking.registerGlobalReceiver(OPEN_SKILLS, (server, player, handler, buf, sender) ->
                server.execute(() -> dev.npcstudio.quest.SkillSync.send(player)));
        ServerPlayNetworking.registerGlobalReceiver(SPEND_SKILL, (server, player, handler, buf, sender) -> {
            String skill = buf.readString(200);
            server.execute(() -> {
                if (QuestService.spendPoint(player, skill)) player.playSound(net.minecraft.sound.SoundEvents.ENTITY_PLAYER_LEVELUP, net.minecraft.sound.SoundCategory.PLAYERS, 0.4f, 1.4f);
                dev.npcstudio.quest.SkillSync.send(player);
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(CLOSE_DIALOGUE, (server, player, handler, buf, sender) ->
                server.execute(() -> DialogueService.close(player, false)));
    }

    private static List<String> reload() {
        DialogueService.clear();
        return PackRegistry.reload(packDir());
    }

    // ------------------------------------------------------------------ commands

    private static void commands(CommandDispatcher<ServerCommandSource> d) {
        d.register(CommandManager.literal(ID)
                .then(CommandManager.literal("reload").requires(s -> s.hasPermissionLevel(2)).executes(ctx -> {
                    List<String> report = reload();
                    report.forEach(line -> ctx.getSource().sendFeedback(() -> Text.literal(line), true));
                    return PackRegistry.npcs().size();
                }))
                .then(CommandManager.literal("list").requires(s -> s.hasPermissionLevel(2)).executes(NpcStudioMod::list))
                .then(CommandManager.literal("spawn").requires(s -> s.hasPermissionLevel(2))
                        .then(CommandManager.argument("npc", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> CommandSource.suggestMatching(PackRegistry.npcs().stream().map(n -> n.name), b))
                                .executes(NpcStudioMod::spawn)))
                .then(CommandManager.literal("remove").requires(s -> s.hasPermissionLevel(2)).executes(ctx -> {
                    StudioNpcEntity npc = nearest(ctx.getSource(), 6);
                    if (npc == null) return 0;
                    String name = npc.getName().getString();
                    npc.discard(); // removed without dying, so it does not respawn
                    ctx.getSource().sendFeedback(() -> Text.literal("NPC " + name + " убран"), true);
                    return 1;
                }))
                .then(CommandManager.literal("route").requires(s -> s.hasPermissionLevel(2))
                        .then(npcCommand("add", NpcStudioMod::routeAdd))
                        .then(npcCommand("clear", NpcStudioMod::routeClear))
                        .then(npcCommand("show", NpcStudioMod::routeShow)))
                .then(npcCommand("home", NpcStudioMod::moveHome).requires(s -> s.hasPermissionLevel(2)))
                .then(npcCommand("info", NpcStudioMod::info).requires(s -> s.hasPermissionLevel(2)))
                .then(CommandManager.literal("pos").executes(ctx -> {
                    Vec3d p = ctx.getSource().getPosition();
                    String coords = (int) Math.floor(p.x) + " " + (int) Math.floor(p.y) + " " + (int) Math.floor(p.z);
                    ctx.getSource().sendFeedback(() -> Text.literal("Вы стоите в точке ").append(Text.literal(coords).styled(st -> st
                            .withUnderline(true).withColor(Formatting.YELLOW)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, coords))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal("Нажмите, чтобы скопировать"))))), false);
                    return 1;
                }))
                .then(CommandManager.literal("quests").executes(ctx -> {
                    ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                    p.sendMessage(Text.literal("Задания:").formatted(Formatting.GOLD), false);
                    QuestService.describe(p).forEach(line -> p.sendMessage(line, false));
                    return 1;
                }))
                .then(CommandManager.literal("flags").requires(s -> s.hasPermissionLevel(2)).executes(ctx -> {
                    ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                    var flags = QuestService.flags(p);
                    p.sendMessage(Text.literal("Отметки: " + (flags.isEmpty() ? "нет" : String.join(", ", flags))).formatted(Formatting.GOLD), false);
                    return flags.size();
                }))
                .then(CommandManager.literal("skills").requires(s -> s.hasPermissionLevel(2))
                        .executes(ctx -> showSkills(ctx.getSource(), ctx.getSource().getPlayerOrThrow()))
                        .then(CommandManager.argument("player", EntityArgumentType.player())
                                .executes(ctx -> showSkills(ctx.getSource(), EntityArgumentType.getPlayer(ctx, "player")))))
                .then(CommandManager.literal("skill").requires(s -> s.hasPermissionLevel(2))
                        .then(CommandManager.argument("targets", EntityArgumentType.players())
                                .then(CommandManager.argument("skill", StringArgumentType.word())
                                        .suggests((ctx, b) -> CommandSource.suggestMatching(PackRegistry.skills().stream().map(sk -> sk.id), b))
                                        .then(CommandManager.argument("value", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 100))
                                                .executes(ctx -> {
                                                    String skill = StringArgumentType.getString(ctx, "skill");
                                                    if (PackRegistry.skill(skill) == null) { ctx.getSource().sendError(Text.literal("Нет навыка " + skill)); return 0; }
                                                    int value = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "value");
                                                    var players = EntityArgumentType.getPlayers(ctx, "targets");
                                                    players.forEach(p -> QuestService.changeSkill(p, skill, "set", value));
                                                    return players.size();
                                                })))))
                .then(CommandManager.literal("skillpoints").requires(s -> s.hasPermissionLevel(2))
                        .then(CommandManager.argument("targets", EntityArgumentType.players())
                                .then(CommandManager.argument("count", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 100))
                                        .executes(ctx -> {
                                            int count = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "count");
                                            var players = EntityArgumentType.getPlayers(ctx, "targets");
                                            players.forEach(p -> QuestService.giveSkillPoints(p, count));
                                            return players.size();
                                        }))))
                .then(CommandManager.literal("resetquests").requires(s -> s.hasPermissionLevel(2))
                        .then(CommandManager.argument("targets", EntityArgumentType.players()).executes(ctx -> {
                            var players = EntityArgumentType.getPlayers(ctx, "targets");
                            QuestState state = QuestState.get(ctx.getSource().getServer());
                            players.forEach(p -> {state.reset(p.getUuid());dev.npcstudio.quest.JournalService.reset(p);});
                            ctx.getSource().sendFeedback(() -> Text.literal("Прогресс заданий сброшен: " + players.size()), true);
                            return players.size();
                        }))));
    }

    /** Nearest NPC around the command source; reports an error when there is none. */
    private static StudioNpcEntity nearest(ServerCommandSource s, double range) { return nearest(s, range, null); }

    /** Nearest NPC, optionally only those with this name (or pack id). Each NPC keeps its own route and home. */
    private static StudioNpcEntity nearest(ServerCommandSource s, double range, String name) {
        Vec3d pos = s.getPosition();
        StudioNpcEntity best = null;
        for (StudioNpcEntity npc : s.getWorld().getEntitiesByClass(StudioNpcEntity.class, new Box(pos, pos).expand(range),
                e -> name == null || e.getName().getString().equalsIgnoreCase(name.trim()) || e.getNpcId().equals(name.trim())))
            if (best == null || npc.squaredDistanceTo(pos) < best.squaredDistanceTo(pos)) best = npc;
        if (best == null) s.sendError(Text.literal(name == null ? "Рядом нет NPC (ищу в радиусе " + (int) range + " блоков)"
                : "Рядом нет NPC «" + name + "» (ищу в радиусе " + (int) range + " блоков)"));
        return best;
    }

    private interface NpcAction { int run(ServerCommandSource s, StudioNpcEntity npc); }

    /** "/npcstudio <cmd>" acts on the nearest NPC, "/npcstudio <cmd> <NPC name>" on that specific one. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<ServerCommandSource> npcCommand(String literal, NpcAction action) {
        return CommandManager.literal(literal)
                .executes(ctx -> { StudioNpcEntity npc = nearest(ctx.getSource(), 32); return npc == null ? 0 : action.run(ctx.getSource(), npc); })
                .then(CommandManager.argument("npc", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> CommandSource.suggestMatching(PackRegistry.npcs().stream().map(n -> n.name), b))
                        .executes(ctx -> {
                            StudioNpcEntity npc = nearest(ctx.getSource(), 64, StringArgumentType.getString(ctx, "npc"));
                            return npc == null ? 0 : action.run(ctx.getSource(), npc);
                        }));
    }

    private static int routeAdd(ServerCommandSource s, StudioNpcEntity npc) {
        npc.route().add(BlockPos.ofFloored(s.getPosition()));
        s.sendFeedback(() -> Text.literal("Точка " + npc.route().size() + " маршрута " + npc.getName().getString() + " добавлена"
                + (patrols(npc) ? "" : ". Режим движения в Studio — не «Ходит по маршруту»: NPC пока не пойдёт")), false);
        return npc.route().size();
    }

    private static int routeClear(ServerCommandSource s, StudioNpcEntity npc) {
        npc.route().clear();
        s.sendFeedback(() -> Text.literal("Маршрут " + npc.getName().getString() + " очищен"), false);
        return 1;
    }

    private static int routeShow(ServerCommandSource s, StudioNpcEntity npc) {
        StringBuilder sb = new StringBuilder("Маршрут " + npc.getName().getString() + ":");
        if (npc.route().isEmpty()) sb.append(" пусто");
        for (int i = 0; i < npc.route().size(); i++) {
            BlockPos p = npc.route().get(i);
            sb.append("\n ").append(i + 1).append(". ").append(p.getX()).append(' ').append(p.getY()).append(' ').append(p.getZ());
        }
        s.sendFeedback(() -> Text.literal(sb.toString()), false);
        return npc.route().size();
    }

    private static int moveHome(ServerCommandSource s, StudioNpcEntity npc) {
        npc.setHome(s.getPosition());
        s.sendFeedback(() -> Text.literal("Дом " + npc.getName().getString() + " перенесён сюда"), false);
        return 1;
    }

    private static int showSkills(ServerCommandSource s, ServerPlayerEntity p) {
        StringBuilder sb = new StringBuilder("Навыки " + p.getName().getString() + " (свободных очков: " + QuestService.skillPoints(p) + "):");
        for (var skill : PackRegistry.skills())
            sb.append("\n ").append(skill.name).append(" (").append(skill.id).append("): ").append(QuestService.skillLevel(p, skill.id)).append('/').append((int) skill.max);
        s.sendFeedback(() -> Text.literal(sb.toString()), false);
        return 1;
    }

    private static boolean patrols(StudioNpcEntity npc) {
        return npc.definition() != null && "patrol".equals(npc.definition().movement.mode);
    }

    /** "/npcstudio info [name]": what the nearest NPC is — model, hitbox, visibility, home. */
    private static int info(ServerCommandSource s, StudioNpcEntity npc) {
        Vec3d home = npc.home();
        String text = npc.getName().getString() + " (" + npc.getNpcId() + ")"
                + "\n  модель: " + npc.getModel() + ", хитбокс " + String.format(java.util.Locale.ROOT, "%.2f x %.2f", npc.getWidth(), npc.getHeight())
                + "\n  " + (npc.isInvisible() ? "невидимый" : "видимый") + ", имя " + (npc.isCustomNameVisible() ? "видно" : "скрыто")
                + "\n  здоровье " + Math.round(npc.getHealth()) + "/" + Math.round(npc.getMaxHealth())
                + ", дом " + Math.round(home.x) + " " + Math.round(home.y) + " " + Math.round(home.z);
        s.sendFeedback(() -> Text.literal(text).formatted(Formatting.YELLOW), false);
        return 1;
    }

    private static int list(CommandContext<ServerCommandSource> ctx) {
        ServerCommandSource s = ctx.getSource();
        if (PackRegistry.npcs().isEmpty()) {
            s.sendFeedback(() -> Text.literal("NPC не загружены. Положите .npcpack в " + packDir().toAbsolutePath() + " и выполните /npcstudio reload"), false);
            return 0;
        }
        s.sendFeedback(() -> Text.literal("NPC (" + PackRegistry.npcs().size() + "), заданий: " + PackRegistry.quests().size()).formatted(Formatting.GOLD), false);
        for (PackModel.Npc n : PackRegistry.npcs())
            s.sendFeedback(() -> Text.literal("• " + n.name + (n.role.isBlank() ? "" : " — " + n.role)).formatted(Formatting.YELLOW), false);
        return PackRegistry.npcs().size();
    }

    private static int spawn(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerCommandSource s = ctx.getSource();
        String wanted = StringArgumentType.getString(ctx, "npc");
        PackModel.Npc def = PackRegistry.find(wanted);
        if (def == null) {
            s.sendError(Text.literal("NPC «" + wanted + "» не найден. Список: /npcstudio list"));
            return 0;
        }
        StudioNpcEntity npc = NPC.create(s.getWorld());
        if (npc == null) return 0;
        Vec3d pos = s.getPosition();
        float yaw = s.getRotation().y + 180; // face whoever spawned it
        npc.refreshPositionAndAngles(pos.x, pos.y, pos.z, yaw, 0);
        npc.setHeadYaw(yaw);
        npc.setBodyYaw(yaw);
        npc.setHome(pos);
        npc.applyDefinition(def, true);
        s.getWorld().spawnEntity(npc);
        s.sendFeedback(() -> Text.literal("Появился NPC " + def.name), true);
        return 1;
    }
}
