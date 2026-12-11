package noppes.npcs.quest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import noppes.npcs.clone.LegacyCloneUpgrader;
import noppes.npcs.util.LegacyItems;

/**
 * Upgrades the items in 1.12.2 dialog and quest files through the vanilla DataFixer ({@link LegacyItems}). The item
 * paths are those the 1.12.2 save code writes:
 * <ul>
 * <li>{@code Availability.save} (dialog root, option dialogs, quest reward drops): {@code NpcMiscInv[]}, entries
 * {@code {Slot:int, <item>}} ({@code NBTTags.nbtItemStackList});</li>
 * <li>{@code PlayerMail.save} ({@code DialogMail}, {@code QuestMail}): {@code MailItems[]}, entries
 * {@code {Slot:byte, <item>}};</li>
 * <li>{@code DropSet.save} (quest {@code Rewards[]}): {@code Item}, plus its own {@code Availability};</li>
 * <li>the older quest reward inventory {@code Rewards{NpcMiscInv[]}} and item objectives {@code Items{NpcMiscInv[]}}
 * ({@code Type 0});</li>
 * <li>{@code QuestObjective.getNBT}: {@code Tasks[].Item}.</li>
 * </ul>
 * An item that does not load is removed and reported; an objective keeps its other data without the item.
 * The quest's {@code CompleterNpc} entity data is not upgraded: it is only read by the NPC turn-in (stage 3/4).
 */
public final class StoryUpgrader {

    private StoryUpgrader() {}

    /** A new upgraded dialog compound and what was removed from it; {@code legacy} is not changed. */
    public static LegacyCloneUpgrader.Result upgradeDialog(CompoundTag legacy, HolderLookup.Provider registries) {
        CompoundTag tag = legacy.copy();
        List<String> dropped = new ArrayList<>();
        LegacyItems fixer = new LegacyItems(registries);
        fixAvailability(fixer, tag, "", dropped);
        fixMail(fixer, tag, "DialogMail", dropped);
        ListTag options = tag.getListOrEmpty("Options");
        for (int i = 0; i < options.size(); i++) {
            if (!(options.get(i) instanceof CompoundTag entry)) {
                continue;
            }
            String slot = "Options[" + entry.getIntOr("OptionSlot", i) + "].Option";
            ListTag dialogs = entry.getCompoundOrEmpty("Option").getListOrEmpty("Dialogs");
            for (int d = 0; d < dialogs.size(); d++) {
                if (dialogs.get(d) instanceof CompoundTag target) {
                    fixAvailability(fixer, target, slot + ".Dialogs[" + d + "].", dropped);
                }
            }
        }
        return new LegacyCloneUpgrader.Result(tag, dropped);
    }

    /** A new upgraded quest compound and what was removed from it; {@code legacy} is not changed. */
    public static LegacyCloneUpgrader.Result upgradeQuest(CompoundTag legacy, HolderLookup.Provider registries) {
        CompoundTag tag = legacy.copy();
        List<String> dropped = new ArrayList<>();
        LegacyItems fixer = new LegacyItems(registries);
        ListTag tasks = tag.getListOrEmpty("Tasks");
        for (int i = 0; i < tasks.size(); i++) {
            if (tasks.get(i) instanceof CompoundTag task) {
                fixSingle(fixer, task, "Item", "Tasks[" + i + "]", dropped);
            }
        }
        tag.getCompound("Items").ifPresent(items -> fixInventory(fixer, items, "Items.NpcMiscInv", dropped));
        Tag rewards = tag.get("Rewards");
        if (rewards instanceof CompoundTag old) {
            fixInventory(fixer, old, "Rewards.NpcMiscInv", dropped);
        } else if (rewards instanceof ListTag drops) {
            fixer.fixList(drops, "Rewards", dropped);
            for (int i = 0; i < drops.size(); i++) {
                if (drops.get(i) instanceof CompoundTag drop
                        && drop.get("Availability") instanceof CompoundTag availability) {
                    fixAvailability(fixer, availability, "Rewards[" + i + "].Availability.", dropped);
                }
            }
        }
        fixMail(fixer, tag, "QuestMail", dropped);
        return new LegacyCloneUpgrader.Result(tag, dropped);
    }

    private static void fixAvailability(LegacyItems fixer, CompoundTag holder, String prefix, List<String> dropped) {
        holder.getList("NpcMiscInv").ifPresent(list -> fixer.fixList(list, prefix + "NpcMiscInv", dropped));
    }

    private static void fixMail(LegacyItems fixer, CompoundTag tag, String key, List<String> dropped) {
        tag.getCompound(key).flatMap(mail -> mail.getList("MailItems"))
                .ifPresent(list -> fixer.fixList(list, key + ".MailItems", dropped));
    }

    private static void fixInventory(LegacyItems fixer, CompoundTag inventory, String where, List<String> dropped) {
        inventory.getList("NpcMiscInv").ifPresent(list -> fixer.fixList(list, where, dropped));
    }

    /** One item compound under {@code key}: replaced when it loads, removed (and reported) when it does not. */
    private static void fixSingle(LegacyItems fixer, CompoundTag holder, String key, String where, List<String> dropped) {
        if (!(holder.get(key) instanceof CompoundTag item)) {
            return;
        }
        String id = item.getStringOr("id", "");
        if (id.isEmpty() || id.equals("minecraft:air") || item.getByteOr("Count", (byte) 1) <= 0) {
            return; // an empty 1.12.2 stack: the objective already reads it as "no item"
        }
        Optional<CompoundTag> fixed = fixer.fix(item);
        if (fixed.isPresent()) {
            holder.put(key, fixed.get());
        } else {
            holder.remove(key);
            dropped.add("item " + id + " (" + where + "." + key + ", does not load)");
        }
    }
}
