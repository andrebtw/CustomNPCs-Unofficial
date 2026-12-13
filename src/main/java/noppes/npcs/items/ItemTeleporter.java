package noppes.npcs.items;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** The teleporter (1.12.2 {@code npcteleporter}). Its swing teleport arrives later in stage 2d-5; for now it only has a tooltip. */
public class ItemTeleporter extends Item {

    public ItemTeleporter(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.item.teleporter"));
        tooltip.accept(Component.translatable("info.item.teleporter.0"));
    }
}
