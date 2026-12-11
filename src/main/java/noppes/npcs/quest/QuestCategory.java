package noppes.npcs.quest;

import java.util.SortedMap;
import java.util.TreeMap;

/** A quest category: a folder of quest files, identified by its name. */
public final class QuestCategory {

    private final String name;
    private final SortedMap<Integer, Quest> quests = new TreeMap<>();

    public QuestCategory(String name) {
        this.name = name;
    }

    public String name() {
        return name;
    }

    public SortedMap<Integer, Quest> quests() {
        return quests;
    }
}
