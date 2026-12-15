package dev.npcstudio.entity;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/** Walks wherever {@link StudioNpcEntity#moveTarget()} says: home, a patrol point, a wander spot or a followed player. */
final class NpcMoveGoal extends Goal {
    private final StudioNpcEntity npc;
    private Vec3d target;
    private int repath;

    NpcMoveGoal(StudioNpcEntity npc) {
        this.npc = npc;
        setControls(EnumSet.of(Control.MOVE));
    }

    @Override
    public boolean canStart() {
        target = npc.moveTarget();
        return target != null;
    }

    @Override
    public boolean shouldContinue() {
        return canStart();
    }

    @Override
    public void start() {
        repath = 0;
    }

    @Override
    public void tick() {
        if (--repath <= 0 || npc.getNavigation().isIdle()) {
            repath = 20;
            npc.getNavigation().startMovingTo(target.x, target.y, target.z, npc.isFollowing() ? 1.25 : 1.0);
        }
    }

    @Override
    public void stop() {
        npc.getNavigation().stop();
    }
}
