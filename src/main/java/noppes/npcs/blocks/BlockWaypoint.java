package noppes.npcs.blocks;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import noppes.npcs.blocks.tiles.TileWaypoint;

/** The location quest block (1.12.2 {@code npcwaypoint}): marks a named place for LOCATION quest objectives. */
public class BlockWaypoint extends Block implements EntityBlock {

    public static final MapCodec<BlockWaypoint> CODEC = simpleCodec(BlockWaypoint::new);

    public BlockWaypoint(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TileWaypoint(pos, state);
    }
}
