package noppes.npcs.ai.movement;

import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * 1.12.2 {@code EntityAIWaterNav}: a ground NPC in water or lava jumps (floats) when it can swim
 * ({@code CanSwim}) or when it is pressed against a wall, so a non-swimmer can still climb out; otherwise it
 * sinks. The navigation may always plan through water, as in 1.12.2.
 */
public final class NpcWaterNavGoal extends Goal {

    private final EntityCustomNpc npc;

    public NpcWaterNavGoal(EntityCustomNpc npc) {
        this.npc = npc;
        setFlags(EnumSet.of(Goal.Flag.JUMP));
        npc.getOwnNavigation().setCanFloat(true); // not a steered mount's
    }

    @Override
    public boolean canUse() {
        return (npc.isInWater() || npc.isInLava()) && (npc.ai.canSwim() || npc.horizontalCollision);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (npc.getRandom().nextFloat() < 0.8f) {
            npc.getJumpControl().jump();
        }
    }
}
