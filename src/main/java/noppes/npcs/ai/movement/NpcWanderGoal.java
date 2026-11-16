package noppes.npcs.ai.movement;

import java.util.EnumSet;
import java.util.List;
import java.util.function.IntSupplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.faction.Faction;

/**
 * 1.12.2 {@code EntityAIWander} (MovingState 1): walks to random points inside {@code WalkingRange} of home
 * and, with {@code npcInteracting}, sometimes up to a nearby NPC; once within 3.5 blocks both count as
 * interacting. Not while riding, interacting, or idle for 100+ ticks (vanilla's idle counter, which 1.21
 * only advances for natural-spawn NPCs).
 * Rulings (2c-2): wander targets stay within {@code WalkingRange} of home (1.12.2 drew them from a square
 * up to ~40 % past it); a partner is refused when either faction hates the other (1.12.2's check compared
 * the other NPC's faction with itself), and killed bodies are never partners.
 */
public final class NpcWanderGoal extends Goal {

    private static final int TRIES = 10;
    /**
     * With MovingPause, 1 goal check in 120 starts a leg: 1.12.2's 1 in 80 per 3-tick check, as 1.21 checks
     * idle goals every 2 ticks. Keeps the 1.12.2 rest between legs (about 12 s).
     */
    public static final int PAUSE_ODDS = 120;

    private final EntityCustomNpc npc;
    /** 1.12.2 odds of looking for a partner: 1 in 6 with MovingPause, else 1 in 16. */
    private final IntSupplier meetOdds;
    @Nullable
    private EntityCustomNpc partner;
    private double x;
    private double y;
    private double z;

    public NpcWanderGoal(EntityCustomNpc npc) {
        this(npc, () -> npc.ai.isMovingPause() ? 6 : 16);
    }

    public NpcWanderGoal(EntityCustomNpc npc, IntSupplier meetOdds) {
        this.npc = npc;
        this.meetOdds = meetOdds;
        setFlags(EnumSet.of(Goal.Flag.MOVE)); // 1.12.2 AiMutex.PASSIVE
    }

    /** The NPC this one is walking up to; null when it just wanders. */
    @Nullable
    public EntityCustomNpc getPartner() {
        return partner;
    }

    /** 1.12.2 {@code NPCInteractSelector} plus the {@code getNearbyNPC} filter (ruling 6: both factions). */
    public static boolean canMeet(EntityCustomNpc npc, EntityCustomNpc other) {
        if (other == npc || !npc.isAlive() || npc.isKilled() || !other.isAlive() || other.isKilled()
                || !npc.ai.isStopAndInteract() || !other.ai.isStopAndInteract() || other.isAttacking()) {
            return false;
        }
        Faction mine = npc.getFaction();
        Faction theirs = other.getFaction();
        if (mine == null || theirs == null) {
            return true;
        }
        return !mine.isAggressiveToNpc(theirs.id, other.advanced.getAttackFactions())
                && !theirs.isAggressiveToNpc(mine.id, npc.advanced.getAttackFactions());
    }

    @Override
    public boolean canUse() {
        if (npc.getNoActionTime() >= 100 || !npc.getNavigation().isDone() || npc.isInteracting() || npc.isPassenger()
                || npc.ai.isMovingPause() && npc.getRandom().nextInt(PAUSE_ODDS) != 0) {
            return false;
        }
        partner = null;
        if (npc.ai.isNpcInteracting() && npc.getRandom().nextInt(meetOdds.getAsInt()) == 0) {
            partner = nearbyNpc();
        }
        if (partner != null) {
            x = Mth.floor(partner.getX());
            y = Mth.floor(partner.getY());
            z = Mth.floor(partner.getZ());
            partner.addInteract(npc);
            return true;
        }
        Vec3 target = target();
        if (target == null) {
            return false;
        }
        x = target.x;
        // 1.12.2 EntityAIWander: a flying NPC picks a random height above home, up to 0.75 x WalkingRange
        y = npc.ai.getMovementType() == 1
                ? flyingWanderY(npc.level(), target, npc.getStartXPos(), npc.getStartYPos(), npc.getStartZPos(),
                        npc.getBbHeight(), npc.getRandom().nextFloat(), npc.ai.getWalkingRange())
                : target.y;
        if (Double.isNaN(y)) { // flyer homed under a roof: this target is above it, try again on a later check
            return false;
        }
        z = target.z;
        return true;
    }

    /** The height a flying NPC wanders to: {@code roll} (0..1) of 0.75 x WalkingRange above home. */
    static double flyingY(double homeY, float roll, int walkingRange) {
        return homeY + roll * 0.75 * walkingRange;
    }

