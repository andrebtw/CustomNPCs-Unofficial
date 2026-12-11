package noppes.npcs.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import noppes.npcs.constants.EnumQuestCompletion;
import noppes.npcs.constants.EnumQuestRepeat;
import noppes.npcs.constants.EnumQuestTask;
import org.junit.jupiter.api.Test;

class QuestTest {

    private static CompoundTag task(int type) {
        CompoundTag t = new CompoundTag();
        t.putInt("Type", type);
        return t;
    }

    private static ListTag listOf(CompoundTag... tags) {
        ListTag list = new ListTag();
        for (CompoundTag t : tags) {
            list.add(t);
        }
        return list;
    }

    private static CompoundTag slotValue(Object slot, int value) {
        CompoundTag c = new CompoundTag();
        if (slot instanceof String s) {
            c.putString("Slot", s);
        } else {
            c.putInt("Slot", (Integer) slot);
        }
        c.putInt("Value", value);
        return c;
    }

    private static CompoundTag file(CompoundTag... tasks) {
        CompoundTag f = new CompoundTag();
        f.putString("Title", "Rats");
        f.put("Tasks", listOf(tasks));
        return f;
    }

    @Test
    void loads_tasks_format() {
        CompoundTag f = new CompoundTag();
        f.putString("Title", "Rats");
        f.putString("Text", "Kill them");
        f.putString("CompleteText", "Thanks");
        f.putString("QuestCommand", "say done");
        f.putInt("Step", 4);
        f.putInt("QuestRepeat", 2);
        f.putInt("QuestCompletion", 1);
        f.putInt("NextQuestId", 9);
        f.putInt("RewardExp", 15);
        CompoundTag kill = task(2);
        kill.putString("TargetName", "zombie");
        kill.putInt("Progress", 3);
        CompoundTag item = task(0);
        CompoundTag stack = new CompoundTag();
        stack.putString("id", "minecraft:log");
        stack.putByte("Count", (byte) 5);
        stack.putShort("Damage", (short) 0);
        item.put("Item", stack);
        item.putBoolean("LeaveItem", true);
        f.put("Tasks", listOf(kill, item));
        CompoundTag fo = new CompoundTag();
        CompoundTag one = new CompoundTag();
        one.putInt("FactionID", 2);
        one.putInt("Points", 10);
        one.putByte("IsDecrease", (byte) 0);
        fo.put("FactionOptions", listOf(one));
        f.put("QuestFactionPoints", fo);

        Quest q = Quest.load(5, "Rats", f);
        assertEquals(5, q.id);
        assertEquals("Rats", q.category);
        assertEquals("Rats", q.title());
        assertEquals("Kill them", q.text());
        assertEquals("Thanks", q.completeText());
        assertEquals("say done", q.command());
        assertEquals(1, q.step());
        assertEquals(EnumQuestRepeat.MCDAILY, q.repeat());
        assertEquals(EnumQuestCompletion.Instant, q.completion());
        assertEquals(9, q.nextQuestId());
        assertEquals(15, q.rewardExp());
        assertEquals(List.of(new Quest.FactionReward(2, 10, false)), q.questFactionPoints());
        assertEquals(2, q.objectives().size());
        QuestObjective k = q.objectives().get(0);
        assertEquals(EnumQuestTask.KILL, k.type);
        assertEquals("zombie", k.targetName);
        assertEquals(3, k.maxProgress);
        assertEquals(0, k.index);
        QuestObjective i = q.objectives().get(1);
        assertEquals(EnumQuestTask.ITEM, i.type);
        assertEquals("minecraft:log", i.itemTag.getStringOr("id", ""));
        assertTrue(i.leaveItem);
        assertFalse(i.ignoreDamage);
        assertEquals(1, i.index);
        assertTrue(q.loadWarnings().isEmpty());
    }

