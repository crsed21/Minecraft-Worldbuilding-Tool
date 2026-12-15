package dev.npcstudio.entity;

import dev.npcstudio.dialogue.DialogueService;
import dev.npcstudio.engine.GraphEngine;
import dev.npcstudio.pack.PackModel;
import dev.npcstudio.pack.PackRegistry;
import dev.npcstudio.quest.QuestService;
import dev.npcstudio.util.Ids;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtLong;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.screen.MerchantScreenHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.Merchant;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** An NPC whose look, gear, movement, trade, dialogue and behavior come from an NPC Studio pack. */
public class StudioNpcEntity extends PathAwareEntity implements Merchant {
    private static final TrackedData<String> NPC_ID = DataTracker.registerData(StudioNpcEntity.class, TrackedDataHandlerRegistry.STRING);
    private static final TrackedData<String> SKIN = DataTracker.registerData(StudioNpcEntity.class, TrackedDataHandlerRegistry.STRING);
    private static final TrackedData<String> MODEL = DataTracker.registerData(StudioNpcEntity.class, TrackedDataHandlerRegistry.STRING);
    private static final TrackedData<Boolean> SLIM = DataTracker.registerData(StudioNpcEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    /** «Невидимый» from the editor. Own flag: vanilla clears its invisibility flag whenever potion effects update. */
    private static final TrackedData<Boolean> HIDDEN = DataTracker.registerData(StudioNpcEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    /** Minecraft caps max health at 1024; Studio allows more. */
    private static final TrackedData<Boolean> FROZEN = DataTracker.registerData(StudioNpcEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<String> COLLISION = DataTracker.registerData(StudioNpcEntity.class, TrackedDataHandlerRegistry.STRING);
    private static final double MAX_HEALTH_CAP = 1024;
    private static final double FOLLOW_RANGE = 48, TRADE_RANGE = 8;
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private record Pending(int[] ticks, String nodeId, UUID player) {}

    private final List<Pending> pending = new ArrayList<>();
    private int appliedGeneration = -1;
    private boolean initFired;

    // movement
    private Vec3d home;
    private final List<BlockPos> route = new ArrayList<>();
    private int routeIndex, waitTicks;
    private Vec3d wanderTarget;
    private UUID following;

    // trade
    private PlayerEntity customer;
    private TradeOfferList offers;
    private final List<String> offerIds = new ArrayList<>();
    private final Map<String, Integer> uses = new HashMap<>();
    private long lastRestock = -1;

    // client-side look-alike entity for non-player models
    private LivingEntity disguise;
    private String disguiseModel = "";

    public StudioNpcEntity(EntityType<? extends PathAwareEntity> type, World world) {
        super(type, world);
        setPersistent();
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 20)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.25);
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        dataTracker.startTracking(NPC_ID, "");
        dataTracker.startTracking(SKIN, "");
        dataTracker.startTracking(MODEL, "player");
        dataTracker.startTracking(SLIM, false);
        dataTracker.startTracking(HIDDEN, false);
        dataTracker.startTracking(FROZEN, false);
        dataTracker.startTracking(COLLISION, "pushable");
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(1, new NpcMoveGoal(this));
        goalSelector.add(2, new LookAtEntityGoal(this, PlayerEntity.class, 8f));
        goalSelector.add(3, new LookAroundGoal(this));
    }

    public String getNpcId() { return dataTracker.get(NPC_ID); }

    /** Invisible when the editor says so, or from an invisibility potion. */
    @Override
    public boolean isInvisible() { return dataTracker.get(HIDDEN) || super.isInvisible(); }

    public boolean frozen() { return dataTracker.get(FROZEN); }
    @Override public boolean isPushable() { return !frozen() && "pushable".equals(dataTracker.get(COLLISION)) && super.isPushable(); }
    @Override public boolean isCollidable() { return isAlive() && "solid".equals(dataTracker.get(COLLISION)); }
    @Override public void pushAwayFrom(Entity other) { if (isPushable()) super.pushAwayFrom(other); }
    @Override public void takeKnockback(double strength, double x, double z) { if (isPushable()) super.takeKnockback(strength, x, z); }
    @Override public void addVelocity(double x, double y, double z) {
        if (isPushable()) super.addVelocity(x, y, z);
    }
    @Override public void move(net.minecraft.entity.MovementType type, Vec3d motion) {
        if (!frozen()) super.move(type, motion);
    }
    public void disappear() {
        closeInteractions();
        pending.clear();
        discard(); // no death event, loot or respawn
    }
    private void closeInteractions() {
        for (ServerPlayerEntity p : getServer().getPlayerManager().getPlayerList()) {
            if (DialogueService.isTalkingTo(p, this)) DialogueService.close(p, true);
        }
        if (customer instanceof ServerPlayerEntity p) p.closeHandledScreen();
        customer = null;
    }
    public void relocate(double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
        closeInteractions();
        getNavigation().stop(); following = null; route.clear(); routeIndex = 0; waitTicks = 0;
        setVelocity(Vec3d.ZERO);
        refreshPositionAfterTeleport(Math.max(-29999984, Math.min(29999984, x)), Math.max(-64, Math.min(320, y)), Math.max(-29999984, Math.min(29999984, z)));
        setHome(getPos());
    }
    // ------------------------------------------------------------------ hitbox

    /** The hitbox follows the model: a cat is small, a golem is big. Players and unknown ids — player size. */
    @Override
    public EntityDimensions getDimensions(EntityPose pose) {
        String model = getModel();
        if (model == null || "player".equals(model)) return super.getDimensions(pose);
        return EntityType.get(model)
                .map(t -> t.getDimensions())
                .map(d -> EntityDimensions.changing(Math.max(0.2f, Math.min(4f, d.width)), Math.max(0.2f, Math.min(6f, d.height))))
                .orElseGet(() -> super.getDimensions(pose));
    }

    /** A new model (from the pack, the save or the server) resizes the hitbox on both sides. */
    @Override
    public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if (MODEL.equals(data)) calculateDimensions();
    }
    public String getSkin() { return dataTracker.get(SKIN); }
    public String getModel() { return dataTracker.get(MODEL); }
    public boolean isSlim() { return dataTracker.get(SLIM); }
    public PackModel.Npc definition() { return PackRegistry.npc(getNpcId()); }

