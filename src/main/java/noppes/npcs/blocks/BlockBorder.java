package noppes.npcs.blocks;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import noppes.npcs.registry.NpcBlocks;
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

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() || type != NpcBlocks.BORDER_BE.get() ? null
                : (BlockEntityTicker<T>) (BlockEntityTicker<TileBorder>) TileBorder::serverTick;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof TileBorder tile)) {
            return;
        }
        for (BlockPos candidate : searchOrder(pos)) {
            if (level.getBlockState(candidate).getBlock() instanceof BlockBorder
                    && level.getBlockEntity(candidate) instanceof TileBorder adjacent) {
                tile.copySettingsFrom(adjacent);
                if (placer instanceof ServerPlayer player) {
                    player.sendSystemMessage(Component.translatable("copy.settings.adjacent.block",
                            "\u00a77" + candidate.getX(), "\u00a77" + candidate.getY(), "\u00a77" + candidate.getZ()));
                }
                return;
            }
        }
    }

    /** The 1.12.2 search order: the six faces, then the ring around the block level with, above and below it. */
    static List<BlockPos> searchOrder(BlockPos pos) {
        List<BlockPos> order = new ArrayList<>();
        for (Direction face : Direction.values()) {
            order.add(pos.relative(face));
        }
        for (BlockPos level : new BlockPos[] {pos, pos.above(), pos.below()}) {
            if (!level.equals(pos)) {
                order.add(level.east());
                order.add(level.south());
                order.add(level.west());
                order.add(level.north());
            }
            order.add(level.north().west());
            order.add(level.south().east());
            order.add(level.south().west());
            order.add(level.north().east());
        }
        return order;
    }
}
