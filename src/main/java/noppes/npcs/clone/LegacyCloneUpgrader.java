package noppes.npcs.clone;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import noppes.npcs.CustomNpcs;
import noppes.npcs.util.LegacyItems;

/**
 * Turns 1.12.2 clone data into what {@code EntityCustomNpc} loads. The port's load code already reads the 1.12.2
 * CustomNPCs keys and their older shapes (stage 2b), so what is left is: item compounds, upgraded by the vanilla
 * DataFixer from 1.12.2's data version; vanilla keys 1.21.11 cannot read; and the few CustomNPCs keys the port never
 * ports. Everything removed is reported. CustomNPCs keys of systems not ported yet (roles, lines, scripts...) stay in
 * the tag: the entity ignores them, and the clone file still holds them for a later stage. Jobs are read (stage 2d-6):
 * their item stacks are upgraded here ({@code igJobInventory}, {@code JobHolding}) and their stored entities marked as
 * 1.12.2 data ({@code DataVersion} 1343) for the upgrade when they spawn; nothing else in the job keys changes.
 */
public final class LegacyCloneUpgrader {

    /** The data version of Minecraft 1.12.2. */
    public static final int LEGACY_DATA_VERSION = LegacyItems.LEGACY_DATA_VERSION;
    private static final String DATA_VERSION = "DataVersion";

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
    /** The item giver's items: a 1.12.2 {@code NpcMiscInventory} ({@code {NpcMiscInv: [{Slot, <item>}], NpcMiscInvSize}}). */
    private static final String ITEM_GIVER_ITEMS = "igJobInventory";
    /** The farmer's held item: one item compound. */
    private static final String FARMER_HOLDING = "JobHolding";
    /** Spawner settings (current form) whose {@code DataEntitys} list holds the entries. */
    private static final List<String> SPAWNER_SETTINGS = List.of("SettingWhenAlive", "SettingWhenDead");
    /** Spawner entry lists of the older 1.12.2 form. */
    private static final List<String> SPAWNER_OLD_LISTS = List.of("DataEntitysWhenAlive", "DataEntitysWhenDead");

    private LegacyCloneUpgrader() {}

    /** The upgraded tag and what was removed from it, one entry per key or item. */
    public record Result(CompoundTag tag, List<String> dropped) {}

    /** {@link #upgrade(CompoundTag, HolderLookup.Provider)}, logging each removed key or item once. */
    public static CompoundTag upgrade(CompoundTag legacy, String cloneName, HolderLookup.Provider registries) {
        Result result = upgrade(legacy, registries);
        result.dropped().forEach(what -> CustomNpcs.LOGGER.warn("Clone \"{}\": {}", cloneName, LegacyItems.describeNote(what)));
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
        tag.getCompound(ITEM_GIVER_ITEMS).ifPresent(inventory -> fixer.fixInventory(inventory, ITEM_GIVER_ITEMS, dropped));
        tag.getCompound(FARMER_HOLDING).ifPresent(item -> {
            if (LegacyItems.isEmptyStack(item)) {
                tag.remove(FARMER_HOLDING);
                return;
            }
            Optional<CompoundTag> fixed = fixer.fix(item, FARMER_HOLDING, dropped);
            if (fixed.isPresent()) {
                tag.put(FARMER_HOLDING, fixed.get());
            } else {
                tag.remove(FARMER_HOLDING);
                dropped.add("item " + item.getStringOr("id", "?") + " (" + FARMER_HOLDING + ", does not load)");
            }
        });
        markSpawnerEntities(tag);
        return new Result(tag, dropped);
    }

    /**
     * Marks the spawner's entity entries (an entity compound each; 1.12.2 {@code JobSpawnerNbtData}) with
     * {@code DataVersion} 1343, so the spawn upgrades them from 1.12.2. Clone entries ({@code {tab, name}}) and entries
     * that already carry a version are left alone.
     */
    private static void markSpawnerEntities(CompoundTag tag) {
        for (String key : SPAWNER_SETTINGS) {
            tag.getCompound(key).flatMap(setting -> setting.getList("DataEntitys")).ifPresent(LegacyCloneUpgrader::markEntities);
        }
        for (String key : SPAWNER_OLD_LISTS) {
            tag.getList(key).ifPresent(LegacyCloneUpgrader::markEntities);
        }
        for (int i = 1; i < 7; i++) { // 1.12.2 SpawnerNBT1..6, the oldest form
            tag.getCompound("SpawnerNBT" + i).ifPresent(LegacyCloneUpgrader::markEntity);
        }
    }

    private static void markEntities(ListTag list) {
        for (Tag entry : list) {
            if (entry instanceof CompoundTag entity) {
                markEntity(entity);
            }
        }
    }

    private static void markEntity(CompoundTag entry) {
        boolean clone = entry.get("tab") instanceof IntTag && entry.get("name") instanceof StringTag;
        if (!clone && !entry.contains(DATA_VERSION)) {
            entry.putInt(DATA_VERSION, LEGACY_DATA_VERSION);
        }
    }
}
