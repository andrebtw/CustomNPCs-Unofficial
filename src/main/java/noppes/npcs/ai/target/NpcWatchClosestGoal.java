package noppes.npcs.ai.target;

import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * 1.12.2 {@code EntityAIWatchClosest} for living entities: now and then the NPC watches its target, or
 * (standing still, StandingState 0 or 2) the nearest living entity within {@code maxDistance}, for 3 to 6 s.
 */
public final class NpcWatchClosestGoal extends Goal {

    private final EntityCustomNpc npc;
    private final float maxDistance;
    private final float chance;
    @Nullable
    private LivingEntity closest;
    private int lookTime;

    public NpcWatchClosestGoal(EntityCustomNpc npc, float maxDistance, float chance) {
        this.npc = npc;
        this.maxDistance = maxDistance;
        this.chance = chance;
        setFlags(EnumSet.of(Goal.Flag.LOOK));
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canUse() {
        if (npc.getRandom().nextFloat() >= chance || npc.isInteracting()) {
            return false;
        }
        closest = npc.getTarget();
        if (closest == null) {
            int type = npc.ai.getStandingType();
            if (npc.isMoving() || type != 0 && type != 2) {
                return false;
            }
            double best = Double.MAX_VALUE;
            for (LivingEntity entity : npc.level().getEntitiesOfClass(LivingEntity.class,
                    npc.getBoundingBox().inflate(maxDistance, 3.0d, maxDistance), e -> e != npc)) {
                double d = entity.distanceToSqr(npc);
                if (d < best) {
                    best = d;
                    closest = entity;
                }
            }
        }
        return closest != null && npc.canSee(closest);
    }

    @Override
    public boolean canContinueToUse() {
        return closest != null && !npc.isInteracting() && !npc.isAttacking() && closest.isAlive() && npc.isAlive()
                && npc.isInRange(closest, maxDistance) && lookTime > 0;
    }

    @Override
    public void start() {
        lookTime = 60 + npc.getRandom().nextInt(60);
    }

    @Override
    public void stop() {
        closest = null;
    }

    @Override
    public void tick() {
        if (closest != null) {
            npc.getLookControl().setLookAt(closest.getX(), closest.getEyeY(), closest.getZ(), 10.0f, npc.getMaxHeadXRot());
        }
        --lookTime;
    }
}
