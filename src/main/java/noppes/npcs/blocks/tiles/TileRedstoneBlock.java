package noppes.npcs.blocks.tiles;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import noppes.npcs.registry.NpcBlocks;

/** Block entity of the redstone block. Its data and behaviour arrive in stage 2d-5; for now it only holds the type. */
public class TileRedstoneBlock extends BlockEntity {

    public TileRedstoneBlock(BlockPos pos, BlockState state) {
        super(NpcBlocks.REDSTONE_BE.get(), pos, state);
    }
}
