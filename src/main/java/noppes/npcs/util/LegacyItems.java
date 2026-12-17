package noppes.npcs.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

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
import net.minecraft.world.level.Level;
import noppes.npcs.CustomNpcs;
import noppes.npcs.items.ClonerSettings;
import noppes.npcs.items.PatherTarget;
import noppes.npcs.items.SoulstoneData;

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
            String position = slot instanceof NumericTag n ? "slot " + n.intValue() : "entry " + i;
            Optional<CompoundTag> fixed = fix(item, where + " " + position, dropped);
            if (fixed.isEmpty()) {
                list.remove(i);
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
    public static boolean isEmptyStack(CompoundTag item) {
        String id = item.getStringOr("id", "");
        return id.isEmpty() || id.equals("minecraft:air") || item.getByteOr("Count", (byte) 1) <= 0;
    }

    /** {@link #fix(CompoundTag, String, List)}, logging what does not convert. */
    public Optional<CompoundTag> fix(CompoundTag item) {
        List<String> notes = new ArrayList<>();
        Optional<CompoundTag> fixed = fix(item, "item", notes);
        notes.forEach(note -> CustomNpcs.LOGGER.warn("1.12.2 item: {}", note));
        return fixed;
    }

    /**
     * The item through the vanilla DataFixer, then {@link #upgradeTags}, checked against {@link ItemStack#CODEC}.
     * Empty when it does not load. A tag that does not convert stays in {@code custom_data} and is added to
     * {@code notes}; the stack is kept.
     *
     * <p>The fixer keeps a 1.12.2 mod item's {@code tag} verbatim under {@code components."minecraft:custom_data"} and
     * drops its {@code Damage} (it keeps one only for the vanilla items it knows are damageable), so the damage is
     * read from {@code item} before the fixer runs.
     */
    public Optional<CompoundTag> fix(CompoundTag item, String where, List<String> notes) {
        int legacyDamage = item.get("Damage") instanceof NumericTag n ? n.intValue() : 0;
        Tag fixed = DataFixers.getDataFixer()
                .update(References.ITEM_STACK, new Dynamic<>(NbtOps.INSTANCE, (Tag) item), LEGACY_DATA_VERSION, current)
                .getValue();
        if (!(fixed instanceof CompoundTag good)) {
            return Optional.empty();
        }
        CompoundTag converted = good.copy();
        List<String> found = new ArrayList<>();
        upgradeTags(converted, legacyDamage, where, found);
        if (loads(converted)) {
            notes.addAll(found);
            return Optional.of(converted);
        }
        if (loads(good)) {
            notes.add(where + ": the upgraded " + good.getStringOr("id", "?") + " does not load; its 1.12.2 tag is " + KEPT);
            return Optional.of(good);
        }
        return Optional.empty();
    }

    private boolean loads(CompoundTag item) {
        return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), item).isSuccess();
    }

    /**
     * The ending of a note about a stack that stays: its 1.12.2 tag is kept in {@code custom_data}. Every kept-stack
     * note must end with this, or {@link #describeNote} logs it as dropped.
     */
    private static final String KEPT = "kept in custom_data";

    /**
     * A note as a log line: a note about a stack that is kept ({@code kept in custom_data}) as it stands, any other
     * (an item or entry that was removed) as {@code dropped <note>}. The callers' lists mix both.
     */
    public static String describeNote(String note) {
        return note.endsWith(KEPT) ? note : "dropped " + note;
    }

    private static final String CUSTOM_DATA = "minecraft:custom_data";
    private static final String SOULSTONE_ITEM = "customnpcs:npcsoulstonefilled";
    private static final String CLONER_ITEM = "customnpcs:npcmobcloner";
    private static final String PATHER_ITEM = "customnpcs:npcmovingpath";
    private static final String MAILBOX_ITEM = "customnpcs:npcmailbox";

    /** {@link #upgradeTags(CompoundTag, int, String, List)} for an item with no 1.12.2 {@code Damage}. */
    public static void upgradeTags(CompoundTag fixed, String where, List<String> notes) {
        upgradeTags(fixed, 0, where, notes);
    }

    /**
     * Moves the 1.12.2 tag of a CustomNPCs item in {@code fixed} (an item after the DataFixer) out of
     * {@code components."minecraft:custom_data"} into its component: a filled soulstone ({@code Entity}, {@code Name},
     * {@code DisplayName}, {@code ExtraText}, marked data version 1343), a mob cloner ({@code Settings}, its
     * {@code EntityNBT} marked 1343), a pather ({@code NPCUUIDMost/Least} and {@code NPCDIM} -1/0/1; {@code NPCID} is
     * a 1.12.2 runtime id and dropped); a mailbox's {@code legacyDamage} 0..2 becomes its block-state {@code type}.
     * A tag that does not convert is left in {@code custom_data} and noted once in {@code notes}.
     */
    public static void upgradeTags(CompoundTag fixed, int legacyDamage, String where, List<String> notes) {
        String id = fixed.getStringOr("id", "");
        CompoundTag components = fixed.getCompound("components").orElse(null);
        CompoundTag custom = components == null ? null : components.getCompound(CUSTOM_DATA).orElse(null);
        switch (id) {
            case SOULSTONE_ITEM -> upgradeSoulstone(fixed, custom, where, notes);
            case CLONER_ITEM -> upgradeCloner(fixed, custom, where, notes);
            case PATHER_ITEM -> upgradePather(fixed, custom, where, notes);
            case MAILBOX_ITEM -> {
                if (legacyDamage >= 1 && legacyDamage <= 2) {
                    CompoundTag state = components(fixed).getCompound("minecraft:block_state").orElseGet(CompoundTag::new);
                    state.putString("type", Integer.toString(legacyDamage));
                    components(fixed).put("minecraft:block_state", state);
                }
            }
            default -> { }
        }
    }

    private static CompoundTag components(CompoundTag fixed) {
        CompoundTag components = fixed.getCompound("components").orElse(null);
        if (components == null) {
            components = new CompoundTag();
            fixed.put("components", components);
        }
        return components;
    }

    private static void note(List<String> notes, String where, String what) {
        notes.add(where + ": the 1.12.2 " + what + " tag does not convert; it is " + KEPT);
    }

    /** Stores {@code value} as the component and removes {@code keys} from the custom data (and it, once empty). */
    private static void moveToComponent(CompoundTag fixed, CompoundTag custom, String component, Tag value,
            String... keys) {
        for (String key : keys) {
            custom.remove(key);
        }
        CompoundTag components = components(fixed);
        components.put(component, value);
        if (custom.isEmpty()) {
            components.remove(CUSTOM_DATA);
        }
    }

    private static void upgradeSoulstone(CompoundTag fixed, CompoundTag custom, String where, List<String> notes) {
        if (custom == null) {
            return;
        }
        if (!custom.contains("Entity")) {
            // a filled stone with nothing in it: the stack and its keys stay as they are
            note(notes, where, "soulstone");
            return;
        }
        String[] keys = {"Entity", "Name", "DisplayName", "ExtraText", "DataVersion"};
        CompoundTag component = new CompoundTag();
        for (String key : keys) {
            if (custom.contains(key)) {
                component.put(key, custom.get(key));
            }
        }
        if (!component.contains("DataVersion")) {
            component.putInt("DataVersion", LEGACY_DATA_VERSION);
        }
        legacyTypeKey(custom).ifPresent(key -> component.putString("Name", key));
        if (SoulstoneData.CODEC.parse(NbtOps.INSTANCE, component).isError()) {
            note(notes, where, "soulstone");
            return;
        }
        moveToComponent(fixed, custom, "customnpcs:soulstone", component, keys);
    }

    /**
     * A 1.12.2 stone's {@code Name} is a 1.12.2 translation key such as {@code entity.Pig.name}, which 1.21 does not
     * translate: the description id of the entity type the stone's entity upgrades to, when that id resolves.
     */
    private static Optional<String> legacyTypeKey(CompoundTag custom) {
        String name = custom.getStringOr("Name", "");
        if (!name.startsWith("entity.") || !name.endsWith(".name") || !(custom.get("Entity") instanceof CompoundTag entity)) {
            return Optional.empty();
        }
        String id = entity.getStringOr("id", "");
        Optional<String> key = describe(id);
        if (key.isEmpty() && !id.isEmpty()) {
            // a 1.12.2 id such as "Pig": the fixer renames it
            Tag renamed = DataFixers.getDataFixer().update(References.ENTITY_NAME,
                    new Dynamic<>(NbtOps.INSTANCE, (Tag) net.minecraft.nbt.StringTag.valueOf(id)), LEGACY_DATA_VERSION,
                    SharedConstants.getCurrentVersion().dataVersion().version()).getValue();
            key = renamed.asString().flatMap(LegacyItems::describe);
        }
        return key;
    }

    private static Optional<String> describe(String id) {
        net.minecraft.resources.Identifier identifier = net.minecraft.resources.Identifier.tryParse(id);
        return identifier == null ? Optional.empty()
                : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(identifier)
                        .map(net.minecraft.world.entity.EntityType::getDescriptionId);
    }

    private static void upgradeCloner(CompoundTag fixed, CompoundTag custom, String where, List<String> notes) {
        if (custom == null || !custom.contains("Settings")) {
            return;
        }
        if (!(custom.get("Settings") instanceof CompoundTag settings)) {
            note(notes, where, "cloner");
            return;
        }
        CompoundTag component = settings.copy();
        if (component.contains("EntityNBT") && !component.contains("DataVersion")) {
            component.putInt("DataVersion", LEGACY_DATA_VERSION);
        }
        if (ClonerSettings.CODEC.parse(NbtOps.INSTANCE, component).isError()) {
            note(notes, where, "cloner");
            return;
        }
        moveToComponent(fixed, custom, "customnpcs:cloner_settings", component, "Settings");
    }

    private static void upgradePather(CompoundTag fixed, CompoundTag custom, String where, List<String> notes) {
        if (custom == null || !(custom.contains("NPCID") || custom.contains("NPCUUIDMost"))) {
            return;
        }
        if (!(custom.get("NPCUUIDMost") instanceof NumericTag most && custom.get("NPCUUIDLeast") instanceof NumericTag least)) {
            // 1.12.2 always writes the UUID pair with NPCID and NPCDIM, so a missing or malformed pair is damaged data
            note(notes, where, "pather");
            return;
        }
        // 1.12.2 dimension ids; an absent NPCDIM is the overworld, as 1.12.2 read it
        Tag dimension = custom.get("NPCDIM");
        var level = switch (dimension == null ? 0 : dimension instanceof NumericTag n ? n.intValue() : Integer.MIN_VALUE) {
            case -1 -> Level.NETHER;
            case 0 -> Level.OVERWORLD;
            case 1 -> Level.END;
            default -> null;
        };
        if (level == null) {
            note(notes, where, "pather");
            return;
        }
        Tag component = PatherTarget.CODEC.encodeStart(NbtOps.INSTANCE,
                new PatherTarget(new UUID(most.longValue(), least.longValue()), level)).result().orElse(null);
        if (component == null) {
            note(notes, where, "pather");
            return;
        }
        moveToComponent(fixed, custom, "customnpcs:pather_target", component, "NPCID", "NPCDIM", "NPCUUIDMost",
                "NPCUUIDLeast");
    }
}
