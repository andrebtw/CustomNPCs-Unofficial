package noppes.npcs.dialog;

import java.util.SortedMap;
import java.util.TreeMap;

/** A dialog category: a folder of dialog files, identified by its name. */
public final class DialogCategory {

    private final String name;
    private final SortedMap<Integer, Dialog> dialogs = new TreeMap<>();

    public DialogCategory(String name) {
        this.name = name;
    }

    public String name() {
        return name;
    }

    public SortedMap<Integer, Dialog> dialogs() {
        return dialogs;
    }
}