    @Test
    void loads_old_type_formats() {
        CompoundTag kill = new CompoundTag();
        kill.putInt("Type", 2);
        kill.put("QuestDialogs", listOf(slotValue("Zombie", 4)));
        Quest q = Quest.load(1, "c", kill);
        assertEquals(1, q.objectives().size());
        assertEquals(EnumQuestTask.KILL, q.objectives().get(0).type);
        assertEquals("Zombie", q.objectives().get(0).targetName);
        assertEquals(4, q.objectives().get(0).maxProgress);

        CompoundTag dialog = new CompoundTag();
        dialog.putInt("Type", 1);
        dialog.put("QuestDialogs", listOf(slotValue(0, 12)));
        q = Quest.load(1, "c", dialog);
        assertEquals(EnumQuestTask.DIALOG, q.objectives().get(0).type);
        assertEquals(12, q.objectives().get(0).targetId);
        assertEquals(1, q.objectives().get(0).maxProgress);

        // The key NBTTags.getIntegerIntegerMap actually writes.
        CompoundTag entry = new CompoundTag();
        entry.putInt("Slot", 0);
        entry.putInt("Integer", 13);
        dialog.put("QuestDialogs", listOf(entry));
        q = Quest.load(1, "c", dialog);
        assertEquals(13, q.objectives().get(0).targetId);

        CompoundTag loc = new CompoundTag();
        loc.putInt("Type", 3);
        loc.putString("QuestLocation", "Camp");
        loc.putString("QuestLocation2", "Cave");
        q = Quest.load(1, "c", loc);
        assertEquals(2, q.objectives().size());
        assertEquals(EnumQuestTask.LOCATION, q.objectives().get(1).type);
        assertEquals("Cave", q.objectives().get(1).targetName);
        assertEquals(1, q.objectives().get(1).index);

        CompoundTag manual = new CompoundTag();
        manual.putInt("Type", 5);
        manual.put("QuestManual", listOf(slotValue("Talk", 2)));
        q = Quest.load(1, "c", manual);
        assertEquals(EnumQuestTask.MANUAL, q.objectives().get(0).type);
        assertEquals("Talk", q.objectives().get(0).targetName);
        assertEquals(2, q.objectives().get(0).maxProgress);

        CompoundTag fp = new CompoundTag();
        fp.putInt("OptionFactions1", 3);
        fp.putInt("OptionFaction1Points", 25);
        fp.putBoolean("DecreaseFaction1Points", true);
        CompoundTag fac = new CompoundTag();
        fac.put("QuestFactionPoints", fp);
        q = Quest.load(1, "c", fac);
        assertEquals(List.of(new Quest.FactionReward(3, 25, true)), q.questFactionPoints());
    }

    @Test
    void old_item_type_becomes_item_objectives() {
        CompoundTag f = new CompoundTag();
        f.putInt("Type", 0);
        f.putBoolean("LeaveItems", true);
        CompoundTag stack = new CompoundTag();
        stack.putInt("Slot", 0);
        stack.putString("id", "minecraft:stick");
        stack.putByte("Count", (byte) 2);
        CompoundTag items = new CompoundTag();
        items.put("NpcMiscInv", listOf(stack));
        f.put("Items", items);
        Quest q = Quest.load(1, "c", f);
        assertEquals(1, q.objectives().size());
        QuestObjective o = q.objectives().get(0);
        assertEquals(EnumQuestTask.ITEM, o.type);
        assertEquals("minecraft:stick", o.itemTag.getStringOr("id", ""));
        assertTrue(o.leaveItem);
    }

    @Test
    void old_reward_inventory_becomes_dropsets() {
        CompoundTag stack = new CompoundTag();
        stack.putByte("Slot", (byte) 0);
        stack.putString("id", "minecraft:apple");
        stack.putByte("Count", (byte) 3);
        CompoundTag inv = new CompoundTag();
        inv.put("NpcMiscInv", listOf(stack));
        CompoundTag f = new CompoundTag();
        f.put("Rewards", inv);
        Quest q = Quest.load(1, "c", f);
        assertEquals(1, q.rewardTags().size());
        CompoundTag r = q.rewardTags().get(0);
        assertEquals(100.0d, r.getDoubleOr("Chance", 0));
        assertEquals(3, r.getIntArray("Amount").orElseThrow()[0]);
        assertEquals(3, r.getIntArray("Amount").orElseThrow()[1]);
        assertEquals("minecraft:apple", r.getCompoundOrEmpty("Item").getStringOr("id", ""));
        assertFalse(r.getCompoundOrEmpty("Item").contains("Slot"));
        assertEquals(0, r.getIntOr("Slot", -1));
        // Saving writes the list form.
        assertEquals(1, q.save().getListOrEmpty("Rewards").size());
    }

    @Test
    void fix_rules() {
        CompoundTag[] many = new CompoundTag[11];
        for (int i = 0; i < many.length; i++) {
            many[i] = task(5);
            many[i].putString("TargetName", "t" + i);
        }
        assertEquals(9, Quest.load(1, "c", file(many)).objectives().size());

        CompoundTag zero = task(2);
        zero.putInt("Progress", 0);
        assertEquals(1, Quest.load(1, "c", file(zero)).objectives().get(0).maxProgress);

        CompoundTag low = task(4);
        low.putInt("Range", 1);
        CompoundTag high = task(4);
        high.putInt("Range", 40);
        Quest q = Quest.load(1, "c", file(low, high));
        assertEquals(3, q.objectives().get(0).range);
        assertEquals(24, q.objectives().get(1).range);
    }

    @Test
    void unknown_objective_type_is_dropped() {
        CompoundTag a = task(2);
        a.putString("TargetName", "a");
        CompoundTag bad = task(9);
        CompoundTag c = task(5);
        c.putString("TargetName", "c");
        Quest q = Quest.load(1, "c", file(a, bad, c));
        assertEquals(2, q.objectives().size());
        assertEquals("a", q.objectives().get(0).targetName);
        assertEquals("c", q.objectives().get(1).targetName);
        assertEquals(0, q.objectives().get(0).index);
        assertEquals(1, q.objectives().get(1).index);
        assertEquals(1, q.loadWarnings().size());
        assertTrue(q.loadWarnings().get(0).contains("unknown type 9"), q.loadWarnings().get(0));
        assertEquals(2, q.save().getListOrEmpty("Tasks").size());
    }

