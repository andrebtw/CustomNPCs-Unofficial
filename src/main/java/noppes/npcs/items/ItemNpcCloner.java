package noppes.npcs.items;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import noppes.npcs.registry.NpcComponents;

/** The mob cloner (1.12.2 {@code npcmobcloner}): summons the clone stored in its {@code cloner_settings}. */
public class ItemNpcCloner extends Item {

    public ItemNpcCloner(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.item.cloner"));
        ClonerSettings settings = stack.get(NpcComponents.CLONER_SETTINGS.get());
        if (settings == null) {
            tooltip.accept(Component.translatable("info.item.cloner.empty.0"));
            tooltip.accept(Component.translatable("info.item.cloner.empty.1"));
        } else {
            tooltip.accept(Component.translatable("info.item.cloner.set.0", settings.name()));
            tooltip.accept(Component.translatable("info.item.cloner.set.1"));
        }
    }
}
