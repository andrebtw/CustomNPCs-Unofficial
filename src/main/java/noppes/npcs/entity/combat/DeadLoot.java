package noppes.npcs.entity.combat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Corpse loot (LootMode 2), 1.12.2 {@code DataInventory.deadLoot}/{@code deadLoots}: one shared container
 * when no player took part in the kill, else one per player. Saved with the NPC (user ruling; 1.12.2 kept
 * it in memory only) under {@code DeadLoot}.
 */
public final class DeadLoot {

    /** 1.12.2 limit: at most 54 stacks (a double chest). */
    public static final int MAX_STACKS = 54;

    @Nullable
    public SimpleContainer shared;
    public final Map<UUID, SimpleContainer> perPlayer = new LinkedHashMap<>();

    /** The shared loot if there is one (anyone may open it), else this player's own. */
    @Nullable
    public SimpleContainer containerFor(Player player) {
        return shared != null ? shared : perPlayer.get(player.getUUID());
    }

    /**
     * A container holding {@code stacks}: identical stacks merged (1.12.2 {@code mergeItemStacks}), at
     * most {@link #MAX_STACKS} of them, sized to whole rows of 9 (at least one).
     */
    public static SimpleContainer container(List<ItemStack> stacks) {
        List<ItemStack> merged = new ArrayList<>();
        for (ItemStack stack : stacks) {
            ItemStack rest = stack.copy();
            for (ItemStack existing : merged) {
                if (rest.isEmpty()) { break; }
                if (ItemStack.isSameItemSameComponents(existing, rest) && existing.getCount() < existing.getMaxStackSize()) {
                    int moved = Math.min(existing.getMaxStackSize() - existing.getCount(), rest.getCount());
                    existing.grow(moved);
                    rest.shrink(moved);
                }
            }
            if (!rest.isEmpty() && merged.size() < MAX_STACKS) {
                merged.add(rest);
            }
        }
        SimpleContainer container = new SimpleContainer(rowsFor(merged.size()) * 9);
        for (int i = 0; i < merged.size(); i++) {
            container.setItem(i, merged.get(i));
        }
        return container;
    }

    private static int rowsFor(int stacks) {
        return Math.clamp((stacks + 8) / 9, 1, 6);
    }

    public void save(ValueOutput out) {
        if (shared != null) {
            saveItems(out.childrenList("Shared"), shared);
        }
        ValueOutput.ValueOutputList players = out.childrenList("Players");
        for (Map.Entry<UUID, SimpleContainer> e : perPlayer.entrySet()) {
            ValueOutput entry = players.addChild();
            entry.store("UUID", UUIDUtil.CODEC, e.getKey());
            saveItems(entry.childrenList("Items"), e.getValue());
        }
    }

    public static DeadLoot load(ValueInput in) {
        DeadLoot loot = new DeadLoot();
        in.childrenList("Shared").ifPresent(list -> loot.shared = loadItems(list));
        in.childrenList("Players").ifPresent(list -> {
            for (ValueInput entry : list) {
                entry.read("UUID", UUIDUtil.CODEC).ifPresent(uuid ->
                        loot.perPlayer.put(uuid, entry.childrenList("Items").map(DeadLoot::loadItems).orElseGet(() -> container(List.of()))));
            }
        });
        return loot;
    }

    private static void saveItems(ValueOutput.ValueOutputList list, SimpleContainer container) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                ValueOutput entry = list.addChild();
                entry.putByte("Slot", (byte) i);
                entry.store(ItemStack.MAP_CODEC, stack);
            }
        }
    }

    private static SimpleContainer loadItems(ValueInput.ValueInputList list) {
        List<ItemStack> stacks = new ArrayList<>();
        for (ValueInput entry : list) {
            @SuppressWarnings("deprecation")
            var stack = entry.read(ItemStack.MAP_CODEC);
            stack.filter(s -> !s.isEmpty()).ifPresent(stacks::add);
        }
        return container(stacks);
    }
}
