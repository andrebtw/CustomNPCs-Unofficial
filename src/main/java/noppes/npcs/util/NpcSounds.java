package noppes.npcs.util;

import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

/** Sounds named by id in NPC data (1.12.2 {@code DataRanged.getSoundEvent} with the packet fallback). */
public final class NpcSounds {

    private NpcSounds() {}

    /**
     * The sound for {@code id}: the registered event, or a direct one for ids only a resource pack knows
     * (1.12.2 sent those by name). Null for an empty or malformed id.
     */
    @Nullable
    public static SoundEvent byId(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        Identifier location = Identifier.tryParse(id);
        if (location == null) {
            return null;
        }
        return BuiltInRegistries.SOUND_EVENT.getOptional(location).orElseGet(() -> SoundEvent.createVariableRangeEvent(location));
    }

    /** Plays {@code id} at a position for everyone nearby; nothing for an empty or malformed id. */
    public static void play(Level level, double x, double y, double z, @Nullable String id, SoundSource source,
            float volume, float pitch) {
        SoundEvent sound = byId(id);
        if (sound != null) {
            level.playSound(null, x, y, z, sound, source, volume, pitch);
        }
    }
}
