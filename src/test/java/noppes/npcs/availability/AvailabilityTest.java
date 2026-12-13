package noppes.npcs.availability;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;
import noppes.npcs.constants.EnumAvailabilityDialog;
import noppes.npcs.constants.EnumAvailabilityFaction;
import noppes.npcs.constants.EnumAvailabilityFactionType;
import noppes.npcs.constants.EnumAvailabilityMoney;
import noppes.npcs.constants.EnumAvailabilityPlayerName;
import noppes.npcs.constants.EnumAvailabilityQuest;
import noppes.npcs.constants.EnumAvailabilityRegion;
import noppes.npcs.constants.EnumAvailabilityScoreboard;
import noppes.npcs.constants.EnumAvailabilityStoredData;

class AvailabilityTest {

    private static CompoundTag entry(Object... kv) {
        CompoundTag c = new CompoundTag();
        for (int i = 0; i < kv.length; i += 2) {
            String k = (String) kv[i];
            Object v = kv[i + 1];
            if (v instanceof Integer n) {
                c.putInt(k, n);
            } else {
                c.putString(k, (String) v);
            }
        }
        return c;
    }

    private static ListTag list(CompoundTag... entries) {
        ListTag l = new ListTag();
        for (CompoundTag e : entries) {
            l.add(e);
        }
        return l;
    }

    @Test
    void empty_has_no_options() {
        Availability a = Availability.load(new CompoundTag());
        assertFalse(a.hasOptions());
    }

    @Test
    void reads_current_lists() {
        CompoundTag c = new CompoundTag();
        c.putIntArray("AvailabilityDayTime", new int[] {18, 6});
        c.putInt("AvailabilityMinPlayerLevel", 3);
        c.put("AvailabilityDialogs", list(entry("ID", 4, "Availability", 1)));
        c.put("AvailabilityQuests", list(entry("ID", 7, "Availability", 3)));
        c.put("AvailabilityFactions", list(entry("ID", 2, "Stance", 2, "Availability", 1)));
        c.put("AvailabilityScoreboards", list(entry("Objective", "kills", "Availability", 2, "Value", 9)));
        c.put("AvailabilityPlayerNames", list(entry("Name", "Bo", "Availability", 1), entry("Name", "Al", "Availability", 0)));
        c.put("AvailabilityMoneys", list(entry("Type", 1, "EqualsType", 2, "Value", 50)));
        c.putInt("AvailabilityHealth", 60);
        c.putInt("AvailabilityHealthType", 2);
        c.putBoolean("OnlyGM", true);
        c.put("AvailabilityRegions", list(entry("ID", 3, "Availability", 1)));

        Availability a = Availability.load(c);

        assertTrue(a.hasOptions());
        assertArrayEquals(new int[] {18, 6}, a.daytime);
        assertEquals(3, a.minPlayerLevel);
        assertEquals(EnumAvailabilityDialog.After, a.dialogs.get(4));
        assertEquals(EnumAvailabilityQuest.Active, a.quests.get(7));
        assertEquals(EnumAvailabilityFactionType.Is, a.factions.get(2).type());
        assertEquals(EnumAvailabilityFaction.Hostile, a.factions.get(2).stance());
        assertEquals(EnumAvailabilityScoreboard.BIGGER, a.scoreboards.get("kills").type());
        assertEquals(9, a.scoreboards.get("kills").value());
        assertEquals(EnumAvailabilityPlayerName.Except, a.playerNames.get("Bo"));
        assertEquals(EnumAvailabilityPlayerName.Only, a.playerNames.get("Al"));
        assertEquals(EnumAvailabilityScoreboard.BIGGER, a.moneys.get(EnumAvailabilityMoney.DONAT).type());
        assertEquals(50, a.moneys.get(EnumAvailabilityMoney.DONAT).value());
        assertEquals(60, a.health);
        assertEquals(2, a.healthType);
        assertTrue(a.onlyGm);
        assertEquals(EnumAvailabilityRegion.InSide, a.regions.get(3));
    }

    @Test
    void reads_old_forms() {
        CompoundTag c = new CompoundTag();
        c.putInt("AvailabilityDayTime", 2);
        c.putInt("AvailabilityDialogId", 5);
        c.putInt("AvailabilityDialog", 1);
        c.putInt("AvailabilityQuestId", 7);
        c.putInt("AvailabilityQuest", 2);
        c.putInt("AvailabilityFactionId", 3);
        c.putInt("AvailabilityFaction", 1);
        c.putInt("AvailabilityFactionStance", 2);
        c.putString("AvailabilityScoreboardObjective", "obj");
        c.putInt("AvailabilityScoreboardType", 1);
        c.putInt("AvailabilityScoreboardValue", 4);

        Availability a = Availability.load(c);

        assertArrayEquals(new int[] {6, 18}, a.daytime);
        assertEquals(EnumAvailabilityDialog.After, a.dialogs.get(5));
        assertEquals(1, a.dialogs.size());
        assertEquals(EnumAvailabilityQuest.Before, a.quests.get(7));
        assertEquals(1, a.quests.size());
        assertEquals(EnumAvailabilityFactionType.Is, a.factions.get(3).type());
        assertEquals(EnumAvailabilityFaction.Hostile, a.factions.get(3).stance());
        assertEquals(EnumAvailabilityScoreboard.EQUAL, a.scoreboards.get("obj").type());
        assertEquals(4, a.scoreboards.get("obj").value());
    }

