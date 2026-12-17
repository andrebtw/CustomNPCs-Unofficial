package noppes.npcs.roles.data;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.storage.TagValueInput;
import noppes.npcs.CustomNpcs;
import noppes.npcs.clone.CloneStore;
import noppes.npcs.items.LegacyEntityData;

/**
 * One spawner entry (1.12.2 {@code JobSpawnerCloneData} / {@code JobSpawnerNbtData}): a clone {@code {tab, name}} read
 * from the {@link CloneStore}, or an entity compound kept as it was read. An entity compound marked with a
 * {@code DataVersion} before the current one (1.12.2's 1343, set by the clone upgrade) is upgraded when it spawns,
 * through {@link LegacyEntityData}; one without a {@code DataVersion} is read as current data. {@code count} (1..7) is
 * how many entities a turn spawns; 1.12.2 never saved it, so a loaded entry spawns one.
 */
public final class SpawnerEntry {

    private static final String DATA_VERSION = "DataVersion";

    /** The clone tab, or -1 for an entity entry. */
    private final int tab;
    private final String name;
    private final CompoundTag entity;
    private int count = 1;
    /** The entity data to spawn, made once; the clone file is read at the first spawn. */
    @Nullable
    private CompoundTag spawnData;
    private boolean warned;

    private SpawnerEntry(int tab, String name, CompoundTag entity) {
        this.tab = tab;
        this.name = name;
        this.entity = entity;
    }

    /** A clone entry: 1.12.2 {@code {tab: int, name: string}}; anything else is an entity compound. */
    public static SpawnerEntry load(CompoundTag tag) {
        if (tag.get("tab") instanceof IntTag tabTag && tag.get("name") instanceof StringTag nameTag) {
            return new SpawnerEntry(tabTag.value(), nameTag.value(), new CompoundTag());
        }
        return new SpawnerEntry(-1, "", tag.copy());
    }

    public boolean isClone() {
        return tab >= 0;
    }

    public int tab() {
        return tab;
    }

    public String name() {
        return name;
    }

    /** The entity compound as read (a copy); empty for a clone entry. */
    public CompoundTag entity() {
        return entity.copy();
    }

    public int count() {
        return count;
    }

    public void setCount(int count) {
        this.count = Math.max(1, Math.min(7, count));
    }

    /** The entry as 1.12.2 wrote it: {@code {tab, name}} for a clone, else the entity compound as read. */
    public CompoundTag save() {
        if (!isClone()) {
            return entity.copy();
        }
        CompoundTag tag = new CompoundTag();
        tag.putInt("tab", tab);
        tag.putString("name", name);
        return tag;
    }

    /**
     * A new entity of this entry in {@code level}, not yet added (a new UUID, no position, riders or identity), or null
     * when the clone cannot be read or the data makes no entity (logged once per entry).
     */
    @Nullable
    public Entity create(ServerLevel level) {
        if (spawnData == null) {
            spawnData = spawnData(level);
            if (spawnData == null) {
                return null;
            }
        }
        CompoundTag data = spawnData.copy();
        Entity created = EntityType.create(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data),
                level, EntitySpawnReason.MOB_SUMMONED).orElse(null);
        if (created == null) {
            warn("makes no entity");
        }
        return created;
    }

    @Nullable
    private CompoundTag spawnData(ServerLevel level) {
        CompoundTag data;
        try {
            data = isClone() ? cloneData(level) : entityData(level);
        } catch (CloneStore.ReadException | RuntimeException e) {
            warn("cannot be read: " + e);
            return null;
        }
        if (data == null) {
            warn("cannot be upgraded");
            return null;
        }
        CloneStore.cleanTags(data);
        data.remove("Passengers");
        return data;
    }

    @Nullable
    private CompoundTag cloneData(ServerLevel level) throws CloneStore.ReadException {
        CloneStore.CloneFile file = CloneStore.of(level.getServer()).read(tab, name);
        if (file.legacy()) {
            return LegacyEntityData.upgrade(file.data(), 0, file.name(), level.registryAccess());
        }
        CompoundTag data = file.data().copy();
        data.remove(DATA_VERSION);
        if (CloneStore.entityKind(data) != CloneStore.EntityKind.NOT_NPC) {
            data.putString("id", "customnpcs:customnpc");
        }
        return data;
    }

    @Nullable
    private CompoundTag entityData(ServerLevel level) {
        int version = entity.getIntOr(DATA_VERSION, 0);
        CompoundTag data = entity.copy();
        data.remove(DATA_VERSION);
        if (version == 0 || LegacyEntityData.isCurrent(version)) {
            return data;
        }
        return LegacyEntityData.upgrade(data, version, entity.getStringOr("id", "?"), level.registryAccess());
    }

    private void warn(String problem) {
        if (!warned) {
            warned = true;
            CustomNpcs.LOGGER.warn("Spawner entry {} {}", describe(), problem);
        }
    }

    private String describe() {
        return isClone() ? "clone \"" + name + "\" in tab " + tab : "entity " + entity.getStringOr("id", "?");
    }
}
