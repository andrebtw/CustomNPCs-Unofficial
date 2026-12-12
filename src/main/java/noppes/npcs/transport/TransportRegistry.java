package noppes.npcs.transport;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.slf4j.Logger;

/**
 * Server-wide transport locations (1.12.2 {@code TransportController}). Saved on the overworld as
 * {@code customnpcs_transport} in the 1.12.2 {@code transport.dat} shape
 * {@code {lastID, NPCTransportCategories:[{CategoryId, CategoryTitle, CategoryLocations:[...]}]}}, plus the optional
 * {@code Imported1122} marker the 1.12.2 import sets.
 */
public final class TransportRegistry extends SavedData {

    public static final Codec<TransportRegistry> CODEC =
            CompoundTag.CODEC.xmap(TransportRegistry::fromTag, TransportRegistry::toTag);
    public static final SavedDataType<TransportRegistry> TYPE =
            new SavedDataType<>("customnpcs_transport", TransportRegistry::new, CODEC);

    private static final Logger LOGGER = LogUtils.getLogger();

    private final Map<Integer, TransportCategory> categories = new TreeMap<>();
    private final Map<Integer, TransportLocation> locations = new TreeMap<>();
    private int lastId = 0;
    private OptionalLong imported1122 = OptionalLong.empty();

    public TransportRegistry() {
        categories.put(1, new TransportCategory(1, "Default"));
    }

    public static TransportRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    @Nullable
    public TransportLocation location(int id) {
        return locations.get(id);
    }

    /** A location by name, ignoring case; null when none matches. */
    @Nullable
    public TransportLocation byName(String name) {
        for (TransportLocation loc : locations.values()) {
            if (loc.name().equalsIgnoreCase(name)) { return loc; }
        }
        return null;
    }

    public Collection<TransportCategory> categories() {
        return Collections.unmodifiableCollection(categories.values());
    }

    @Nullable
    public TransportCategory category(int id) {
        return categories.get(id);
    }

    /** Creates or retitles a category; a negative id takes the largest id plus one. */
    public TransportCategory saveCategory(int id, String title) {
        if (id < 0) {
            int max = 0;
            for (int existing : categories.keySet()) { max = Math.max(max, existing); }
            id = max + 1;
        }
        TransportCategory category = categories.get(id);
        if (category == null) {
            category = new TransportCategory(id, title);
            categories.put(id, category);
        } else {
            category.setTitle(title);
        }
        setDirty();
        return category;
    }

    /**
     * Stores a location in a category and returns it. A negative id gets the next id; a name another location already
     * uses gets {@code _} appended until free (1.12.2). A location saved into another category leaves its old one.
     *
     * @throws IllegalArgumentException when the category does not exist
     */
    public TransportLocation saveLocation(int categoryId, TransportLocation loc) {
        TransportCategory category = categories.get(categoryId);
        if (category == null) { throw new IllegalArgumentException("No transport category " + categoryId); }
        if (loc.id() < 0) { loc.setId(nextLocationId()); }
        String name = loc.name();
        while (takenByOther(name, loc.id())) { name = name + "_"; }
        loc.setName(name);
        lastId = Math.max(lastId, loc.id());
        for (TransportCategory other : categories.values()) {
            if (other != category) { other.locations().remove(loc.id()); }
        }
        category.locations().put(loc.id(), loc);
        locations.put(loc.id(), loc);
        setDirty();
        return loc;
    }

    public boolean removeLocation(int id) {
        TransportLocation removed = locations.remove(id);
        if (removed == null) { return false; }
        for (TransportCategory category : categories.values()) { category.locations().remove(id); }
        setDirty();
        return true;
    }

    /** Removes a category and its locations; refused for the last category (1.12.2). */
    public boolean removeCategory(int id) {
        if (categories.size() <= 1) { return false; }
        TransportCategory removed = categories.remove(id);
        if (removed == null) { return false; }
        for (int locationId : removed.locations().keySet()) { locations.remove(locationId); }
        setDirty();
        return true;
    }

