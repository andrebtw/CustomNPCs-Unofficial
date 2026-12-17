package noppes.npcs.items;

import com.mojang.serialization.Dynamic;
import java.util.Locale;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import org.jspecify.annotations.Nullable;
import noppes.npcs.clone.CloneStore;
import noppes.npcs.clone.LegacyCloneUpgrader;
import noppes.npcs.util.LegacyItems;

/**
 * Upgrades the entity data a soulstone, mob cloner or spawner entry stored as 1.12.2 wrote it ({@code LegacyItems}
 * leaves it as is until the item is used, because the upgrade needs the registries): an NPC through
 * {@link LegacyCloneUpgrader}, any other entity through the vanilla DataFixer {@code ENTITY} reference.
 */
public final class LegacyEntityData {

    private LegacyEntityData() {}

    /** The data version stored data is current at. */
    public static int currentVersion() {
        return SharedConstants.getCurrentVersion().dataVersion().version();
    }

    /** True when data written at {@code version} needs no upgrade: a later version is read as current. */
    public static boolean isCurrent(int version) {
        return version >= currentVersion();
    }

    /**
     * A new tag the current version reads, or null when {@code entity} cannot be upgraded. {@code version} is the
     * data version it was written at (0: 1.12.2's). {@code entity} is not changed.
     */
    @Nullable
    public static CompoundTag upgrade(CompoundTag entity, int version, String name, HolderLookup.Provider registries) {
        int from = version > 0 ? version : LegacyItems.LEGACY_DATA_VERSION;
        CompoundTag named = entity.copy();
        // Only 1.12.2 data is cleaned by the clone upgrader; an NPC this port wrote at a later (older than current)
        // version goes through the DataFixer from its own version like any other entity.
        if (from <= LegacyItems.LEGACY_DATA_VERSION) {
            // 1.12.2 rewrote the mod's entity ids as "minecraft:customnpcs.customnpc" and "minecraft:customnpcs:customnpc"
            named.getString("id").filter(id -> id.toLowerCase(Locale.ROOT).startsWith("minecraft:customnpcs"))
                    .ifPresent(id -> named.putString("id", id.substring("minecraft:".length())));
            if (CloneStore.entityKind(named) != CloneStore.EntityKind.NOT_NPC) {
                named.putString("id", "customnpcs:customnpc");
                CompoundTag upgraded = LegacyCloneUpgrader.upgrade(named, name, registries);
                CloneStore.cleanTags(upgraded);
                return upgraded;
            }
        }
        Tag fixed = DataFixers.getDataFixer()
                .update(References.ENTITY, new Dynamic<>(NbtOps.INSTANCE, (Tag) named), from, currentVersion())
                .getValue();
        return fixed instanceof CompoundTag tag ? tag : null;
    }
}
