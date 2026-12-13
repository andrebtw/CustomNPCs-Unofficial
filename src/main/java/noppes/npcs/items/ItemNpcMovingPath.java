package noppes.npcs.items;

import java.util.function.Consumer;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import noppes.npcs.registry.NpcComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import noppes.npcs.entity.EntityCustomNpc;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** The pather (1.12.2 {@code npcmovingpath}): edits the path of the NPC stored in its {@code pather_target}. */
public class ItemNpcMovingPath extends Item {

    public ItemNpcMovingPath(Properties properties) {
        super(properties);
    }

    /** 1.12.2 {@code register}: remembers the NPC, telling the player when the stack's target changed. */
    public static void register(EntityCustomNpc npc, ItemStack stack, ServerPlayer player) {
        PatherTarget now = new PatherTarget(npc.getUUID(), npc.level().dimension());
        if (now.equals(stack.get(NpcComponents.PATHER_TARGET.get()))) {
            return;
        }
        stack.set(NpcComponents.PATHER_TARGET.get(), now);
        player.sendSystemMessage(Component.translatable("message.pather.register", npc.display.getName(),
                stack.getHoverName()));
    }

    /** The registered NPC if it is loaded in its level and alive; the level may differ from the player's. */
    @Nullable
    public static EntityCustomNpc target(ItemStack stack, MinecraftServer server) {
        PatherTarget target = stack.get(NpcComponents.PATHER_TARGET.get());
        if (target == null) {
            return null;
        }
        ServerLevel level = server.getLevel(target.level());
        if (level == null) {
            return null;
        }
        return level.getEntity(target.npc()) instanceof EntityCustomNpc npc && npc.isAlive() ? npc : null;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player user = ctx.getPlayer();
        if (ctx.getHand() != InteractionHand.MAIN_HAND || user == null) {
            return InteractionResult.PASS;
        }
        if (!(user instanceof ServerPlayer player)) {
            return InteractionResult.SUCCESS;
        }
        if (!NpcItemRules.isGamemaster(player)) {
            player.sendSystemMessage(Component.translatable("availability.permission").withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }
        EntityCustomNpc npc = target(ctx.getItemInHand(), player.level().getServer());
        if (npc == null) {
            return InteractionResult.SUCCESS_SERVER;
        }
        BlockPos pos = ctx.getClickedPos();
        Component x = coordinate(pos.getX());
        Component y = coordinate(pos.getY());
        Component z = coordinate(pos.getZ());
        if (npc.ai.getMovingType() != 2) {
            npc.ai.setStartPos(pos);
            player.sendSystemMessage(Component.translatable("message.pather.home", x, y, z, npc.display.getName()));
            return InteractionResult.SUCCESS_SERVER;
        }
        List<int[]> path = npc.ai.getMovingPath();
        int[] last = path.isEmpty() ? null : path.get(path.size() - 1); // 1.12.2 read it before checking
        if (last != null && last[0] == pos.getX() && last[1] == pos.getY() && last[2] == pos.getZ()) {
            return InteractionResult.SUCCESS_SERVER;
        }
        path.add(new int[] {pos.getX(), pos.getY(), pos.getZ()});
        npc.ai.setMovingPath(path);
        player.sendSystemMessage(Component.translatable("message.pather.added", x, y, z, npc.display.getName()));
        if (last != null) {
            double dx = pos.getX() - last[0];
            double dy = pos.getY() - last[1];
            double dz = pos.getZ() - last[2];
            if (Math.sqrt(dx * dx + dy * dy + dz * dz) > NpcItemRules.NPC_NAV_RANGE) {
                player.sendSystemMessage(Component.translatable("message.pather.warn.added",
                        Component.literal(String.valueOf(NpcItemRules.NPC_NAV_RANGE)).withStyle(ChatFormatting.GOLD)));
            }
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    private static Component coordinate(int value) {
        return Component.literal(String.valueOf(value)).withStyle(ChatFormatting.GOLD);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.item.moving.path"));
        for (int i = 0; i <= 6; i++) {
            if (i == 1 || i == 2) {
                tooltip.accept(Component.translatable("info.item.moving.path." + i, Component.translatable("ai.movingpath")));
            } else {
                tooltip.accept(Component.translatable("info.item.moving.path." + i));
            }
        }
    }
}
