package noppes.npcs.ai.movement;

import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * 1.12.2 {@code EntityAIFollow}: walks the NPC to its owner ({@code npc.getOwner()}: the follower job's leader, later
 * the follower and companion roles) while it is not attacking and farther than {@code followRange()}. Every 10 ticks
 * it looks at the owner and paths to it at speed {@code 1 + distance / 150} (at most 3, +0.5 while the owner
 * sprints); with no way there (no path, or only a partial one) and the owner more than 16 blocks away, the NPC
 * is teleported next to it. 1.12.2 teleported only when no path was made at all, which a walled-in owner never gave
 * (the pathfinder returns a partial path).
 */
public final class NpcFollowGoal extends Goal {

    private static final int PERIOD = 10;
    private static final double TELEPORT_RANGE = 16.0d;

    private final EntityCustomNpc npc;
    @Nullable
    private LivingEntity owner;
    private int updateTick;

    public NpcFollowGoal(EntityCustomNpc npc) {
        this.npc = npc;
        setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK)); // 1.12.2 PASSIVE + LOOK
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    private boolean ownerWanted() {
        owner = npc.getOwner();
        return npc.isAlive() && !npc.isKilled() && !npc.isAttacking() && owner != null
                && npc.ai.getAnimationType() != 1;
    }

    @Override
    public boolean canUse() {
        return ownerWanted() && !npc.isInRange(owner, npc.followRange());
    }

    @Override
    public boolean canContinueToUse() {
        return !npc.getNavigation().isDone() && ownerWanted() && !npc.isInRange(owner, npc.followRange());
    }

    @Override
    public void start() {
        updateTick = PERIOD;
    }

    @Override
    public void stop() {
        owner = null;
        npc.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (owner == null) {
            return;
        }
        if (++updateTick < PERIOD) {
            return;
        }
        updateTick = 0;
        npc.getLookControl().setLookAt(owner, 10.0f, npc.getMaxHeadXRot());
        double speed = Math.min(3.0d, 1.0d + npc.distanceTo(owner) / 150.0d);
        if (owner.isSprinting()) {
            speed += 0.5d;
        }
        PathNavigation navigation = npc.getNavigation();
        Path path = navigation.createPath(owner, 0);
        if (path != null) {
            navigation.moveTo(path, speed);
        }
        if ((path == null || !path.canReach()) && !npc.isInRange(owner, TELEPORT_RANGE)) {
            npc.teleportNear(owner);
        }
    }
}
