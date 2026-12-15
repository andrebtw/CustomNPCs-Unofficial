package noppes.npcs.items;

import java.util.function.Consumer;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import noppes.npcs.registry.NpcItems;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** The teleporter (1.12.2 {@code npcteleporter}). A swing jumps to the block looked at; the dimension list (right-click) waits for stage 4. */
public class ItemTeleporter extends Item {

    public ItemTeleporter(Properties properties) {
        super(properties);
    }

    /** 1.12.2 trace length, in blocks. */
    public static final double RANGE = 80.0d;

    /** The swing of the main hand jumps and, as in 1.12.2, is then claimed (no swing animation). */
    @Override
    public boolean onEntitySwing(ItemStack stack, LivingEntity entity, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && entity instanceof ServerPlayer player) {
            if (!NpcItemRules.isGamemaster(player)) {
                player.sendSystemMessage(Component.translatable("availability.permission").withStyle(ChatFormatting.RED));
                return false;
            }
            jump(player);
            return true;
        }
        return false;
    }

    /**
     * A right-click is consumed so that it does not swing (a swing is a jump); the dimension list arrives in stage 4,
     * and 1.12.2 cancelled the right-click events of this item.
     */
    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        return InteractionResult.CONSUME;
    }

    /**
     * With the teleporter in the main hand a right-click on a block does not use the block (1.12.2 cancelled it): a
     * door that opened or a button that was pressed would make the client swing, and a swing jumps. Both sides.
     */
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() == InteractionHand.MAIN_HAND && event.getEntity().getMainHandItem().is(NpcItems.TELEPORTER.get())) {
            event.setUseBlock(TriState.FALSE);
        }
    }

    /** The teleporter never breaks blocks (1.12.2 cancelled {@code LeftClickBlock}). */
    @Override
    public boolean canDestroyBlock(ItemStack stack, BlockState state, Level level, BlockPos pos, LivingEntity entity) {
        return false;
    }

    /**
     * Teleports {@code player} to the centre of the first air block above the block they look at within
     * {@link #RANGE} blocks, {@code y + 1} (1.12.2). Nothing happens when nothing is hit (fluids stop the trace) or
     * the eye is inside another entity's box. True when the player was teleported.
     */
    public static boolean jump(ServerPlayer player) {
        ServerLevel level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(RANGE));
        var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        for (var other : level.getEntities(player, player.getBoundingBox().inflate(RANGE).inflate(1.0d))) {
            if (other.isPickable()) {
                AABB box = other.getBoundingBox().inflate(other.getPickRadius());
                if (box.contains(eye)) {
                    return false;
                }
            }
        }
        BlockPos pos = hit.getBlockPos();
        while (!level.getBlockState(pos).isAir() && pos.getY() < level.getMaxY()) {
            pos = pos.above();
        }
        return player.teleportTo(level, pos.getX() + 0.5d, pos.getY() + 1.0d, pos.getZ() + 0.5d, Set.of(),
                player.getYRot(), player.getXRot(), false);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.item.teleporter"));
        tooltip.accept(Component.translatable("info.item.teleporter.0"));
    }
}
