package noppes.npcs.items;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import noppes.npcs.registry.NpcComponents;

/** The filled soulstone (1.12.2 {@code npcsoulstonefilled}): holds the entity in its {@code soulstone} component. */
public class ItemSoulstoneFilled extends Item {

    public ItemSoulstoneFilled(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        SoulstoneData data = stack.get(NpcComponents.SOULSTONE.get());
        if (data == null) {
            tooltip.accept(Component.literal("Error").withStyle(ChatFormatting.RED));
            return;
        }
        MutableComponent name = Component.translatable(data.name());
        if (data.displayName().isPresent()) {
            MutableComponent shown = Component.translatable(data.displayName().get()).withStyle(ChatFormatting.BLUE);
            if (flag.isAdvanced()) {
                shown.append(Component.literal(" (").withStyle(ChatFormatting.DARK_GRAY))
                        .append(name.withStyle(ChatFormatting.DARK_GRAY))
                        .append(Component.literal(")").withStyle(ChatFormatting.DARK_GRAY));
            }
            name = shown;
        }
        tooltip.accept(name.withStyle(style -> style.getColor() == null ? style.withColor(ChatFormatting.BLUE) : style));
        data.extraText().ifPresent(extra -> {
            MutableComponent text = Component.empty();
            for (String key : extra.split(",")) {
                text.append(Component.translatable(key));
            }
            tooltip.accept(text);
        });
    }
}
