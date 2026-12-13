package noppes.npcs.items;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** The mounter (1.12.2 {@code npcmounter}). Mounting arrives in stage 4; for now it only has a tooltip. */
public class ItemMounter extends Item {

    public ItemMounter(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.item.mounter"));
        tooltip.accept(Component.translatable("info.item.mounter.0"));
    }
}
