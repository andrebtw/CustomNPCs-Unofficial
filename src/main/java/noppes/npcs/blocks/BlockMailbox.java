package noppes.npcs.blocks;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * The mailbox (1.12.2 {@code npcmailbox}): three looks ({@code type}), rotated to the placer. Its screen and renderer
 * arrive in stages 3 and 4; the block exists now so 1.12.2 mailboxes in imported data are kept.
 */
public class BlockMailbox extends Block {

    public static final MapCodec<BlockMailbox> CODEC = simpleCodec(BlockMailbox::new);
    /** The 1.12.2 horizontal index of the placer's facing: 0 south, 1 west, 2 north, 3 east. */
    public static final IntegerProperty ROTATION = IntegerProperty.create("rotation", 0, 3);
    public static final IntegerProperty TYPE = IntegerProperty.create("type", 0, 2);

    public BlockMailbox(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ROTATION, 0).setValue(TYPE, 0));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TYPE, ROTATION);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return ctx.getPlayer() == null ? defaultBlockState()
                : defaultBlockState().setValue(ROTATION, ctx.getHorizontalDirection().get2DDataValue());
    }
}