    /** Takes look, gear and stats from the definition. {@code heal} restores full health (spawn, respawn). */
    public void applyDefinition(PackModel.Npc def, boolean heal) {
        dataTracker.set(NPC_ID, def.id);
        dataTracker.set(SKIN, def.appearance.skin == null ? "" : def.appearance.skin);
        dataTracker.set(MODEL, def.appearance.model == null ? "player" : def.appearance.model);
        dataTracker.set(SLIM, def.appearance.slim);
        setCustomName(Text.literal(def.name.isBlank() ? "NPC" : def.name));
        setCustomNameVisible(!def.appearance.hideName);
        dataTracker.set(HIDDEN, def.appearance.invisible);
        dataTracker.set(FROZEN, def.movement.frozen);
        dataTracker.set(COLLISION, def.movement.collision == null ? "pushable" : def.movement.collision);
        setAiDisabled(def.movement.frozen);
        setNoGravity(def.movement.frozen);
        if (def.movement.frozen) { getNavigation().stop(); setVelocity(Vec3d.ZERO); }
        double maxHealth = Math.max(1, Math.min(MAX_HEALTH_CAP, def.stats.health));
        getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(maxHealth);
        getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED).setBaseValue(Math.max(0, Math.min(10, def.stats.speed)));
        if (heal || getHealth() > maxHealth) setHealth((float) maxHealth);
        PackModel.Equipment eq = def.equipment;
        String[] items = {eq.mainHand, eq.offHand, eq.head, eq.chest, eq.legs, eq.feet};
        for (int i = 0; i < SLOTS.length; i++) {
            equipStack(SLOTS[i], Ids.stack(items[i], 1));
            setEquipmentDropChance(SLOTS[i], 0f);
        }
        if (home == null) home = getPos();
        offers = null; // rebuilt from the new definition on next trade
        appliedGeneration = PackRegistry.generation();
    }

    // ------------------------------------------------------------------ events

    @Override
    protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (hand != Hand.MAIN_HAND) return ActionResult.PASS;
        if (getWorld().isClient) return ActionResult.SUCCESS;
        if (!(player instanceof ServerPlayerEntity sp)) return ActionResult.PASS;
        PackModel.Npc def = definition();
        if (def == null) {
            sp.sendMessage(Text.literal("Этот NPC (" + getNpcId() + ") не найден в загруженных пакетах. Выполните /npcstudio reload.").formatted(Formatting.RED), false);
            return ActionResult.SUCCESS;
        }
        QuestService.onTalk(sp, def.id);
        // Without an "interact" event the NPC talks; with no dialogue but goods, it trades.
        if (!GraphEngine.fire(def.behavior, "interact", effects(sp, false))) {
            if (def.dialogue.node(def.dialogue.startNodeId) != null) DialogueService.open(sp, this);
            else if (!def.trade.offers.isEmpty()) openTrade(sp);
        }
        return ActionResult.SUCCESS;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (getWorld().isClient) return super.damage(source, amount);
        PackModel.Npc def = definition();
        ServerPlayerEntity attacker = source.getAttacker() instanceof ServerPlayerEntity p ? p : null;
        if (def != null && def.life.invulnerable && !source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            if (attacker != null && hurtTime == 0) {
                hurtTime = 10; // throttles the event like a real hit would
                fire("damaged", attacker);
            }
            return false;
        }
        boolean hurt = super.damage(source, amount);
        if (hurt && isAlive()) fire("damaged", attacker);
        return hurt;
    }

    @Override
    public void onDeath(DamageSource source) {
        super.onDeath(source);
        if (getWorld().isClient) return;
        fire("died", source.getAttacker() instanceof ServerPlayerEntity p ? p : null);
        PackModel.Npc def = definition();
        // /kill (generic_kill) removes an NPC for good; any other death respawns it if enabled.
        if (def != null && def.life.respawn && !source.isOf(DamageTypes.GENERIC_KILL)) RespawnState.schedule(this, def);
    }

    @Override
    public void tick() {
        float fixedYaw = getYaw(), fixedPitch = getPitch(), fixedHead = headYaw, fixedBody = bodyYaw;
        if (frozen()) setVelocity(Vec3d.ZERO);
        super.tick();
        if (frozen()) {
            setVelocity(Vec3d.ZERO);
            setYaw(fixedYaw); setPitch(fixedPitch); headYaw = fixedHead; bodyYaw = fixedBody;
            prevYaw = fixedYaw; prevPitch = fixedPitch; prevHeadYaw = fixedHead; prevBodyYaw = fixedBody;
        }
        if (getWorld().isClient) {
            updateDisguise();
            return;
        }
        PackModel.Npc def = definition();
        if (def == null) return;
        if (appliedGeneration != PackRegistry.generation()) applyDefinition(def, false);
        if (home == null) home = getPos();
        if (!initFired) {
            initFired = true;
            fire("init", null);
        }
        if (!isAlive()) return;
        if (!pending.isEmpty()) runPending(def);
        if (!isAlive()) return;
        if (!GraphEngine.events(def.behavior, "tick").isEmpty()) fire("tick", null);
        PlayerEntity talker = busyWith();
        if (talker != null && !frozen()) getLookControl().lookAt(talker, 30, 30);
        if (customer instanceof ServerPlayerEntity trader && (!trader.isAlive() || trader.squaredDistanceTo(this) > TRADE_RANGE * TRADE_RANGE)) trader.closeHandledScreen();
    }

    private void fire(String event, ServerPlayerEntity player) {
        PackModel.Npc def = definition();
        if (def != null) GraphEngine.fire(def.behavior, event, effects(player, false));
    }

    public NpcEffects effects(ServerPlayerEntity player, boolean inDialogue) { return new NpcEffects(this, player, inDialogue); }

    void schedule(int ticks, String nodeId, ServerPlayerEntity player) {
        if (pending.size() < 256) pending.add(new Pending(new int[]{ticks}, nodeId, player == null ? null : player.getUuid()));
    }

    private void runPending(PackModel.Npc def) {
        List<Pending> due = new ArrayList<>();
        for (Iterator<Pending> it = pending.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            if (--p.ticks()[0] <= 0) { due.add(p); it.remove(); }
        }
        for (Pending p : due) {
            if (!isAlive()) break;
            ServerPlayerEntity player = p.player() == null ? null : getServer().getPlayerManager().getPlayer(p.player());
            GraphEngine.run(def.behavior, p.nodeId(), effects(player, false));
        }
    }

    /** Chat line from this NPC to players within 16 blocks. */
    public void say(String text) {
        if (text.isBlank() || !(getWorld() instanceof ServerWorld world)) return;
        Text line = Text.literal("<" + getName().getString() + "> ").formatted(Formatting.GOLD).append(Text.literal(text).formatted(Formatting.WHITE));
        for (ServerPlayerEntity p : world.getPlayers(p -> p.squaredDistanceTo(this) < 16 * 16)) p.sendMessage(line, false);
    }

    // ------------------------------------------------------------------ movement

    public Vec3d home() { return home == null ? getPos() : home; }
    public void setHome(Vec3d pos) { home = pos; wanderTarget = null; }
    public List<BlockPos> route() { return route; }
    public boolean isFollowing() { return following != null; }
    public void follow(ServerPlayerEntity player) { following = player.getUuid(); }
    public void goHome() { following = null; wanderTarget = null; }

    /** The player this NPC is talking or trading with, if any: it stands still and looks at them. */
    private PlayerEntity busyWith() {
        if (customer != null) return customer;
        return DialogueService.talkingTo(this);
    }

    /** Where the NPC wants to walk right now, or null to stay. Called by {@link NpcMoveGoal}. */
    Vec3d moveTarget() {
        PackModel.Npc def = definition();
        if (def == null || frozen() || getWorld().isClient || busyWith() != null || def.stats.speed <= 0) return null;
        if (following != null) {
            ServerPlayerEntity p = getServer().getPlayerManager().getPlayer(following);
            if (p == null || !p.isAlive() || p.getWorld() != getWorld() || p.squaredDistanceTo(this) > FOLLOW_RANGE * FOLLOW_RANGE) following = null;
            else return p.squaredDistanceTo(this) > 9 ? p.getPos() : null;
        }
        Vec3d base = home();
        switch (def.movement.mode) {
            case "patrol" -> {
                if (route.isEmpty()) break;
                if (waitTicks > 0) { waitTicks--; return null; }
                routeIndex %= route.size();
                Vec3d point = Vec3d.ofBottomCenter(route.get(routeIndex));
                if (point.squaredDistanceTo(getPos()) < 2.25) {
                    routeIndex = (routeIndex + 1) % route.size();
                    waitTicks = 40;
                    return null;
                }
                return point;
            }
            case "wander" -> {
                if (wanderTarget != null && wanderTarget.squaredDistanceTo(getPos()) > 2.25 && getRandom().nextInt(400) != 0) return wanderTarget;
                wanderTarget = null;
                if (getRandom().nextInt(80) != 0) return null;
                double r = Math.max(1, Math.min(64, def.movement.radius));
                double angle = getRandom().nextDouble() * Math.PI * 2, dist = Math.sqrt(getRandom().nextDouble()) * r;
                BlockPos column = BlockPos.ofFloored(base.x + Math.cos(angle) * dist, base.y, base.z + Math.sin(angle) * dist);
                BlockPos ground = getWorld().getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, column);
                if (Math.abs(ground.getY() - base.y) > 6) return null; // don't climb mountains or fall into caves
                wanderTarget = Vec3d.ofBottomCenter(ground);
                return wanderTarget;
            }
            default -> {}
        }
        return base.squaredDistanceTo(getPos()) > 4 ? base : null;
    }

    // ------------------------------------------------------------------ trade (vanilla trading window)

    public void openTrade(ServerPlayerEntity player) {
        PackModel.Npc def = definition();
        if (def == null || def.trade.offers.isEmpty()) {
            player.sendMessage(Text.literal(getName().getString() + " ничего не продаёт.").formatted(Formatting.GRAY), true);
            return;
        }
        if (customer != null && customer != player && customer.currentScreenHandler instanceof MerchantScreenHandler) {
            player.sendMessage(Text.literal(getName().getString() + " сейчас занят.").formatted(Formatting.GRAY), true);
            return;
        }
        long now = getWorld().getTime();
        if (lastRestock < 0) lastRestock = now;
        if (def.trade.restockMinutes > 0 && now - lastRestock >= (long) (def.trade.restockMinutes * 1200)) {
            uses.clear();
            lastRestock = now;
        }
        offers = buildOffers(def);
        setCustomer(player);
        sendOffers(player, getDisplayName(), 0);
    }

    private TradeOfferList buildOffers(PackModel.Npc def) {
        TradeOfferList list = new TradeOfferList();
        offerIds.clear();
        for (PackModel.Offer o : def.trade.offers) {
            ItemStack buy = Ids.stack(o.buy.item, (int) o.buy.count), sell = Ids.stack(o.sell.item, (int) o.sell.count);
            ItemStack buy2 = o.buy2.item.isBlank() ? ItemStack.EMPTY : Ids.stack(o.buy2.item, (int) o.buy2.count);
            if (buy.isEmpty() || sell.isEmpty()) continue;
            int max = o.stock <= 0 ? Integer.MAX_VALUE : (int) o.stock;
            list.add(new TradeOffer(buy, buy2, sell, Math.min(uses.getOrDefault(o.id, 0), max), max, 0, 0f));
            offerIds.add(o.id);
        }
        return list;
    }

    @Override public void setCustomer(@Nullable PlayerEntity c) { customer = c; }
    @Override @Nullable public PlayerEntity getCustomer() { return customer; }
    @Override public TradeOfferList getOffers() {
        if (offers == null) offers = definition() == null ? new TradeOfferList() : buildOffers(definition());
        return offers;
    }
    @Override public void setOffersFromServer(TradeOfferList list) { offers = list; }
    @Override public void trade(TradeOffer offer) {
        offer.use();
        int i = offers == null ? -1 : offers.indexOf(offer);
        if (i >= 0 && i < offerIds.size()) uses.merge(offerIds.get(i), 1, Integer::sum);
        playSound(SoundEvents.ENTITY_VILLAGER_YES, 0.6f, 1f);
    }
    @Override public void onSellingItem(ItemStack stack) {}
    @Override public int getExperience() { return 0; }
    @Override public void setExperienceFromServer(int experience) {}
    @Override public boolean isLeveledMerchant() { return false; }
    @Override public SoundEvent getYesSound() { return SoundEvents.ENTITY_VILLAGER_YES; }
    @Override public boolean isClient() { return getWorld().isClient; }

    // ------------------------------------------------------------------ sounds

    private SoundEvent custom(String id) { return Ids.sound(id); }

    @Override
    @Nullable
    protected SoundEvent getAmbientSound() {
        PackModel.Npc def = definition();
        return def == null ? null : custom(def.sounds.ambient);
    }

    @Override
    public int getMinAmbientSoundDelay() {
        PackModel.Npc def = definition();
        return def == null ? 80 : (int) Math.max(20, Math.min(12000, def.sounds.interval * 20));
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        PackModel.Npc def = definition();
        SoundEvent s = def == null ? null : custom(def.sounds.hurt);
        return s != null ? s : super.getHurtSound(source);
    }

    @Override
    protected SoundEvent getDeathSound() {
        PackModel.Npc def = definition();
        SoundEvent s = def == null ? null : custom(def.sounds.death);
        return s != null ? s : super.getDeathSound();
    }

    /** Sound when a conversation starts (editor: "При начале разговора"). */
    public void playTalkSound() {
        PackModel.Npc def = definition();
        SoundEvent s = def == null ? null : custom(def.sounds.talk);
        if (s != null) getWorld().playSound(null, getX(), getY(), getZ(), s, SoundCategory.NEUTRAL, 1f, 1f);
    }

    // ------------------------------------------------------------------ client: other mob models

    /** A non-player model is drawn by rendering a hidden copy of that mob in this NPC's pose. */
    @Nullable
    public LivingEntity disguise() { return disguise; }

    private void updateDisguise() {
        String model = getModel();
        if (!model.equals(disguiseModel)) {
            disguiseModel = model;
            disguise = null;
            if (!"player".equals(model)) {
                Entity created = EntityType.get(model).map(t -> t.create(getWorld())).orElse(null);
                if (created instanceof LivingEntity living) disguise = living;
            }
        }
        // Walking animation advances once per tick, exactly like the NPC's own.
        if (disguise != null) disguise.limbAnimator.updateLimbs(limbAnimator.getSpeed(), 1f);
    }

    // ------------------------------------------------------------------ persistence

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) { return false; }

    public NbtCompound writeHome(NbtCompound nbt) {
        if (home != null) {
            nbt.putDouble("HomeX", home.x);
            nbt.putDouble("HomeY", home.y);
            nbt.putDouble("HomeZ", home.z);
        }
        NbtList list = new NbtList();
        for (BlockPos p : route) list.add(NbtLong.of(p.asLong()));
        nbt.put("Route", list);
        return nbt;
    }

    public void readHome(NbtCompound nbt) {
        if (nbt.contains("HomeX")) home = new Vec3d(nbt.getDouble("HomeX"), nbt.getDouble("HomeY"), nbt.getDouble("HomeZ"));
        route.clear();
        NbtList list = nbt.getList("Route", NbtElement.LONG_TYPE);
        for (int i = 0; i < list.size(); i++) route.add(BlockPos.fromLong(((NbtLong) list.get(i)).longValue()));
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putString("NpcId", getNpcId());
        nbt.putString("Skin", getSkin());
        nbt.putString("Model", getModel());
        nbt.putBoolean("Slim", isSlim());
        nbt.putBoolean("Frozen", frozen());
        nbt.putString("Collision", dataTracker.get(COLLISION));
        writeHome(nbt);
        NbtCompound used = new NbtCompound();
        uses.forEach(used::putInt);
        nbt.put("TradeUses", used);
        nbt.putLong("LastRestock", lastRestock);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        dataTracker.set(NPC_ID, nbt.getString("NpcId"));
        dataTracker.set(SKIN, nbt.getString("Skin"));
        if (nbt.contains("Model")) dataTracker.set(MODEL, nbt.getString("Model"));
        dataTracker.set(SLIM, nbt.getBoolean("Slim"));
        dataTracker.set(FROZEN, nbt.getBoolean("Frozen"));
        if (nbt.contains("Collision")) dataTracker.set(COLLISION, nbt.getString("Collision"));
        readHome(nbt);
        uses.clear();
        NbtCompound used = nbt.getCompound("TradeUses");
        for (String key : used.getKeys()) uses.put(key, used.getInt(key));
        lastRestock = nbt.contains("LastRestock") ? nbt.getLong("LastRestock") : -1;
    }
}
