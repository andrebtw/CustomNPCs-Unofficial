package noppes.npcs.items;

import java.util.function.Consumer;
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