    @Test
    void old_night_day_time_is_18_to_6_and_day_is_6_to_18() {
        CompoundTag c = new CompoundTag();
        c.putInt("AvailabilityDayTime", 1);
        assertArrayEquals(new int[] {18, 6}, Availability.load(c).daytime);
        c.putInt("AvailabilityDayTime", 2);
        assertArrayEquals(new int[] {6, 18}, Availability.load(c).daytime);
    }

    @Test
    void player_name_type_per_entry() {
        CompoundTag c = new CompoundTag();
        c.put("AvailabilityPlayerNames", list(entry("Name", "Bo", "Availability", 1)));
        assertEquals(EnumAvailabilityPlayerName.Except, Availability.load(c).playerNames.get("Bo"));
    }

    @Test
    void out_of_range_faction_type_wraps_without_changing_the_stance() {
        CompoundTag c = new CompoundTag();
        c.put("AvailabilityFactions", list(entry("ID", 1, "Stance", 2, "Availability", 4)));
        Availability a = Availability.load(c);
        assertEquals(EnumAvailabilityFaction.Hostile, a.factions.get(1).stance());
        assertEquals(EnumAvailabilityFactionType.Is, a.factions.get(1).type());
    }

    @Test
    void lists_capped_at_10() {
        ListTag dialogs = new ListTag();
        for (int i = 1; i <= 12; i++) {
            dialogs.add(entry("ID", i, "Availability", 1));
        }
        CompoundTag c = new CompoundTag();
        c.put("AvailabilityDialogs", dialogs);
        c.put("AvailabilityQuests", dialogs.copy());
        c.put("AvailabilityFactions", dialogs.copy());
        c.put("AvailabilityScoreboards", list(
                entry("Objective", "a", "Availability", 0), entry("Objective", "b", "Availability", 0),
                entry("Objective", "c", "Availability", 0), entry("Objective", "d", "Availability", 0),
                entry("Objective", "e", "Availability", 0), entry("Objective", "f", "Availability", 0),
                entry("Objective", "g", "Availability", 0), entry("Objective", "h", "Availability", 0),
                entry("Objective", "i", "Availability", 0), entry("Objective", "j", "Availability", 0),
                entry("Objective", "k", "Availability", 0)));
        Availability a = Availability.load(c);
        assertEquals(10, a.dialogs.size());
        assertEquals(10, a.quests.size());
        assertEquals(10, a.factions.size());
        assertEquals(10, a.scoreboards.size());
        assertFalse(a.dialogs.containsKey(11));
    }

    @Test
    void stored_data_reads_the_old_has_flag() {
        CompoundTag has = entry("Key", "k", "Value", "v");
        has.putBoolean("Has", false);
        CompoundTag c = new CompoundTag();
        c.put("AvailabilityStoredData", list(has, entry("Key", "n", "Value", "3", "Type", 4)));
        Availability a = Availability.load(c);
        assertEquals(EnumAvailabilityStoredData.EXCEPT, a.storedData.get(0).type());
        assertEquals(EnumAvailabilityStoredData.BIGGER, a.storedData.get(1).type());
    }

    @Test
    void unknown_keys_survive_save() {
        CompoundTag c = new CompoundTag();
        c.putString("SomeoneElsesKey", "kept");
        c.put("AvailabilityDialogs", list(entry("ID", 4, "Availability", 1)));
        c.put("Other", net.minecraft.nbt.StringTag.valueOf("x"));
        CompoundTag saved = Availability.load(c).save();
        assertEquals("kept", saved.getStringOr("SomeoneElsesKey", ""));
        assertEquals("x", saved.getStringOr("Other", ""));
        assertEquals(c, saved);
    }

    @Test
    void save_is_a_copy() {
        CompoundTag c = new CompoundTag();
        c.putInt("AvailabilityMinPlayerLevel", 2);
        Availability a = Availability.load(c);
        c.putInt("AvailabilityMinPlayerLevel", 9);
        assertEquals(2, a.save().getIntOr("AvailabilityMinPlayerLevel", 0));
    }

    @Test
    void day_time_hour_and_window() {
        assertEquals(6, Availability.hourOf(0));
        assertEquals(7, Availability.hourOf(1000));
        assertEquals(12, Availability.hourOf(6000));
        assertEquals(0, Availability.hourOf(18000));
        assertEquals(7, Availability.hourOf(24000 * 5 + 1000));
        assertTrue(Availability.inWindow(6, 18, 7));
        assertFalse(Availability.inWindow(18, 6, 7));
        assertTrue(Availability.inWindow(18, 6, 0));
        assertTrue(Availability.inWindow(18, 6, 22));
        assertFalse(Availability.inWindow(6, 18, 22));
    }

    @Test
    void equal_day_time_bounds_set_no_window() {
        CompoundTag c = new CompoundTag();
        c.putIntArray("AvailabilityDayTime", new int[] {5, 5});
        assertFalse(Availability.load(c).hasOptions());
    }
}
