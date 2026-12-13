package noppes.npcs.blocks.tiles;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import noppes.npcs.registry.NpcBlocks;

/** Block entity of the location quest block. Its data and behaviour arrive in stage 2d-5; for now it only holds the type. */
public class TileWaypoint extends BlockEntity {

    public TileWaypoint(BlockPos pos, BlockState state) {
        super(NpcBlocks.WAYPOINT_BE.get(), pos, state);
    }
}
