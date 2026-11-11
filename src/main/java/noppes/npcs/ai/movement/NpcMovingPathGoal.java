package noppes.npcs.ai.movement;

import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * 1.12.2 {@code EntityAIMovingPath} (MovingState 2): walks the {@code MovingPathNew} points, looping
 * ({@code MovingPatern} 0) or back and forth (1), with up to {@link #MAX_RETRIES} retries per point.
 * Rulings (2c-2): a point counts as reached within √3 of its block centre (1.12.2 measured to the
 * corner); {@link #stop()} steps {@code MovingPos} back whenever the point was neither reached nor given
 * up, so the NPC resumes it after any interruption (1.12.2 only did so for a fight or an interaction);
 * riding NPCs do not walk their path.
 */
public final class NpcMovingPathGoal extends Goal {

    public static final int MAX_RETRIES = 3;
    /**
     * With MovingPause, 1 goal check in 60 starts the next leg: 1.12.2's 1 in 40 per 3-tick check, as 1.21
     * checks idle goals every 2 ticks. Keeps the 1.12.2 wait at each point (about 6 s).
     */
    public static final int PAUSE_ODDS = 60;

    private final EntityCustomNpc npc;
    private int x;
    private int y;
    private int z;
    private int retries;
    /** The point was reached or given up; otherwise {@link #stop()} steps MovingPos back. */
    private boolean done;

    public NpcMovingPathGoal(EntityCustomNpc npc) {
        this.npc = npc;
        setFlags(EnumSet.of(Goal.Flag.MOVE)); // 1.12.2 AiMutex.PASSIVE
    }

    /** A fight (unless OnAttack 3, "do nothing") or an interaction holds the walk. */
    private boolean held() {
        return npc.isAttacking() && npc.ai.getOnAttack() != 3 || npc.isInteracting() || npc.isPassenger();
    }

    /**
     * A ground NPC in mid-air cannot build a path yet; 1.12.2 spent its retries while it fell and skipped
     * the point. Flying NPCs (MovementType 1) arrive in 2c-4.
     */
    private boolean standing() {
        return npc.onGround() || npc.isInLiquid() || npc.ai.getMovementType() != 0;
    }

    @Override
    public boolean canUse() {
        if (held() || !standing() || npc.ai.isMovingPause() && npc.getRandom().nextInt(PAUSE_ODDS) != 0
                || !npc.getNavigation().isDone() || npc.ai.getMovingPathSize() < 2) {
            return false;
        }
        npc.ai.incrementMovingPath();
        int[] point = npc.ai.getCurrentMovingPath();
        x = point[0];
        y = point[1];
        z = point[2];
        retries = 0;
        done = false;
        return true;
    }

    @Override
    public void start() {
        // Accuracy 0: to the block itself, as 1.12.2 tryMoveToXYZ (vanilla's default stops a block short).
        npc.getNavigation().moveTo(x + 0.5d, y, z + 0.5d, 0, 1.0d);
    }

    @Override
    public boolean canContinueToUse() {
        if (held()) {
            return false;
        }
        if (!npc.getNavigation().isDone()) {
            return true;
        }
        if (npc.ai.distanceSqToPathPoint(npc.getX(), npc.getY(), npc.getZ()) < 3.0d) {
            done = true;
            return false;
        }
        if (retries++ < MAX_RETRIES) {
            start();
            return true;
        }
        done = true; // given up: the next start goes on to the following point
        return false;
    }

    @Override
    public void stop() {
        if (!done) {
            npc.ai.decreaseMovingPath();
            done = true;
        }
    }
}
