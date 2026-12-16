package noppes.npcs.util;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import noppes.npcs.CustomNpcs;

/**
 * Item costs (transport and bank) paid from the 36 main inventory slots, never armour or offhand, matching by item
 * only (components ignored, ruling 6).
 */
public final class CostItems {

    /** The cost items already reported as not decoding, so each is logged once. */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private CostItems() {}

    /** How many of the item the main slots hold. */
    public static long count(Inventory inventory, Item item) {
        long have = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(item)) { have += stack.getCount(); }
        }
        return have;
    }

    /** How many of the main slots are empty. */
    public static int freeSlots(Inventory inventory) {
        int free = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            if (inventory.getItem(i).isEmpty()) { free++; }
        }
        return free;
    }

    /** Takes up to {@code amount} of the item from the main slots, first slot first. */
    public static void take(Inventory inventory, Item item, long amount) {
        long left = amount;
        for (int i = 0; i < Inventory.INVENTORY_SIZE && left > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(item)) {
                int taken = (int) Math.min(left, stack.getCount());
                stack.shrink(taken);
                left -= taken;
            }
        }
        inventory.setChanged();
    }

    /** True for a compound that stands for no item: empty, air, or a count of 0 or less (1.12.2 saved empty stacks). */
    public static boolean isNoItem(CompoundTag raw) {
        String id = raw.getStringOr("id", "");
        return raw.isEmpty() || id.isEmpty() || id.equals("minecraft:air") || id.equals("air")
                || (raw.contains("Count") && raw.getIntOr("Count", 0) <= 0)
                || (raw.contains("count") && raw.getIntOr("count", 0) <= 0);
    }

    /** Logs, once per owner and item id, that a cost item does not decode, so the cost is charged without it. */
    public static void warnUndecodable(String owner, CompoundTag raw) {
        String id = raw.getStringOr("id", "?");
        if (WARNED.add(owner + "|" + id)) {
            CustomNpcs.LOGGER.warn("The cost item {} of {} does not decode; that cost is not charged", id, owner);
        }
    }
}
