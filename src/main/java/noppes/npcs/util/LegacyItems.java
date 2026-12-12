package noppes.npcs.util;

import java.util.List;
import java.util.Optional;

import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.ItemStack;

/** Runs 1.12.2 item compounds through the vanilla DataFixer and checks them against {@link ItemStack#CODEC}. */
public final class LegacyItems {

    /** The data version of Minecraft 1.12.2. */
    public static final int LEGACY_DATA_VERSION = 1343;

    private final HolderLookup.Provider registries;
    private final int current = SharedConstants.getCurrentVersion().dataVersion().version();

    public LegacyItems(HolderLookup.Provider registries) {
        this.registries = registries;
    }

    /**
     * Fixes each entry's item: under {@code Item} when the entry has one, else the entry's own fields beside
     * {@code Slot}. An entry whose item is an empty 1.12.2 stack is removed silently; one whose {@code Item} is not
     * an item compound with an {@code id}, or whose item does not load, is removed and reported.
     */
    public void fixList(ListTag list, String where, List<String> dropped) {
        for (int i = list.size() - 1; i >= 0; i--) {
            if (!(list.get(i) instanceof CompoundTag entry)) {
                continue;
            }
            boolean nested = entry.contains("Item");
            if (!nested && !entry.contains("id")) {
                continue;
            }
            if (nested && !(entry.get("Item") instanceof CompoundTag held && held.contains("id"))) {
                list.remove(i);
                dropped.add("malformed " + where + " entry " + i);
                continue;
            }
            CompoundTag item = nested ? entry.getCompoundOrEmpty("Item") : entry.copy();
            Tag slot = nested ? null : item.get("Slot");
            item.remove("Slot");
            if (isEmptyStack(item)) {
                list.remove(i);
                continue;
            }
            Optional<CompoundTag> fixed = fix(item);
            if (fixed.isEmpty()) {
                list.remove(i);
                String position = slot instanceof NumericTag n ? "slot " + n.intValue() : "entry " + i;
                dropped.add("item " + item.getStringOr("id", "?") + " (" + where + " " + position + ", does not load)");
            } else if (nested) {
                entry.put("Item", fixed.get());
            } else {
                CompoundTag replaced = fixed.get();
                if (slot != null) {
                    replaced.put("Slot", slot);
                }
                list.set(i, replaced);
            }
        }
    }

    /** Fixes {@code holder.NpcMiscInv[]} in place (the 1.12.2 {@code NpcMiscInventory.save} shape). */
    public void fixInventory(CompoundTag holder, String where, List<String> dropped) {
        if (holder.get("NpcMiscInv") instanceof ListTag list) {
            fixList(list, where, dropped);
        }
    }

    /** 1.12.2 writes an empty stack as {@code minecraft:air} with count 0. */
    private static boolean isEmptyStack(CompoundTag item) {
        String id = item.getStringOr("id", "");
        return id.isEmpty() || id.equals("minecraft:air") || item.getByteOr("Count", (byte) 1) <= 0;
    }

    public Optional<CompoundTag> fix(CompoundTag item) {
        Tag fixed = DataFixers.getDataFixer()
                .update(References.ITEM_STACK, new Dynamic<>(NbtOps.INSTANCE, (Tag) item), LEGACY_DATA_VERSION, current)
                .getValue();
        if (fixed instanceof CompoundTag good
                && ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), good).isSuccess()) {
            return Optional.of(good);
        }
        return Optional.empty();
    }
}
