package noppes.npcs.items;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** The scripter (1.12.2 {@code npcscripter}). Its editor arrives in stage 5; for now it only has a tooltip. */
public class ItemNpcScripter extends Item {

    public ItemNpcScripter(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.item.scripter"));
        tooltip.accept(Component.translatable("info.item.scripter.0"));
    }
}
