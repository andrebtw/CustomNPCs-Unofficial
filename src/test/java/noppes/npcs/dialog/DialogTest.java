package noppes.npcs.dialog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

class DialogTest {

    private static CompoundTag option(int slot, CompoundTag body) {
        CompoundTag entry = new CompoundTag();
        entry.putInt("OptionSlot", slot);
        entry.put("Option", body);
        return entry;
    }

    private static CompoundTag file() {
        CompoundTag f = new CompoundTag();
        f.putString("DialogTitle", "Hello");
        f.putString("DialogText", "Greetings, traveller");
        f.putInt("DialogQuest", 7);
        f.putString("DialogCommand", "say hi");
        CompoundTag o0 = new CompoundTag();
        o0.putString("Title", "Leave");
        o0.putInt("DialogColor", 0xE0E0E0);
        o0.putString("DialogCommand", "");
        o0.putInt("OptionType", 0);
        o0.put("Dialogs", new ListTag());
        CompoundTag o3 = new CompoundTag();
        o3.putString("Title", "More");
        o3.putInt("DialogColor", 0xFF0000);
        o3.putString("DialogCommand", "say more");
        o3.putInt("OptionType", 1);
        o3.put("Dialogs", new ListTag());
        ListTag options = new ListTag();
        options.add(option(0, o0));
        options.add(option(3, o3));
        f.put("Options", options);
        return f;
    }

    @Test
    void loads_1122_keys() {
        Dialog d = Dialog.load(12, "Intro", file());
        assertEquals(12, d.id);
        assertEquals("Intro", d.category);
        assertEquals("Hello", d.title());
        assertEquals("Greetings, traveller", d.text());
        assertEquals(7, d.quest());
        assertEquals("say hi", d.command());
        assertEquals(List.of(0, 3), List.copyOf(d.options().keySet()));
        DialogOption leave = d.options().get(0);
        assertEquals("Leave", leave.title);
        assertEquals(0, leave.type);
        DialogOption more = d.options().get(3);
        assertEquals("More", more.title);
        assertEquals(0xFF0000, more.color);
        assertEquals("say more", more.command);
        assertEquals(1, more.type);
    }

    @Test
    void missing_keys_take_defaults() {
        Dialog d = Dialog.load(1, "c", new CompoundTag());
        assertEquals(-1, d.quest());
        assertEquals("", d.title());
        assertTrue(d.options().isEmpty());
    }

    @Test
    void unknown_keys_survive_save() {
        CompoundTag in = file();
        in.putInt("AvailabilityDayTime", 2);
        CompoundTag mail = new CompoundTag();
        mail.putString("Subject", "S");
        in.put("DialogMail", mail);
        in.putString("DialogSound", "minecraft:entity.cow.ambient");
        ListTag started = new ListTag();
        CompoundTag s = new CompoundTag();
        s.putInt("Slot", 1);
        started.add(s);
        in.put("StartedNpcData", started);
        // keys inside an option entry and an option body are kept too
        ((CompoundTag) ((ListTag) in.get("Options")).get(0)).putInt("Extra", 9);
        ((CompoundTag) ((CompoundTag) ((ListTag) in.get("Options")).get(0)).get("Option")).putInt("IconId", 4);
        CompoundTag snapshot = in.copy();

        Dialog d = Dialog.load(3, "c", in);
        d.setTitle("Renamed");
        CompoundTag out = d.save();

        assertEquals("Renamed", out.getStringOr("DialogTitle", ""));
        CompoundTag expected = snapshot.copy();
        expected.putString("DialogTitle", "Renamed");
        assertEquals(expected, out);
        assertEquals(snapshot, in, "the caller's compound is not modified");
        assertFalse(out.contains("DialogId"));
    }

    @Test
    void save_writes_edited_fields_and_options() {
        Dialog d = Dialog.load(3, "c", file());
        d.setText("T");
        d.setQuest(-1);
        d.setCommand("");
        d.options().get(0).title = "Bye";
        d.options().remove(3);
        CompoundTag out = d.save();
        Dialog back = Dialog.load(3, "c", out);
        assertEquals("T", back.text());
        assertEquals(-1, back.quest());
        assertEquals(List.of(0), List.copyOf(back.options().keySet()));
        assertEquals("Bye", back.options().get(0).title);
    }

    @Test
    void old_single_dialog_option_key() {
        CompoundTag f = new CompoundTag();
        CompoundTag body = new CompoundTag();
        body.putInt("Dialog", 5);
        body.putInt("OptionType", 1);
        ListTag options = new ListTag();
        options.add(option(0, body));
        f.put("Options", options);

        Dialog d = Dialog.load(1, "c", f);
        assertEquals(List.of(5), d.options().get(0).dialogIds);

        CompoundTag saved = d.save();
        CompoundTag savedBody = ((CompoundTag) ((ListTag) saved.get("Options")).get(0)).getCompoundOrEmpty("Option");
        assertFalse(savedBody.contains("Dialog"));
        ListTag dialogs = savedBody.getListOrEmpty("Dialogs");
        assertEquals(1, dialogs.size());
        assertEquals(5, dialogs.getCompoundOrEmpty(0).getIntOr("DialogId", -1));
    }

    @Test
    void dialogs_list_keeps_per_entry_availability() {
        CompoundTag f = new CompoundTag();
        CompoundTag body = new CompoundTag();
        ListTag ids = new ListTag();
        CompoundTag e1 = new CompoundTag();
        e1.putInt("DialogId", 8);
        e1.putInt("AvailabilityDialogId", 2);
        ids.add(e1);
        CompoundTag e2 = new CompoundTag();
        e2.putInt("DialogId", 9);
        ids.add(e2);
        body.put("Dialogs", ids);
        ListTag options = new ListTag();
        options.add(option(0, body));
        f.put("Options", options);

        Dialog d = Dialog.load(1, "c", f);
        assertEquals(List.of(8, 9), d.options().get(0).dialogIds);
        d.options().get(0).dialogIds.remove(Integer.valueOf(9));
        d.options().get(0).dialogIds.add(10);
        ListTag out = ((CompoundTag) ((ListTag) d.save().get("Options")).get(0)).getCompoundOrEmpty("Option")
                .getListOrEmpty("Dialogs");
        assertEquals(2, out.size());
        assertEquals(e1, out.getCompoundOrEmpty(0));
        assertEquals(10, out.getCompoundOrEmpty(1).getIntOr("DialogId", -1));
    }

    @Test
    void zero_option_colour_defaults() {
        CompoundTag f = new CompoundTag();
        CompoundTag body = new CompoundTag();
        body.putInt("DialogColor", 0);
        ListTag options = new ListTag();
        options.add(option(0, body));
        f.put("Options", options);
        DialogOption o = Dialog.load(1, "c", f).options().get(0);
        assertEquals(0xE0E0E0, o.color);
        assertEquals("Talk", o.title);
    }

    @Test
    void category_holds_dialogs_by_id() {
        DialogCategory c = new DialogCategory("Intro");
        c.dialogs().put(4, Dialog.load(4, "Intro", file()));
        assertEquals("Intro", c.name());
        assertEquals(List.of(4), List.copyOf(c.dialogs().keySet()));
    }
}
