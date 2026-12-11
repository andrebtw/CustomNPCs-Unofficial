package noppes.npcs.dialog;

import java.util.SortedMap;
import java.util.TreeMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * A dialog file (1.12.2 {@code Dialog}). Keeps the whole file compound; {@link #save()} writes the edited fields back
 * into a copy, so every key this class does not interpret (availability, mail, sounds, started NPCs...) survives.
 */
public final class Dialog {

    public final int id;
    public final String category;
    private final CompoundTag file;
    private String title;
    private String text;
    private int quest;
    private String command;
    private final SortedMap<Integer, DialogOption> options = new TreeMap<>();

    private Dialog(int id, String category, CompoundTag file) {
        this.id = id;
        this.category = category;
        this.file = file.copy();
        title = file.getStringOr("DialogTitle", "");
        text = file.getStringOr("DialogText", "");
        quest = file.getIntOr("DialogQuest", -1);
        command = file.getStringOr("DialogCommand", "");
        for (Tag t : file.getListOrEmpty("Options")) {
            if (t instanceof CompoundTag entry) {
                options.put(entry.getIntOr("OptionSlot", 0), new DialogOption(entry));
            }
        }
    }

    public static Dialog load(int id, String category, CompoundTag file) {
        return new Dialog(id, category, file);
    }

    public String title() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String text() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    /** The quest this dialog gives, or -1. */
    public int quest() {
        return quest;
    }

    public void setQuest(int quest) {
        this.quest = quest;
    }

    public String command() {
        return command;
    }

    public void setCommand(String command) {
        this.command = command;
    }

    /** The options by slot; edit it directly. */
    public SortedMap<Integer, DialogOption> options() {
        return options;
    }

    /** The file compound with the edited fields written back; the id is the file name, so no {@code DialogId} key. */
    public CompoundTag save() {
        CompoundTag out = file.copy();
        out.remove("DialogId");
        out.putString("DialogTitle", title);
        out.putString("DialogText", text);
        out.putInt("DialogQuest", quest);
        out.putString("DialogCommand", command);
        ListTag list = new ListTag();
        options.forEach((slot, option) -> list.add(option.saveEntry(slot)));
        out.put("Options", list);
        return out;
    }
}