    /**
     * The height a flying NPC walks to for {@code target}: {@link #flyingY} kept below any roof over the target's
     * column, or NaN (refused) when it would put the flyer's head into or above the first block over its own home
     * column (a flyer homed under a roof, awning or tree never wanders above it; a wall column is solid up to the
     * roof, so a target on top of it is refused this way). A home with nothing above refuses nothing.
     */
    public static double flyingWanderY(Level level, Vec3 target, double homeX, double homeY, double homeZ, float height,
            float roll, int walkingRange) {
        double wantedY = flyingY(homeY, roll, walkingRange);
        double y = capBelowRoof(level, target.x, target.y, target.z, height, homeY, wantedY);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(homeX), Mth.floor(homeY), Mth.floor(homeZ));
        int roofY = roofAbove(level, pos, Mth.floor(Math.max(wantedY, y) + height));
        return roofY != Integer.MIN_VALUE && y + height > roofY + 1.0e-6 ? Double.NaN : y;
    }

    /** The first collision cell above the ground in {@code pos}'s column (from its Y up to {@code top}), else MIN_VALUE. */
    private static int roofAbove(Level level, BlockPos.MutableBlockPos pos, int top) {
        int by = pos.getY();
        while (by <= top && hasCollision(level, pos.setY(by))) {
            by++;
        }
        for (; by <= top; by++) {
            if (hasCollision(level, pos.setY(by))) {
                return by;
            }
        }
        return Integer.MIN_VALUE;
    }

    /**
     * Review fix (player-friendly, 1.12.2 had no cap): a flying wander height stays below the first block with a
     * collision shape above the ground of the target's column, so a flyer in a room does not path out and over
     * the roof, even when the random target itself lies above that roof. Scans the column from the NPC's home
     * height: cells with a collision shape (ground, a hill) are skipped up to {@code wantedY + height}; the first
     * empty cell is the floor, and the first solid cell above it is the roof. A column solid up to there keeps
     * {@code targetY} (the navigation accepted that point). Never lower than the floor.
     */
    public static double capBelowRoof(Level level, double x, double targetY, double z, float height, double homeY,
            double wantedY) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(homeY), Mth.floor(z));
        int top = Mth.floor(wantedY + height);
        int by = pos.getY();
        while (by <= top && hasCollision(level, pos.setY(by))) {
            by++;
        }
        if (by > top) {
            return targetY;
        }
        double floorY = by;
        for (; by <= top; by++) {
            if (hasCollision(level, pos.setY(by))) {
                return Math.max(floorY, Math.min(wantedY, by - height));
            }
        }
        return Math.max(floorY, wantedY);
    }

    private static boolean hasCollision(Level level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** 1.12.2 {@code getNearbyNPC}: a random NPC it may meet, within WalkingRange (7 up and down at most). */
    @Nullable
    private EntityCustomNpc nearbyNpc() {
        int range = npc.ai.getWalkingRange();
        List<EntityCustomNpc> list = npc.level().getEntitiesOfClass(EntityCustomNpc.class,
                npc.getBoundingBox().inflate(range, Math.min(range, 7), range), other -> canMeet(npc, other));
        return list.isEmpty() ? null : list.get(npc.getRandom().nextInt(list.size()));
    }

    /** 1.12.2 {@code getVec}, with ruling 1: only points within WalkingRange of home are kept. */
    @Nullable
    private Vec3 target() {
        int walkingRange = npc.ai.getWalkingRange();
        if (walkingRange <= 0) {
            return DefaultRandomPos.getPos(npc, EntityCustomNpc.NAV_RANGE, 7);
        }
        Vec3 home = npc.getHomePoint();
        int distance = (int) npc.position().distanceTo(home);
        int range = Math.min(walkingRange - distance, EntityCustomNpc.NAV_RANGE);
        if (range < 3) { // near the edge: a short step that stays in range, else home itself
            int step = Math.min(Math.min(distance, walkingRange), EntityCustomNpc.NAV_RANGE);
            for (int i = 0; i < TRIES; i++) {
                Vec3 vec = DefaultRandomPos.getPos(npc, step, step);
                if (vec != null && (int) vec.distanceTo(home) <= walkingRange) {
                    return vec;
                }
            }
            return home;
        }
        double maxSq = (double) walkingRange * walkingRange;
        for (int i = 0; i < TRIES; i++) {
            Vec3 vec = DefaultRandomPos.getPos(npc, range, Math.min(range, 7));
            if (vec != null && vec.distanceToSqr(home) <= maxSq) {
                return vec;
            }
        }
        return null;
    }

    @Override
    public void start() {
        npc.getNavigation().moveTo(x, y, z, 0, 1.0d); // accuracy 0: the point itself, as 1.12.2 tryMoveToXYZ
    }

    @Override
    public boolean canContinueToUse() {
        return (partner == null || canMeet(npc, partner) && !npc.isInRange(partner, npc.getBbWidth()))
                && !npc.getNavigation().isDone() && npc.isAlive() && !npc.isInteracting();
    }

    @Override
    public void tick() {
        if (partner != null) {
            partner.getNavigation().stop(); // 1.12.2 updateTask: the partner waits
        }
    }

    @Override
    public void stop() {
        if (partner != null && canMeet(npc, partner) && npc.isInRange(partner, 3.5d)) {
            npc.addInteract(partner);
            partner.addInteract(npc);
        }
        partner = null;
    }
}
