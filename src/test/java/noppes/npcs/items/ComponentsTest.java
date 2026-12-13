package noppes.npcs.items;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Codec;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** The item data components round-trip through their codecs (stage 2d-5). */
class ComponentsTest {

    private static <T> T roundTrip(Codec<T> codec, T value) {
        Tag tag = codec.encodeStart(NbtOps.INSTANCE, value).getOrThrow();
        return codec.parse(NbtOps.INSTANCE, tag).getOrThrow();
    }

    private static CompoundTag pig() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:pig");
        tag.putFloat("Health", 7.5f);
        return tag;
    }

    @Test
    void soulstoneWithAndWithoutOptionals() {
        SoulstoneData full = new SoulstoneData(pig(), 1343, "entity.minecraft.pig.name",
                Optional.of("Piggy"), Optional.of("a,b"));
        assertEquals(full, roundTrip(SoulstoneData.CODEC, full));
        SoulstoneData bare = new SoulstoneData(pig(), 1343, "entity.minecraft.pig.name",
                Optional.empty(), Optional.empty());
        assertEquals(bare, roundTrip(SoulstoneData.CODEC, bare));
    }

    @Test
    void soulstoneUses1122TagKeys() {
        SoulstoneData data = new SoulstoneData(pig(), 1343, "x", Optional.of("d"), Optional.of("e"));
        CompoundTag tag = (CompoundTag) SoulstoneData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
        for (String key : new String[] {"Entity", "DataVersion", "Name", "DisplayName", "ExtraText"}) {
            assertTrue(tag.contains(key), key);
        }
    }

    @Test
    void clonerServerAndEmbeddedForms() {
        ClonerSettings server = new ClonerSettings("Bob", 3, true, Optional.empty(), 0);
        assertEquals(server, roundTrip(ClonerSettings.CODEC, server));
        ClonerSettings embedded = new ClonerSettings("Pig", 0, false, Optional.of(pig()), 1343);
        assertEquals(embedded, roundTrip(ClonerSettings.CODEC, embedded));
        // Defaults are not written, so each form is checked for its own non-default keys.
        CompoundTag serverTag = (CompoundTag) ClonerSettings.CODEC.encodeStart(NbtOps.INSTANCE, server).getOrThrow();
        for (String key : new String[] {"Name", "Tab", "isServerClone"}) {
            assertTrue(serverTag.contains(key), key);
        }
        CompoundTag tag = (CompoundTag) ClonerSettings.CODEC.encodeStart(NbtOps.INSTANCE, embedded).getOrThrow();
        for (String key : new String[] {"Name", "EntityNBT", "DataVersion"}) {
            assertTrue(tag.contains(key), key);
        }
    }

    @Test
    void patherTargetKeepsUuidAndDimension() {
        PatherTarget target = new PatherTarget(UUID.fromString("12345678-1234-5678-9abc-def012345678"), Level.NETHER);
        assertEquals(target, roundTrip(PatherTarget.CODEC, target));
    }
}