    /** True while nothing was added: no location and only the untouched {@code Default} category. */
    public boolean holdsOnlyDefaults() {
        if (!locations.isEmpty() || categories.size() != 1) { return false; }
        TransportCategory only = categories.get(1);
        return only != null && only.title().equals("Default");
    }

    public OptionalLong imported1122() {
        return imported1122;
    }

    public void markImported(long stamp) {
        imported1122 = OptionalLong.of(stamp);
        setDirty();
    }

    /**
     * Replaces every category and location with those of a {@code transport.dat} compound, keeping each location's
     * compound as it is (names are not made unique). Leaves the {@code Imported1122} marker alone.
     */
    public void replaceContent(CompoundTag tag) {
        TransportRegistry loaded = fromTag(tag);
        categories.clear();
        categories.putAll(loaded.categories);
        locations.clear();
        locations.putAll(loaded.locations);
        lastId = loaded.lastId;
        setDirty();
    }

    private boolean takenByOther(String name, int ownId) {
        for (TransportLocation other : locations.values()) {
            if (other.id() != ownId && other.name().equalsIgnoreCase(name)) { return true; }
        }
        return false;
    }

    private int nextLocationId() {
        // lastId already covers every stored id: load and saveLocation both raise it to the largest id
        return ++lastId;
    }

    private static TransportRegistry fromTag(CompoundTag tag) {
        TransportRegistry reg = new TransportRegistry();
        reg.lastId = tag.getIntOr("lastID", 0);
        if (tag.contains("Imported1122")) { reg.imported1122 = OptionalLong.of(tag.getLongOr("Imported1122", 0L)); }
        ListTag list = tag.getListOrEmpty("NPCTransportCategories");
        if (!list.isEmpty()) { reg.categories.clear(); }
        // locations without an id get one after every stored id is in, so none can take a later location's id
        List<TransportLocation> unnumbered = new ArrayList<>();
        List<TransportCategory> unnumberedIn = new ArrayList<>();
        for (Tag t : list) {
            if (!(t instanceof CompoundTag entry)) { continue; }
            TransportCategory category = new TransportCategory(
                    entry.getIntOr("CategoryId", 0), entry.getStringOr("CategoryTitle", ""));
            if (reg.categories.containsKey(category.id)) {
                LOGGER.warn("Duplicate transport category id {} ignored", category.id);
                continue;
            }
            reg.categories.put(category.id, category);
            for (Tag l : entry.getListOrEmpty("CategoryLocations")) {
                if (!(l instanceof CompoundTag locTag)) { continue; }
                TransportLocation loc = new TransportLocation(locTag);
                if (loc.id() < 0) {
                    unnumbered.add(loc);
                    unnumberedIn.add(category);
                    continue;
                }
                if (reg.locations.containsKey(loc.id())) {
                    LOGGER.warn("Duplicate transport location id {} ignored ({})", loc.id(), loc.name());
                    continue;
                }
                category.locations().put(loc.id(), loc);
                reg.locations.put(loc.id(), loc);
                reg.lastId = Math.max(reg.lastId, loc.id());
            }
        }
        for (int i = 0; i < unnumbered.size(); i++) {
            TransportLocation loc = unnumbered.get(i);
            loc.setId(reg.nextLocationId());
            unnumberedIn.get(i).locations().put(loc.id(), loc);
            reg.locations.put(loc.id(), loc);
        }
        if (reg.categories.isEmpty()) { reg.categories.put(1, new TransportCategory(1, "Default")); }
        reg.setDirty(false);
        return reg;
    }

    private static CompoundTag toTag(TransportRegistry reg) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("lastID", reg.lastId);
        ListTag list = new ListTag();
        for (TransportCategory category : reg.categories.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("CategoryId", category.id);
            entry.putString("CategoryTitle", category.title());
            ListTag locs = new ListTag();
            for (TransportLocation loc : category.locations().values()) { locs.add(loc.save()); }
            entry.put("CategoryLocations", locs);
            list.add(entry);
        }
        tag.put("NPCTransportCategories", list);
        reg.imported1122.ifPresent(v -> tag.putLong("Imported1122", v));
        return tag;
    }
}
