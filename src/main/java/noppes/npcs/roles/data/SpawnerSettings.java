package noppes.npcs.roles.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.Entity;

/**
 * One spawner set, alive or dead (1.12.2 {@code NPCSpawnerSetting}). Keys: {@code SpawnType} (0 one-by-one, 1 all,
 * 2 random), {@code Offset} (int[3]), {@code DespawnOnTargetLost}, {@code DataEntitys} (the {@link SpawnerEntry}s, at
 * most {@link #MAX_ENTRIES}) and {@code SpawnMaximum} (read and kept; 1.12.2 used it nowhere). The entities spawned
 * from the set and the one-by-one position are live state, never saved.
 */
public final class SpawnerSettings {

    public static final int MAX_ENTRIES = 7;

    public int spawnType;
    public final int[] offset = new int[3];
    public boolean despawnOnTargetLost = true;
    public int maximum = 10;
    /** The next one-by-one slot (1.12.2 {@code number}). */
    public int number;
    final List<SpawnerEntry> entries = new ArrayList<>();
    /** The entities spawned from this set that the spawner tracks. */
    public final List<Entity> spawned = new ArrayList<>();

    public List<SpawnerEntry> entries() {
        return Collections.unmodifiableList(entries);
    }

    /** Adds an entry unless the set is full; true if added. */
    public boolean add(SpawnerEntry entry) {
        if (entries.size() >= MAX_ENTRIES) {
            return false;
        }
        entries.add(entry);
        return true;
    }

    /** The entry in {@code slot}, or null. */
    @Nullable
    public SpawnerEntry get(int slot) {
        return slot >= 0 && slot < entries.size() ? entries.get(slot) : null;
    }

    /** 1.12.2 {@code clear}: no entries, no offset, one-by-one, despawn on target lost. */
    public void clear() {
        entries.clear();
        offset[0] = 0;
        offset[1] = 0;
        offset[2] = 0;
        spawnType = 0;
        despawnOnTargetLost = true;
    }

    /** Reads the current form; as 1.12.2, an absent number or flag is 0 or false ({@code SpawnMaximum}: 10). */
    public void load(CompoundTag tag) {
        clear();
        maximum = tag.getIntOr("SpawnMaximum", 10);
        spawnType = tag.getIntOr("SpawnType", 0);
        despawnOnTargetLost = tag.getBooleanOr("DespawnOnTargetLost", false);
        setOffset(tag.getIntArray("Offset").orElse(new int[0]));
        loadEntries(tag.getListOrEmpty("DataEntitys"));
    }

    /** Sets the offset from up to three values (1.12.2: missing values stay 0). */
    public void setOffset(int[] values) {
        for (int k = 0; k < 3 && k < values.length; k++) {
            offset[k] = values[k];
        }
    }

    /** Adds the compounds of {@code list} as entries, up to {@link #MAX_ENTRIES}. */
    public void loadEntries(ListTag list) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) instanceof CompoundTag entry && !add(SpawnerEntry.load(entry))) {
                break;
            }
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("SpawnType", spawnType);
        tag.putIntArray("Offset", offset.clone());
        tag.putBoolean("DespawnOnTargetLost", despawnOnTargetLost);
        tag.putInt("SpawnMaximum", maximum);
        ListTag list = new ListTag();
        for (SpawnerEntry entry : entries) {
            list.add(entry.save());
        }
        tag.put("DataEntitys", list);
        return tag;
    }
}
