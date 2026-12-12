package noppes.npcs.transport;

import java.util.SortedMap;
import java.util.TreeMap;

/** A named group of transport locations (1.12.2 {@code TransportCategory}). */
public final class TransportCategory {

    public final int id;
    private String title;
    private final SortedMap<Integer, TransportLocation> locations = new TreeMap<>();

    public TransportCategory(int id, String title) {
        this.id = id;
        this.title = title.isEmpty() ? "Default" : title;
    }

    public String title() {
        return title;
    }

    void setTitle(String title) {
        this.title = title.isEmpty() ? "Default" : title;
    }

    public SortedMap<Integer, TransportLocation> locations() {
        return locations;
    }
}
