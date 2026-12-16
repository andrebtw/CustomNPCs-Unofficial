package noppes.npcs.ai;

import net.minecraft.world.entity.ai.goal.Goal;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * Runs the NPC's job (1.12.2 {@code EntityAIJob}) with the job's flags. A job whose {@code aiContinueExecute} is false
 * runs once per start. Added by {@code rebuildGoals}, which runs again when the job changes.
 */
public class NpcJobGoal extends Goal {

    private final EntityCustomNpc npc;

    public NpcJobGoal(EntityCustomNpc npc) {
        this.npc = npc;
        setFlags(npc.job().goalFlags());
    }

    @Override
    public boolean canUse() {
        return !npc.isKilled() && npc.job().aiShouldExecute();
    }

    @Override
    public boolean canContinueToUse() {
        return !npc.isKilled() && npc.job().aiContinueExecute();
    }

    @Override
    public void start() {
        npc.job().aiStartExecuting();
    }

    @Override
    public void tick() {
        npc.job().aiUpdateTask();
    }

    @Override
    public void stop() {
        npc.job().stop();
    }

    /** 1.12.2 ran {@code updateTask} every tick. */
    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }
}
