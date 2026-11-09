package noppes.npcs.ai.attack;

import noppes.npcs.entity.EntityCustomNpc;

/**
 * Tactic NONE, from 1.12.2 {@code EntityAINoTactic}: in melee always walks at the target and hits it; when
 * ranged it stops once in sight and range and shoots.
 */
public final class NoTacticGoal extends AbstractTacticGoal {

    public NoTacticGoal(EntityCustomNpc npc) {
        super(npc);
    }

    @Override
    public void tick() {
        super.tick();
        if (isFriend || npc.tickCount % (TICK_RATE * 2) != 0) {
            return;
        }
        canSeeToAttack = npc.canSee(target);
        if (isRanged()) {
            if (canSeeToAttack && distance <= range) {
                if (inMove) {
                    npc.getNavigation().stop();
                }
            } else {
                tryMoveToTarget();
            }
        } else {
            tryMoveToTarget();
        }
        tryToCauseDamage();
    }
}