    @Test
    void unknown_keys_survive_save() {
        CompoundTag f = new CompoundTag();
        f.putString("Title", "T");
        CompoundTag mail = new CompoundTag();
        mail.putString("Subject", "hi");
        f.put("QuestMail", mail);
        f.putString("QuestIcon", "customnpcs:textures/quest/icon/q_1.png");
        CompoundTag npc = new CompoundTag();
        npc.putString("Name", "Bob");
        f.put("CompleterNpc", npc);
        CompoundTag t = task(3);
        t.putString("TargetName", "Camp");
        CompoundTag compass = new CompoundTag();
        compass.putIntArray("Pos", new int[] {1, 2, 3});
        compass.putInt("Dimension", 0);
        compass.putString("EntityName", "x");
        t.put("CompassData", compass);
        t.putBoolean("SetPointOnMiniMap", true);
        f.put("Tasks", listOf(t));
        CompoundTag fp = new CompoundTag();
        fp.putString("Extra", "keep");
        f.put("QuestFactionPoints", fp);
        f.putInt("DataVersion", 4000);

        Quest q = Quest.load(8, "c", f);
        q.setTitle("New");
        q.objectives().get(0).dimension = -1;
        CompoundTag out = q.save();
        assertEquals("New", out.getStringOr("Title", ""));
        assertEquals("Bob", out.getCompoundOrEmpty("CompleterNpc").getStringOr("Name", ""));
        assertEquals("hi", out.getCompoundOrEmpty("QuestMail").getStringOr("Subject", ""));
        assertEquals("customnpcs:textures/quest/icon/q_1.png", out.getStringOr("QuestIcon", ""));
        assertEquals(4000, out.getIntOr("DataVersion", 0));
        assertEquals("keep", out.getCompoundOrEmpty("QuestFactionPoints").getStringOr("Extra", ""));
        CompoundTag t0 = out.getListOrEmpty("Tasks").getCompoundOrEmpty(0);
        assertTrue(t0.getBooleanOr("SetPointOnMiniMap", false));
        CompoundTag c0 = t0.getCompoundOrEmpty("CompassData");
        assertEquals("x", c0.getStringOr("EntityName", ""));
        assertEquals(3, c0.getIntArray("Pos").orElseThrow()[2]);
        assertEquals(-1, c0.getIntOr("Dimension", 0));
        // The input is not mutated, and a reload reads the same values.
        assertEquals("T", f.getStringOr("Title", ""));
        Quest again = Quest.load(8, "c", out);
        assertEquals("New", again.title());
        assertEquals(-1, again.objectives().get(0).dimension);
    }

    @Test
    void show_progress_in_chat_defaults_true_and_round_trips() {
        assertTrue(Quest.load(1, "c", new CompoundTag()).showProgressInChat(), "absent key: 1.12.2 default true");
        CompoundTag off = new CompoundTag();
        off.putBoolean("ShowProgressInChat", false);
        Quest q = Quest.load(1, "c", off);
        assertFalse(q.showProgressInChat());
        assertFalse(Quest.load(1, "c", q.save()).showProgressInChat(), "saved false");
        q.setShowProgressInChat(true);
        assertTrue(q.save().getBooleanOr("ShowProgressInChat", false), "saved true");
    }

    @Test
    void save_round_trips_edits() {
        Quest q = Quest.load(1, "c", new CompoundTag());
        q.setRewardExp(40);
        q.setStep(-5);
        q.questFactionPoints().add(new Quest.FactionReward(4, 7, true));
        QuestObjective o = new QuestObjective(EnumQuestTask.AREAKILL);
        o.targetName = "creeper";
        o.maxProgress = 2;
        o.range = 12;
        q.objectives().add(o);
        Quest r = Quest.load(1, "c", q.save());
        assertEquals(40, r.rewardExp());
        assertEquals(2, r.step());
        assertEquals(List.of(new Quest.FactionReward(4, 7, true)), r.questFactionPoints());
        assertEquals(12, r.objectives().get(0).range);
        assertEquals("creeper", r.objectives().get(0).targetName);
    }

    @Test
    void set_up_rules() {
        assertFalse(Quest.load(1, "c", new CompoundTag()).isSetUp(id -> true));

        CompoundTag emptyItem = task(0);
        assertFalse(Quest.load(1, "c", file(emptyItem)).isSetUp(id -> true));

        CompoundTag dialog = task(1);
        dialog.putInt("TargetID", 4);
        Quest d = Quest.load(1, "c", file(dialog));
        assertFalse(d.isSetUp(id -> false));
        assertTrue(d.isSetUp(id -> id == 4));

        CompoundTag kill = task(2);
        kill.putString("TargetName", "zombie");
        assertTrue(Quest.load(1, "c", file(kill)).isSetUp(id -> false));
    }

    @Test
    void category_holds_quests_by_id() {
        QuestCategory c = new QuestCategory("Rats");
        Quest q = Quest.load(3, "Rats", new CompoundTag());
        c.quests().put(q.id, q);
        assertEquals("Rats", c.name());
        assertEquals(List.of(3), List.copyOf(c.quests().keySet()));
    }
}
