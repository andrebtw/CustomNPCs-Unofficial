package noppes.npcs.blocks;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import noppes.npcs.blocks.tiles.TileRedstoneBlock;
import noppes.npcs.registry.NpcBlocks;

/** The NPC redstone block (1.12.2 {@code npcredstoneblock}): strong and weak power 15 while {@code active}. */
public class BlockNpcRedstone extends Block implements EntityBlock {

    public static final MapCodec<BlockNpcRedstone> CODEC = simpleCodec(BlockNpcRedstone::new);
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    public BlockNpcRedstone(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ACTIVE, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVE);
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(ACTIVE) ? 15 : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(ACTIVE) ? 15 : 0;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TileRedstoneBlock(pos, state);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() || type != NpcBlocks.REDSTONE_BE.get() ? null
                : (BlockEntityTicker<T>) (BlockEntityTicker<TileRedstoneBlock>) TileRedstoneBlock::serverTick;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        updateNeighboursAround(level, pos, this);
    }

    /**
     * Tells the block, its neighbours and the blocks around each neighbour that its power changed: it powers its
     * neighbours strongly, so a solid block beside it passes the power on to the blocks behind it (1.12.2
     * {@code onBlockAdded} did the same).
     */
    public static void updateNeighboursAround(Level level, BlockPos pos, Block block) {
        level.updateNeighborsAt(pos, block, null);
        for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.values()) {
            level.updateNeighborsAt(pos.relative(direction), block, null);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        updateNeighboursAround(level, pos, this);
    }
}
