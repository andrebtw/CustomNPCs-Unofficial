package noppes.npcs.ai.control;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.level.Level;

/**
 * Flying navigation for NPCs. Vanilla wants a block to stand on at a random target, so the random position
 * search never finds one for a flyer; 1.12.2 had no such test, so any non-solid block is a stable destination.
 */
public class NpcFlyingNavigation extends FlyingPathNavigation {

    public NpcFlyingNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    public boolean isStableDestination(BlockPos pos) {
        return !level.getBlockState(pos).isSolidRender();
    }
}
