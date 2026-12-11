package noppes.npcs.clone;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import noppes.npcs.CustomNpcs;
import noppes.npcs.util.LegacyItems;

/**
 * Turns 1.12.2 clone data into what {@code EntityCustomNpc} loads. The port's load code already reads the 1.12.2
 * CustomNPCs keys and their older shapes (stage 2b), so what is left is: item compounds, upgraded by the vanilla
 * DataFixer from 1.12.2's data version; vanilla keys 1.21.11 cannot read; and the few CustomNPCs keys the port never
 * ports. Everything removed is reported. CustomNPCs keys of systems not ported yet (roles, jobs, lines, scripts...)
 * stay in the tag: the entity ignores them, and the clone file still holds them for a later stage.
 */
public final class LegacyCloneUpgrader {

    /** The data version of Minecraft 1.12.2. */
    public static final int LEGACY_DATA_VERSION = LegacyItems.LEGACY_DATA_VERSION;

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
        LegacyItems fixer = new LegacyItems(registries);
        for (String key : SLOT_ITEM_LISTS) {
            tag.getList(key).ifPresent(list -> fixer.fixList(list, key, dropped));
        }
        tag.getList(DROPS).ifPresent(list -> fixer.fixList(list, DROPS, dropped));
        return new Result(tag, dropped);
    }
}
