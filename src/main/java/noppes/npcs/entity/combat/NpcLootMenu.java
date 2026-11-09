package noppes.npcs.entity.combat;

import java.util.function.Predicate;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The vanilla chest menu over a corpse loot container, take-only (anything put in would be deleted on
 * respawn) and valid only while {@code valid} holds for the viewer.
 */
public final class NpcLootMenu extends ChestMenu {

    private final Predicate<Player> valid;

    public NpcLootMenu(int id, Inventory playerInventory, Container loot, Predicate<Player> valid) {
        super(menuType(loot.getContainerSize() / 9), id, playerInventory, loot, loot.getContainerSize() / 9);
        this.valid = valid;
        for (int i = 0; i < loot.getContainerSize(); i++) {
            Slot old = slots.get(i);
            Slot takeOnly = new Slot(loot, old.getContainerSlot(), old.x, old.y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }
            };
            takeOnly.index = old.index;
            slots.set(i, takeOnly);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return valid.test(player);
    }

    private static MenuType<ChestMenu> menuType(int rows) {
        return switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
    }
}
