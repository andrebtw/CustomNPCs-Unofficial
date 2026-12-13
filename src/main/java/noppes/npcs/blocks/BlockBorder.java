package noppes.npcs.blocks;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import noppes.npcs.blocks.tiles.TileBorder;

/** The border block (1.12.2 {@code npcborder}): unbreakable, keeps players without availability out. */
public class BlockBorder extends Block implements EntityBlock {

    public static final MapCodec<BlockBorder> CODEC = simpleCodec(BlockBorder::new);
    /** The 1.12.2 horizontal index of the placer's facing: 0 south, 1 west, 2 north, 3 east. */
    public static final IntegerProperty ROTATION = IntegerProperty.create("rotation", 0, 3);

    public BlockBorder(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ROTATION, 0));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ROTATION);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return ctx.getPlayer() == null ? defaultBlockState()
                : defaultBlockState().setValue(ROTATION, ctx.getHorizontalDirection().get2DDataValue());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TileBorder(pos, state);
    }
}
