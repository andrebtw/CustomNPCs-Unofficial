package noppes.npcs.ai.movement;

import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * 1.12.2 {@code EntityAIReturn} (with its BetaZavr give-up): walks the NPC back to its home point (or, after a
 * fight, to where the fight started), and back to its home dimension. In a fight it only steps in when the NPC
 * has been dragged more than {@code 2 x AggroRange} from the fight start, dropping the target.
 * Rulings (2c-1): the leash is measured from the fight start and the NPC walks back there while it has no
 * target (1.12.2 measured from the last return's end point and lost the walk to the lingering combat flag);
 * after 600 ticks the NPC is teleported to the point (1.12.2 only re-pathed and restarted the count).
 * Out of a fight, a standing NPC (MovingState 0) returns when off its home point, a wanderer (1) when outside
 * the WalkingRange box around home, a path NPC (2) when its current path point is beyond the navigation reach.
 * No return while the NPC shelters and its home is exposed ({@link NpcShelterGoal#blocksReturn}, 2c-3).
 */
public final class NpcReturnGoal extends Goal {

    public static final int MAX_TOTAL_TICKS = 600;

    private final EntityCustomNpc npc;
    private boolean wasAttacked = false;
    /** The target was dropped by this goal; it keeps walking while the combat flag lingers. */
    private boolean leashed = false;
    private int stuckTicks = 0;
    private int totalTicks = 0;
    private int stuckCount = 0;
    @Nullable
    private Vec3 endPos;
    @Nullable
    private Vec3 preAttackPos;

    public NpcReturnGoal(EntityCustomNpc npc) {
        this.npc = npc;
        setFlags(EnumSet.of(Goal.Flag.MOVE)); // 1.12.2 AiMutex.PASSIVE
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canUse() {
        if (npc.getOwner() != null || npc.isFollower() || npc.isPassenger() || !npc.ai.isReturnToStart() || npc.isKilled()
                || !npc.getNavigation().isDone() || npc.isInteracting() || npc.job().blocksReturnHome()) {
            return false;
        }
        if (NpcShelterGoal.blocksReturn(npc)) { // 1.12.2: no return to an exposed home while sheltering
            return false;
        }
        if (npc.ai.getOnAttack() == 1 && (npc.isOnFire() || npc.getTarget() != null)) { // panic
            totalTicks = 0;
            return false;
        }
        if (npc.isAttacking()) {
            if (!wasAttacked) {
                wasAttacked = true;
                preAttackPos = npc.position();
            }
            return isTooFar();
        }
        if (wasAttacked || !npc.isInHomeDimension()) {
            return true;
        }
        return switch (npc.ai.getMovingType()) {
            // the current path point is beyond the navigation reach
            case 2 -> npc.ai.distanceSqToPathPoint(npc.getX(), npc.getY(), npc.getZ())
                    >= (double) EntityCustomNpc.NAV_RANGE * EntityCustomNpc.NAV_RANGE;
            // outside the WalkingRange box around home, sideways only (1.12.2 isInRange with y -6666)
            case 1 -> {
                Vec3 home = npc.getHomePoint();
                int range = npc.ai.getWalkingRange();
                yield Math.abs(npc.getX() - home.x) > range || Math.abs(npc.getZ() - home.z) > range;
            }
            default -> !npc.isVeryNearAssignedPlace();
        };
    }

    @Override
    public boolean canContinueToUse() {
        boolean retreating = true;
        if (npc.ai.getOnAttack() == 2) {
            retreating = npc.position().distanceTo(npc.getHomePoint()) > npc.stats.getAggroRange();
        }
        return npc.getHealth() > 0.0f && !npc.isFollower() && !npc.isKilled()
                && (!npc.isAttacking() || leashed && npc.getTarget() == null)
                && !npc.isVeryNearAssignedPlace() && !npc.isInteracting() && !npc.isPassenger()
                && !npc.job().blocksReturnHome()
                && (!npc.getNavigation().isDone() || !wasAttacked || isTooFar())
                && totalTicks <= MAX_TOTAL_TICKS && retreating;
    }

    @Override
    public void start() {
        stuckTicks = 0;
        totalTicks = 0;
        stuckCount = 0;
        navigate(false);
    }

    /** 1.12.2 {@code resetTask}: the navigation path is left running. */
    @Override
    public void stop() {
        wasAttacked = false;
        leashed = false;
    }

    @Override
    public void tick() {
        if (!canContinueToUse()) {
            return; // 1.21 ticks running goals between its continue checks; 1.12.2 checked every tick
        }
        ++totalTicks;
        if (totalTicks > MAX_TOTAL_TICKS) { // before the approach, so nothing can hold off the give-up
            giveUp();
            return;
        }
        if (!wasAttacked && finishApproach()) {
            return;
        }
        PathNavigation navigation = npc.getNavigation();
        if (stuckTicks > 0) {
            --stuckTicks;
        } else if (navigation.isDone()) {
            ++stuckCount;
            stuckTicks = 10;
            if ((totalTicks <= 30 || !wasAttacked || !isTooFar()) && stuckCount <= 5) {
                navigate(stuckCount % 2 == 1);
            } else {
                tryBackHome(endPos == null ? npc.getHomePoint() : endPos);
            }
        } else {
            stuckCount = 0;
        }
    }

    /** The last 1.5 blocks: a straight approach that snaps onto the home point. */
    private boolean finishApproach() {
        if (!npc.isInHomeDimension()) {
            return false;
        }
        Vec3 home = npc.getHomePoint();
        if (Math.abs(home.y - npc.getY()) > 0.6d) {
            return false; // a straight walk cannot climb or drop to another level (1.12.2 bug): path there instead
        }
        double dx = home.x - npc.getX();
        double dz = home.z - npc.getZ();
        double distSq = dx * dx + dz * dz;
        if (distSq > 2.25d) {
            return false;
        }
        npc.getNavigation().stop();
        if (distSq < 0.0025d) {
            npc.teleportTo(home.x, npc.getY(), home.z);
        } else {
            npc.getMoveControl().setWantedPosition(home.x, npc.getY(), home.z, 1.0d);
        }
        return true;
    }

    /** Ruling 1: too far from where the fight started (or in another dimension). */
    private boolean isTooFar() {
        if (!npc.isInHomeDimension()) {
            return true;
        }
        if (preAttackPos == null) {
            return false;
        }
        int allowed = npc.stats.getAggroRange() * 2;
        if (npc.ai.getMovingType() == 1) {
            allowed += npc.ai.getWalkingRange();
        }
        return npc.position().distanceTo(preAttackPos) > allowed;
    }

    private void navigate(boolean towards) {
        endPos = wasAttacked && preAttackPos != null ? preAttackPos : npc.getHomePoint();
        Vec3 pos = endPos;
        double range = npc.position().distanceTo(pos);
        if (range > EntityCustomNpc.NAV_RANGE || towards) {
            int distance = (int) range;
            distance = distance > EntityCustomNpc.NAV_RANGE ? EntityCustomNpc.NAV_RANGE / 2 : distance / 2;
            if (distance > 2) {
                Vec3 towardsPos = DefaultRandomPos.getPosTowards(npc, distance, Math.min(distance / 2, 7), pos, Math.PI / 2.0d);
                if (towardsPos != null) {
                    pos = towardsPos;
                }
            }
        }
        tryBackHome(pos);
    }

    private void tryBackHome(Vec3 pos) {
        if (wasAttacked) {
            npc.dropTarget();
            leashed = true;
        }
        if (pos.equals(endPos) && npc.position().equals(pos)) {
            endPos = preAttackPos = pos = npc.getHomePoint();
        }
        PathNavigation navigation = npc.getNavigation();
        navigation.stop();
        if (!npc.isInHomeDimension()) {
            npc.teleportHome();
            return;
        }
        Path path = navigation.createPath(pos.x, pos.y, pos.z, 0);
        if (path == null && !npc.onGround() && !npc.isInLiquid()) {
            return; // ruling: in mid-air no path can be built yet; 1.12.2 teleported falling NPCs home
        }
        if (path == null || path.getNodeCount() == 1) {
            npc.teleportTo(pos.x, pos.y, pos.z);
        } else {
            navigation.moveTo(path, 2.0d);
        }
    }

    /** Ruling 2: after 600 ticks the NPC is put on the point it was walking to. */
    private void giveUp() {
        if (wasAttacked) {
            npc.dropTarget();
        }
        npc.getNavigation().stop();
        if (!npc.isInHomeDimension()) {
            npc.teleportHome();
            return;
        }
        Vec3 pos = endPos == null ? npc.getHomePoint() : endPos;
        npc.teleportTo(pos.x, pos.y, pos.z);
    }
}
