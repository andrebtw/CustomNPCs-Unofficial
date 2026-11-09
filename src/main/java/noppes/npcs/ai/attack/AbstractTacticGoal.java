package noppes.npcs.ai.attack;

import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.entity.data.DataInventory;
import noppes.npcs.entity.data.DataRanged;
import noppes.npcs.entity.projectile.ProjectileMath;

/**
 * Base of the attack tactics, from 1.12.2 {@code EntityAICustom}: melee, and ranged attacks while the NPC
 * has a projectile item and the target is beyond {@code DistanceToMelee}. The shots themselves are fired
 * by {@link #updateRanged()}, which the NPC calls every tick (1.12.2 {@code update()} from
 * {@code onLivingUpdate}). Animations and scripted events are not ported.
 */
public abstract class AbstractTacticGoal extends Goal {

    /** 1.12.2 EntityAITasks tick rate; the tactics act every {@code TICK_RATE * 2} ticks. */
    public static final int TICK_RATE = 3;

    protected final EntityCustomNpc npc;
    @Nullable
    protected LivingEntity target;

    public boolean hasAttack;
    /** 1.12.2 {@code startRangedAttack}: the tactic wants {@link #updateRanged()} to shoot. */
    public boolean startRangedAttack;
    protected boolean ranged;
    protected final RangedBurst burst = new RangedBurst();
    public boolean canSeeToAttack;
    public boolean inMove;
    public boolean isFriend;
    protected int tacticalRange;
    protected int meleeTick;
    public double distance = -1.0d;
    public double range;

    protected AbstractTacticGoal(EntityCustomNpc npc) {
        this.npc = npc;
        setFlags(EnumSet.of(Goal.Flag.MOVE)); // 1.12.2 AiMutex.PATHING
    }

    @Nullable
    public LivingEntity getTarget() {
        return target;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canUse() {
        distance = -1.0d;
        canSeeToAttack = false;
        hasAttack = false;
        return resolveTarget();
    }

    @Override
    public boolean canContinueToUse() {
        return npc.isAlive() && resolveTarget();
    }

    @Override
    public void stop() {
        canSeeToAttack = false;
        startRangedAttack = false;
    }

    /** 1.12.2 {@code setTarget()}: follows the NPC's target, or its commander's. */
    private boolean resolveTarget() {
        target = npc.getTarget();
        EntityCustomNpc commander = npc.aiOwnerNpc;
        if (commander != null && commander.isAlive()) {
            LivingEntity ownerTarget = commander.getTarget();
            if (ownerTarget != null && ownerTarget.equals(target)) {
                npc.setTarget(ownerTarget);
            }
            target = npc.getTarget();
        }
        if (target == null || !target.isAlive()) {
            startRangedAttack = false;
            return false;
        }
        isFriend = npc.isFriend(target);
        return true;
    }

    @Override
    public void tick() {
        if (target == null) {
            return;
        }
        npc.getLookControl().setLookAt(target, 30.0f, npc.getMaxHeadXRot());
        inMove = !npc.getNavigation().isDone();
        tacticalRange = npc.ai.getTacticalRadius();
        distance = Math.sqrt(npc.distanceToSqr(target.getX(), target.getBoundingBox().minY, target.getZ()));
        DataRanged r = npc.stats.ranged;
        ranged = !npc.inventory.getWeapon(DataInventory.PROJECTILE).isEmpty()
                && (r.getMeleeDistance() <= 0 || distance > r.getMeleeDistance());
        if (ranged) {
            burst.countDown();
            range = r.getRange();
            if (r.isPhysics()) { // ruling 4: 1.12.2 also capped shots without gravity
                double reach = ProjectileMath.maxBallisticRange(r.getPSpeed() / 10.0d, npc.getEyeHeight());
                if (reach > 0.0d && reach < range) {
                    range = reach;
                }
            }
        } else {
            meleeTick--;
            range = npc.stats.melee.getRange();
            double minRange = (npc.getBbWidth() + target.getBbWidth()) / 2.0d;
            if (minRange > range) {
                range = minRange;
            }
        }
    }

    /** Paths to the target, faster the further it is (1.12.2 speed curve). */
    protected void tryMoveToTarget() {
        double baseSpeed = npc.ai.isCanSprint() ? 1.5d : 1.3d;
        if (target.equals(npc.combat.priorityTarget)) {
            baseSpeed = npc.ai.isCanSprint() ? 1.6d : 1.4d;
        }
        double dist = npc.distanceTo(target);
        double speed = (0.75d / npc.stats.getAggroRange() * dist + 0.5d) * baseSpeed;
        if (speed < 1.3d) {
            speed = 1.3d;
        } else if (speed > baseSpeed) {
            speed = baseSpeed;
        }
        npc.getNavigation().moveTo(target, speed);
    }

    /**
     * 1.12.2: when ranged, starts or stops the shooting ({@code FireIndirect} 2 shoots without sight);
     * otherwise hits when in range, in sight and the delay is over.
     */
    protected void tryToCauseDamage() {
        if (isRanged()) {
            if (!burst.ready() || distance > range || (!canSeeToAttack && npc.stats.ranged.getFireIndirect() != 2)) {
                if (burst.rangedTick == 0 && !canSeeToAttack) {
                    burst.wait(5);
                }
                startRangedAttack = false;
                return;
            }
            startRangedAttack = true;
            return;
        }
        if (meleeTick > 0 || distance > range || !canSeeToAttack) {
            if (meleeTick == 0 && !canSeeToAttack) {
                meleeTick = 5;
            }
            return;
        }
        meleeTick = npc.stats.melee.getDelayRNG(npc.getRandom());
        npc.swing(InteractionHand.MAIN_HAND);
        npc.doHurtTarget((ServerLevel) npc.level(), target);
        attacked();
        hasAttack = true;
    }

    /** True when the NPC shoots instead of hitting (worked out each tick in {@link #tick()}). */
    public boolean isRanged() {
        return ranged;
    }

    /**
     * 1.12.2 {@code update()}, every tick while the AI runs: steps the burst while the attack is started
     * and fires when it says so ({@code FireIndirect} 1 lobs at less than half range, 2 when out of sight).
     */
    public void updateRanged() {
        // The NPC must still hold the target: HitAndRun clears it while running, and aiStep drops targets
        // that turn invisible (1.12.2 stopped the goal instead, so its update() had nothing to shoot at).
        if (!startRangedAttack || target == null || !target.isAlive() || !npc.isAlive() || target != npc.getTarget()) {
            startRangedAttack = false;
            return;
        }
        DataRanged r = npc.stats.ranged;
        if (burst.next(r.getBurstCount(), r.getFireRate(), () -> r.getDelayRNG(npc.getRandom()), TICK_RATE)) {
            boolean indirect = switch (r.getFireIndirect()) {
                case 1 -> distance < range / 2.0d;
                case 2 -> !npc.canSee(target);
                default -> false;
            };
            npc.performRangedAttack(target, indirect);
            attacked();
            npc.swing(InteractionHand.MAIN_HAND);
        }
        if (burst.cycleDone) {
            hasAttack = true;
        }
    }

    /** False while the tactic does not want the target goals to pick a new target. */
    public boolean canNewAttack() {
        return true;
    }

    /** Called after each attack. */
    public void attacked() {
    }

    /** Called when the NPC is about to take damage; true refuses it. */
    public boolean damaged() {
        return false;
    }
}
