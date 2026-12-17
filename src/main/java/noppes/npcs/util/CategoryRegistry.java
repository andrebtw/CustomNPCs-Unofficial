package noppes.npcs.util;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import noppes.npcs.CustomNpcs;
import noppes.npcs.clone.LegacyCloneUpgrader;

/**
 * The dialogs or quests of one {@link CategoryFolder}, by id (the 1.12.2 {@code DialogController} and
 * {@code QuestController} storage). {@link #load} reads every category in folder order; 1.12.2 files are upgraded in
 * memory and never rewritten; on a duplicate id the first category wins. Server thread only.
 *
 * @param <T> the model ({@code Dialog} or {@code Quest})
 */
public abstract class CategoryRegistry<T> {

    private final CategoryFolder folder;
    /** {@code Dialog} or {@code Quest}, for log lines. */
    private final String kind;
    private final SortedMap<Integer, T> byId = new TreeMap<>();
    private final List<String> categories = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();

    protected CategoryRegistry(Path root, String kind) {
        this.folder = new CategoryFolder(root);
        this.kind = kind;
    }

    protected abstract T create(int id, String category, CompoundTag data);

    protected abstract LegacyCloneUpgrader.Result upgrade(CompoundTag legacy, HolderLookup.Provider registries);

    protected abstract int idOf(T item);

    protected abstract String categoryOf(T item);

    protected abstract CompoundTag saveOf(T item);

    /** Notes the model made while loading (corrected or dropped data); none by default. */
    protected List<String> loadWarnings(T item) {
        return List.of();
    }

    public Path root() {
        return folder.root();
    }

    /** Clears the registry and reads every category folder; creates no folder. */
    public void load(HolderLookup.Provider registries) {
        byId.clear();
        categories.clear();
        problems.clear();
        List<String> folders;
        try {
            folders = folder.categories();
        } catch (UncheckedIOException e) {
            error("Could not list " + kind.toLowerCase(Locale.ROOT) + " folder " + folder.root(), e);
            return;
        }
        for (String category : folders) {
            categories.add(category);
            List<Integer> ids;
            try {
                ids = folder.ids(category);
            } catch (UncheckedIOException e) {
                error("Could not list " + kind.toLowerCase(Locale.ROOT) + " category " + category, e);
                continue;
            }
            for (int id : ids) {
                loadOne(category, id, registries);
            }
        }
    }

    private void error(String line, Throwable cause) {
        problems.add(line);
        CustomNpcs.LOGGER.error(line, cause);
    }

    private void loadOne(String category, int id, HolderLookup.Provider registries) {
        String where = category + "/" + id;
        T item;
        try {
            CategoryFolder.Entry entry = folder.read(category, id);
            CompoundTag data = entry.data();
            if (entry.legacy()) {
                LegacyCloneUpgrader.Result upgraded = upgrade(data, registries);
                upgraded.dropped().forEach(what -> warn(kind + " " + where + ": " + LegacyItems.describeNote(what)));
                data = upgraded.tag();
            }
            item = create(id, category, data);
        } catch (CategoryFolder.ReadException | RuntimeException e) {
            error("Could not read " + kind.toLowerCase(Locale.ROOT) + " " + where, e);
            return;
        }
        loadWarnings(item).forEach(w -> warn(kind + " " + where + ": " + w));
        T first = byId.get(id);
        if (first != null) {
            String line = "Duplicate " + kind.toLowerCase(Locale.ROOT) + " id " + id + ": " + where
                    + " is ignored, " + categoryOf(first) + "/" + id + " is kept";
            problems.add(line);
            CustomNpcs.LOGGER.error(line);
            return;
        }
        byId.put(id, item);
    }

    private void warn(String line) {
        problems.add(line);
        CustomNpcs.LOGGER.warn(line);
    }

    /** What the last {@link #load} logged: dropped items, model warnings, unreadable files, duplicate ids. */
    public List<String> problems() {
        return Collections.unmodifiableList(problems);
    }

    /** The entry with this id, or null. */
    @Nullable
    public T get(int id) {
        return byId.get(id);
    }

    public boolean exists(int id) {
        return byId.containsKey(id);
    }

    /** Every entry, by ascending id. */
    public Collection<T> all() {
        return Collections.unmodifiableCollection(byId.values());
    }

    /** Category names in folder order, including empty folders. */
    public List<String> categories() {
        return Collections.unmodifiableList(categories);
    }

    /**
     * Writes {@code item} into {@code category} as a native file and registers it. An id below 0 gets one more than
     * the highest id registered or on disk; an id already registered in another category moves to this one.
     *
     * @return the registered entry (a new instance with the final id and category)
     * @throws IllegalArgumentException if the category name is invalid
     * @throws UncheckedIOException if the file cannot be written, or a move cannot delete the old file (the new copy
     *         is then removed and the registry is unchanged)
     */
    public T save(String category, T item) {
        int id = idOf(item) < 0 ? nextId() : idOf(item);
        CompoundTag data = saveOf(item);
        try {
            folder.write(category, id, data);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        T old = byId.get(id);
        if (old != null && !categoryOf(old).equals(category)) {
            folder.delete(categoryOf(old), id);
            if (folder.exists(categoryOf(old), id)) {
                // two copies would load first-sorted-wins, possibly the stale one: undo the new copy
                folder.delete(category, id);
                throw new UncheckedIOException(new IOException("Could not move " + kind.toLowerCase(Locale.ROOT) + " "
                        + id + " from " + categoryOf(old) + " to " + category + ": the old file cannot be deleted"));
            }
        }
        T stored = create(id, category, data);
        byId.put(id, stored);
        if (!categories.contains(category)) {
            categories.add(category);
            categories.sort(NpcFiles.NAME_ORDER);
        }
        return stored;
    }

    /** One more than the highest id registered or on disk (so a file that failed to load is never overwritten). */
    private int nextId() {
        int max = byId.isEmpty() ? 0 : byId.lastKey();
        for (String category : folder.categories()) {
            for (int id : folder.ids(category)) {
                max = Math.max(max, id);
            }
        }
        return max + 1;
    }

    /** Removes the entry and its file; false if no entry has the id, or the file could not be deleted (logged). */
    public boolean delete(int id) {
        T item = byId.get(id);
        if (item == null) {
            return false;
        }
        folder.delete(categoryOf(item), id);
        if (folder.exists(categoryOf(item), id)) {
            return false; // kept: the file would bring it back on reload
        }
        byId.remove(id);
        return true;
    }

    /**
     * Removes the category's entries and its folder; false if neither existed, or the folder could not be deleted
     * entirely (logged): then only the entries whose files are gone are removed.
     */
    public boolean deleteCategory(String category) {
        boolean onDisk = folder.hasCategory(category);
        if (onDisk && !folder.deleteCategory(category)) {
            byId.values().removeIf(item -> Objects.equals(categoryOf(item), category)
                    && !folder.exists(category, idOf(item)));
            return false;
        }
        boolean had = byId.values().removeIf(item -> Objects.equals(categoryOf(item), category));
        had |= categories.remove(category);
        return onDisk || had;
    }
}
