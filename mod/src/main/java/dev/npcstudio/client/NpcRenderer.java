package dev.npcstudio.client;

import dev.npcstudio.entity.StudioNpcEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * Draws an NPC either with the player model (wide or slim arms, armor, held items, skin from the pack)
 * or as any other mob: a hidden copy of that mob is posed like the NPC and drawn by its own renderer.
 */
public final class NpcRenderer extends EntityRenderer<StudioNpcEntity> {
    private static final Identifier STEVE = new Identifier("minecraft", "textures/entity/player/wide/steve.png");
    private static final Map<String, Identifier> SKINS = new HashMap<>();

    private final PlayerLike wide, slim;

    public NpcRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        shadowRadius = 0.5f;
        wide = new PlayerLike(ctx, false);
        slim = new PlayerLike(ctx, true);
    }

    @Override
    public void render(StudioNpcEntity npc, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        shadowRadius = Math.min(2f, npc.getWidth() * 0.8f); // the shadow follows the hitbox (none when invisible)
        if (npc.isInvisible()) { // only the name and bubble, if they are shown
            super.render(npc, yaw, tickDelta, matrices, consumers, light);
            if (labelVisible(npc)) drawBubble(npc, tickDelta, matrices, consumers);
            return;
        }
        LivingEntity look = npc.disguise();
        if (look == null) {
            (npc.isSlim() ? slim : wide).render(npc, yaw, tickDelta, matrices, consumers, light);
            if (labelVisible(npc)) drawBubble(npc, tickDelta, matrices, consumers);
            return;
        }
        pose(npc, look);
        @SuppressWarnings("unchecked")
        EntityRenderer<LivingEntity> renderer = (EntityRenderer<LivingEntity>) MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(look);
        renderer.render(look, yaw, tickDelta, matrices, consumers, light);
        super.render(npc, yaw, tickDelta, matrices, consumers, light); // name tag
        if (labelVisible(npc)) drawBubble(npc, tickDelta, matrices, consumers);
    }

    /** Name shown: unless hidden in the editor; builders in creative or spectator mode always see it. */
    static boolean labelVisible(StudioNpcEntity npc) {
        if (!npc.hasCustomName()) return false;
        if (npc.isCustomNameVisible()) return true;
        var player = MinecraftClient.getInstance().player;
        return player != null && (player.isCreative() || player.isSpectator());
    }

    @Override
    protected boolean hasLabel(StudioNpcEntity npc) {
        return labelVisible(npc) && npc != MinecraftClient.getInstance().getCameraEntity();
    }

    /** «…», «!» or «?» bubble above the name, facing the camera and gently bobbing. */
    private void drawBubble(StudioNpcEntity npc, float tickDelta, MatrixStack matrices, VertexConsumerProvider consumers) {
        int marker = NpcStudioClient.marker(npc.getId());
        if (marker == 0) return;
        UiSprites.Sprite s = marker == 3 ? UiSprites.BUBBLE_TURN_IN : marker == 2 ? UiSprites.BUBBLE_QUEST : UiSprites.BUBBLE_TALK;
        float bob = (float) Math.sin((npc.age + tickDelta) * 0.1) * 0.05f;
        float half = 0.26f, halfH = half * s.h() / (float) s.w();
        matrices.push();
        matrices.translate(0, npc.getHeight() + 0.85 + halfH + bob, 0);
        matrices.multiply(dispatcher.getRotation());
        Matrix4f pos = matrices.peek().getPositionMatrix();
        Matrix3f normal = matrices.peek().getNormalMatrix();
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(s.id()));
        int full = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        // In the camera-facing frame +x points to the viewer's left and +y up (same as name tags).
        vertex(vc, pos, normal, half, halfH, 0, 0, full);
        vertex(vc, pos, normal, half, -halfH, 0, 1, full);
        vertex(vc, pos, normal, -half, -halfH, 1, 1, full);
        vertex(vc, pos, normal, -half, halfH, 1, 0, full);
        matrices.pop();
    }

    private static void vertex(VertexConsumer vc, Matrix4f pos, Matrix3f normal, float x, float y, float u, float v, int light) {
        vc.vertex(pos, x, y, 0).color(255, 255, 255, 255).texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(normal, 0, 0, 1).next();
    }

    /** Copies position, rotation, animation and gear from the NPC to its look-alike. */
    private static void pose(StudioNpcEntity npc, LivingEntity d) {
        d.setPos(npc.getX(), npc.getY(), npc.getZ());
        d.prevX = npc.prevX; d.prevY = npc.prevY; d.prevZ = npc.prevZ;
        d.setYaw(npc.getYaw()); d.prevYaw = npc.prevYaw;
        d.setPitch(npc.getPitch()); d.prevPitch = npc.prevPitch;
        d.bodyYaw = npc.bodyYaw; d.prevBodyYaw = npc.prevBodyYaw;
        d.headYaw = npc.headYaw; d.prevHeadYaw = npc.prevHeadYaw;
        d.age = npc.frozen() ? 0 : npc.age;
        d.hurtTime = npc.hurtTime;
        d.deathTime = npc.deathTime;
        d.handSwingProgress = npc.handSwingProgress;
        d.lastHandSwingProgress = npc.lastHandSwingProgress;
        d.setOnGround(npc.isOnGround());
        for (EquipmentSlot slot : EquipmentSlot.values()) d.equipStack(slot, npc.getEquippedStack(slot));
    }

    @Override
    public Identifier getTexture(StudioNpcEntity npc) {
        return SKINS.computeIfAbsent(npc.getSkin(), NpcRenderer::resolve);
    }

    /**
     * Skin ids from the editor: "minecraft:player/steve" (built-in skins: steve, alex, ari, kai, noor,
     * sunny, zuri, efe, makena), any "namespace:textures/....png" from a resource pack, or
     * "namespace:path" meaning textures/entity/path.png. Missing textures fall back to Steve.
     */
    static Identifier resolve(String skin) {
        if (skin == null || skin.isBlank()) return STEVE;
        Identifier raw = Identifier.tryParse(skin.trim().toLowerCase());
        if (raw == null) return STEVE;
        String path = raw.getPath();
        Identifier id;
        if (path.endsWith(".png")) id = raw;
        else {
            if (raw.getNamespace().equals("minecraft") && path.startsWith("player/") && !path.startsWith("player/wide/") && !path.startsWith("player/slim/"))
                path = "player/wide/" + path.substring("player/".length());
            id = Identifier.of(raw.getNamespace(), "textures/entity/" + path + ".png");
        }
        if (id == null) return STEVE;
        return MinecraftClient.getInstance().getResourceManager().getResource(id).isPresent() ? id : STEVE;
    }

    /** Player model with armor and held items. */
    private static final class PlayerLike extends BipedEntityRenderer<StudioNpcEntity, PlayerEntityModel<StudioNpcEntity>> {
        PlayerLike(EntityRendererFactory.Context ctx, boolean slim) {
            super(ctx, new PlayerEntityModel<>(ctx.getPart(slim ? EntityModelLayers.PLAYER_SLIM : EntityModelLayers.PLAYER), slim), 0.5f);
            addFeature(new ArmorFeatureRenderer<>(this,
                    new BipedEntityModel<>(ctx.getPart(slim ? EntityModelLayers.PLAYER_SLIM_INNER_ARMOR : EntityModelLayers.PLAYER_INNER_ARMOR)),
                    new BipedEntityModel<>(ctx.getPart(slim ? EntityModelLayers.PLAYER_SLIM_OUTER_ARMOR : EntityModelLayers.PLAYER_OUTER_ARMOR)),
                    ctx.getModelManager()));
        }

        @Override
        public Identifier getTexture(StudioNpcEntity npc) {
            return SKINS.computeIfAbsent(npc.getSkin(), NpcRenderer::resolve);
        }

        @Override
        protected float getAnimationProgress(StudioNpcEntity npc, float tickDelta) {
            return npc.frozen() ? 0 : super.getAnimationProgress(npc, tickDelta);
        }

        @Override
        protected boolean hasLabel(StudioNpcEntity npc) {
            return labelVisible(npc) && npc != MinecraftClient.getInstance().getCameraEntity();
        }
    }
}
