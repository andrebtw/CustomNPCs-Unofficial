package noppes.npcs.clone;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import noppes.npcs.CustomNpcs;

/**
 * Turns 1.12.2 clone data into what {@code EntityCustomNpc} loads. The port's load code already reads the 1.12.2
 * CustomNPCs keys and their older shapes (stage 2b), so what is left is: item compounds, upgraded by the vanilla
 * DataFixer from 1.12.2's data version; vanilla keys 1.21.11 cannot read; and the few CustomNPCs keys the port never
 * ports. Everything removed is reported. CustomNPCs keys of systems not ported yet (roles, jobs, lines, scripts...)
 * stay in the tag: the entity ignores them, and the clone file still holds them for a later stage.
 */
public final class LegacyCloneUpgrader {

    /** The data version of Minecraft 1.12.2. */
    public static final int LEGACY_DATA_VERSION = 1343;

    /**
     * Top-level keys removed from 1.12.2 data, with the reason. Vanilla keys are global-constraints ruling 2: the NPC's
     * gear, attributes and identity come from its own data, so nothing in them is upgraded.
     */
    private static final Map<String, String> DROPPED_KEYS;

    static {
        Map<String, String> keys = new LinkedHashMap<>();
        // Vanilla Entity / LivingEntity / Mob keys that 1.21.11 reads under another name or not at all.
        keys.put("Attributes", "1.12.2 attribute names; 1.21.11 reads \"attributes\", the NPC sets its own");
        keys.put("ActiveEffects", "1.12.2 numeric effect ids; 1.21.11 reads \"active_effects\"");
        keys.put("HandItems", "vanilla hand gear; the NPC's gear is Weapons");
        keys.put("ArmorItems", "vanilla armour gear; the NPC's gear is Armor");
        keys.put("HandDropChances", "1.21.11 reads \"drop_chances\"; NPC gear never drops");
        keys.put("ArmorDropChances", "1.21.11 reads \"drop_chances\"; NPC gear never drops");
        keys.put("UUIDMost", "old UUID form; a clone gets a new UUID");
        keys.put("UUIDLeast", "old UUID form; a clone gets a new UUID");
        keys.put("Dimension", "1.12.2 numeric dimension; 1.21.11 entities carry none");
        keys.put("FallDistance", "1.21.11 reads \"fall_distance\"");
        keys.put("Leashed", "1.21.11 reads \"leash\"");
        keys.put("Leash", "1.21.11 reads \"leash\"");
        keys.put("Passengers", "riders in the 1.12.2 entity format; the mounter is not ported");
        keys.put("ForgeData", "1.12.2 Forge data; NeoForge reads \"NeoForgeData\"");
        keys.put("ForgeCaps", "1.12.2 Forge capabilities");
        // CustomNPCs keys the port does not port.
        keys.put("ModRev", "1.12.2 NPC format revision; the port reads every 1.12.2 shape without it");
        keys.put("TotalTicksAlive", "not ported, stage 2b-3");
        keys.put("AWModItems", "Armourer's Workshop items, not ported, stage 2b-1");
        DROPPED_KEYS = Collections.unmodifiableMap(keys);
    }

    /** Slot lists whose entries are {@code {Slot, <item fields>}} (1.12.2 {@code NBTTags.nbtIItemStackMap}). */
    private static final List<String> SLOT_ITEM_LISTS = List.of("Weapons", "Armor");
    /** The drop list: {@code {Item: <item>, ...}}, or in old saves {@code {Slot, <item fields>}} with DropChance. */
    private static final String DROPS = "NpcInv";

    private LegacyCloneUpgrader() {}

    /** The upgraded tag and what was removed from it, one entry per key or item. */
    public record Result(CompoundTag tag, List<String> dropped) {}

    /** {@link #upgrade(CompoundTag, HolderLookup.Provider)}, logging each removed key or item once. */
    public static CompoundTag upgrade(CompoundTag legacy, String cloneName, HolderLookup.Provider registries) {
        Result result = upgrade(legacy, registries);
        result.dropped().forEach(what -> CustomNpcs.LOGGER.warn("Clone \"{}\": dropped {}", cloneName, what));
        return result.tag();
    }

    /** A new tag ready for {@code EntityType.create}; {@code legacy} is not changed. */
    public static Result upgrade(CompoundTag legacy, HolderLookup.Provider registries) {
        CompoundTag tag = legacy.copy();
        List<String> dropped = new ArrayList<>();
        DROPPED_KEYS.forEach((key, reason) -> {
            if (tag.contains(key)) {
                tag.remove(key);
                dropped.add("key " + key + " (" + reason + ")");
            }
        });
        ItemFixer fixer = new ItemFixer(registries);
        for (String key : SLOT_ITEM_LISTS) {
            tag.getList(key).ifPresent(list -> fixer.fixList(list, key, dropped));
        }
        tag.getList(DROPS).ifPresent(list -> fixer.fixList(list, DROPS, dropped));
        return new Result(tag, dropped);
    }

    /** Runs item compounds through the vanilla DataFixer and checks them against {@link ItemStack#CODEC}. */
    private static final class ItemFixer {
        private final HolderLookup.Provider registries;
        private final int current = SharedConstants.getCurrentVersion().dataVersion().version();

        ItemFixer(HolderLookup.Provider registries) {
            this.registries = registries;
        }

        /**
         * Fixes each entry's item: under {@code Item} when the entry has one, else the entry's own fields beside
         * {@code Slot}. An entry whose item is an empty 1.12.2 stack is removed silently; one whose {@code Item} is not
         * an item compound with an {@code id}, or whose item does not load, is removed and reported.
         */
        void fixList(ListTag list, String key, List<String> dropped) {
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
                    dropped.add("malformed " + key + " entry " + i);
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
                    String where = slot instanceof NumericTag n ? "slot " + n.intValue() : "entry " + i;
                    dropped.add("item " + item.getStringOr("id", "?") + " (" + key + " " + where + ", does not load)");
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

        /** 1.12.2 writes an empty stack as {@code minecraft:air} with count 0. */
        private static boolean isEmptyStack(CompoundTag item) {
            String id = item.getStringOr("id", "");
            return id.isEmpty() || id.equals("minecraft:air") || item.getByteOr("Count", (byte) 1) <= 0;
        }

        private Optional<CompoundTag> fix(CompoundTag item) {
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
}
