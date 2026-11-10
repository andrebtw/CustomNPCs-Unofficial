package noppes.npcs.ai.target;

import java.util.EnumSet;
import java.util.Iterator;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import javax.annotation.Nullable;
import noppes.npcs.ai.NpcLook;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * 1.12.2 {@code EntityAILook} (scripted forced rotation and animations not ported). StandingState 0 now and
 * then looks in a random direction; 1 holds body and head at {@code Orientation}; 2 watches the closest
 * player within 16; 3 turns its head at random within 54 degrees of the orientation; 4 holds the body and
 * lets the head follow the closest player. An interacting NPC looks at its closest partner within 12.
 */
public final class NpcLookGoal extends Goal {

    private final EntityCustomNpc npc;
    /** 1.12.2 starts StandingState 0 looks at 0.4 % a tick. */
    private final float chance;
    private int idle = 0;
    private double lookX;
    private double lookY;
    private double lookZ;
    private boolean rotateBody;

    public NpcLookGoal(EntityCustomNpc npc) {
        this(npc, 0.004f);
    }

    public NpcLookGoal(EntityCustomNpc npc, float chance) {
        this.npc = npc;
        this.chance = chance;
        setFlags(EnumSet.of(Goal.Flag.LOOK));
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canUse() {
        if (npc.isAttacking() || !npc.getNavigation().isDone() || !npc.isAlive() || npc.isKilled()) {
            return false;
        }
        if (!npc.isInteracting() && npc.ai.getStandingType() <= 0 && idle <= 0) {
            return npc.getRandom().nextFloat() < chance;
        }
        return true;
    }

    @Override
    public void start() {
        int type = npc.ai.getStandingType();
        rotateBody = type == 0 || type == 3;
        if (rotateBody) {
            double angle = NpcLook.randomAngle(type, npc.ai.getOrientation(), npc.getRandom().nextDouble());
            lookX = Math.cos(angle);
            lookZ = Math.sin(angle);
            idle = 20 + npc.getRandom().nextInt(20);
        }
    }

    @Override
    public void stop() {
        rotateBody = false;
        npc.setFixedBodyYaw(Float.NaN);
    }

    @Override
    public void tick() {
        int type = npc.ai.getStandingType();
        float orientation = npc.ai.getOrientation();
        Entity lookAt = null;
        if (npc.isInteracting()) {
            double closest = 12.0d;
            for (Iterator<LivingEntity> it = npc.interactingEntities.iterator(); it.hasNext(); ) {
                LivingEntity entity = it.next();
                double distance = entity.distanceTo(npc);
                if (distance < closest) {
                    closest = distance;
                    lookAt = entity;
                } else if (distance > 12.0d) {
                    it.remove();
                }
            }
        } else if (type == 2 || type == 4) {
            lookAt = nearestPlayer(16.0d);
        }
        if (lookAt != null) {
            double y = lookAt instanceof LivingEntity ? lookAt.getEyeY()
                    : (lookAt.getBoundingBox().minY + lookAt.getBoundingBox().maxY) / 2.0d;
            npc.getLookControl().setLookAt(lookAt.getX(), y, lookAt.getZ(), 10.0f, npc.getMaxHeadXRot());
            // 1.12.2 left the body free while looking at someone; the spec holds it for "eye rotation".
            if (type == 4) {
                holdBody(orientation);
            } else {
                npc.setFixedBodyYaw(Float.NaN);
            }
            return;
        }
        if (rotateBody) {
            if (idle == 0 && npc.getRandom().nextFloat() < 0.004f) {
                double angle = NpcLook.randomAngle(type, npc.ai.getOrientation(), npc.getRandom().nextDouble());
                lookX = Math.cos(angle);
                lookY = (npc.getRandom().nextFloat() - 0.5f) * 0.85f;
                lookZ = Math.sin(angle);
                idle = 20 + npc.getRandom().nextInt(20);
            } else if (lookX != 0.0d && lookY != 0.0d && lookZ != 0.0d) {
                lookTowards();
            }
            if (idle > 0) {
                --idle;
                lookTowards();
            }
        }
        if (type == 1 || type == 4) {
            holdBody(orientation);
            npc.yHeadRot = orientation;
        } else if (type == 3) {
            npc.setFixedBodyYaw(orientation);
            npc.yBodyRot = orientation;
        } else {
            npc.setFixedBodyYaw(Float.NaN);
        }
    }

    /** 1.12.2 {@code getClosestPlayerToEntity}: the closest non-spectator player within {@code range}. */
    @Nullable
    private Player nearestPlayer(double range) {
        Player best = null;
        double bestSq = range * range;
        for (Player player : npc.level().getEntitiesOfClass(Player.class, npc.getBoundingBox().inflate(range),
                p -> !p.isSpectator())) {
            double d = player.distanceToSqr(npc);
            if (d <= bestSq) {
                bestSq = d;
                best = player;
            }
        }
        return best;
    }

    private void holdBody(float orientation) {
        npc.setFixedBodyYaw(orientation);
        npc.yBodyRot = orientation;
        npc.setYRot(orientation);
    }

    private void lookTowards() {
        npc.getLookControl().setLookAt(npc.getX() + lookX, npc.getEyeY() + lookY, npc.getZ() + lookZ, 10.0f,
                npc.getMaxHeadXRot());
    }
}
