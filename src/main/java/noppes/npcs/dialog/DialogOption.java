package noppes.npcs.dialog;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * One option of a dialog (1.12.2 {@code DialogOption}). Keeps the file's option entry and body compounds, so keys this
 * class does not interpret (icon, per-dialog availability...) survive a save.
 */
public final class DialogOption {

    /** 1.12.2 {@code OptionType} values. */
    public static final int QUIT_OPTION = 0;
    public static final int DIALOG_OPTION = 1;
    public static final int DISABLED = 2;
    public static final int ROLE_OPTION = 3;
    public static final int COMMAND_BLOCK = 4;

    public static final int DEFAULT_COLOR = 0xE0E0E0;

    public String title = "Talk";
    public int color = DEFAULT_COLOR;
    public String command = "";
    /** An {@code OptionType} value; unknown values are kept as read (1.12.2 treated them as disabled). */
    public int type = DIALOG_OPTION;
    public final List<Integer> dialogIds = new ArrayList<>();

    private final CompoundTag entry;
    private final CompoundTag body;
    private final List<CompoundTag> dialogEntries = new ArrayList<>();

    public DialogOption() {
        this(new CompoundTag());
    }

    /** @param entry the {@code Options[]} element: {@code OptionSlot} and {@code Option} */
    DialogOption(CompoundTag entry) {
        this.entry = entry.copy();
        this.body = entry.getCompoundOrEmpty("Option").copy();
        title = body.getStringOr("Title", "Talk");
        color = body.getIntOr("DialogColor", 0);
        if (color == 0) {
            color = DEFAULT_COLOR;
        }
        command = body.getStringOr("DialogCommand", "");
        type = body.getIntOr("OptionType", DIALOG_OPTION);
        if (body.getInt("Dialog").isPresent()) { // OLD single dialog
            CompoundTag only = new CompoundTag();
            only.putInt("DialogId", body.getIntOr("Dialog", -1));
            dialogEntries.add(only);
        } else {
            for (Tag t : body.getListOrEmpty("Dialogs")) {
                if (t instanceof CompoundTag c) {
                    dialogEntries.add(c);
                }
            }
        }
        for (CompoundTag c : dialogEntries) {
            dialogIds.add(c.getIntOr("DialogId", -1));
        }
    }

    public boolean hasDialogs() {
        return !dialogIds.isEmpty() && type == DIALOG_OPTION;
    }

    /** The {@code Options[]} element for this option in {@code slot}. */
    CompoundTag saveEntry(int slot) {
        CompoundTag out = entry.copy();
        out.putInt("OptionSlot", slot);
        CompoundTag b = body.copy();
        b.putString("Title", title);
        b.putInt("DialogColor", color);
        b.putString("DialogCommand", command);
        b.putInt("OptionType", type);
        b.remove("Dialog");
        ListTag list = new ListTag();
        List<CompoundTag> pool = new ArrayList<>(dialogEntries);
        for (int id : dialogIds) {
            CompoundTag kept = null;
            for (CompoundTag c : pool) {
                if (c.getIntOr("DialogId", -1) == id) {
                    kept = c;
                    break;
                }
            }
            if (kept != null) {
                pool.remove(kept);
                list.add(kept.copy());
            } else {
                CompoundTag fresh = new CompoundTag();
                fresh.putInt("DialogId", id);
                list.add(fresh);
            }
        }
        b.put("Dialogs", list);
        out.put("Option", b);
        return out;
    }
}
