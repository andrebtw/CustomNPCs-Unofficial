package noppes.npcs.clone;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CloneStoreTest {

    @TempDir
    Path temp;

    private CloneStore store() {
        return new CloneStore(temp.resolve("clones"));
    }

    private static CompoundTag sample() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Name", "Gate Guard");
        tag.putInt("Level", 3);
        return tag;
    }

    @Test
    void write_then_read_round_trips() throws Exception {
        CloneStore store = store();
        store.write(1, "Gate Guard", sample());
        Path file = temp.resolve("clones/1/Gate Guard.json");
        assertTrue(Files.isRegularFile(file));
        assertFalse(Files.exists(temp.resolve("clones/1/Gate Guard.json_new")));
        CloneStore.CloneFile read = store.read(1, "Gate Guard");
        assertEquals("Gate Guard", read.name());
        assertEquals(1, read.tab());
        assertFalse(read.legacy());
        assertEquals("Gate Guard", read.data().getStringOr("Name", ""));
        assertEquals(SharedConstants.getCurrentVersion().dataVersion().version(),
                read.data().getIntOr("DataVersion", -1));
    }

    @Test
    void file_without_data_version_is_legacy() throws Exception {
        Path dir = Files.createDirectories(temp.resolve("clones/1"));
        Path file = dir.resolve("Old.json");
        Files.writeString(file, "{\n\t\"Name\": \"Old\"\n}");
        byte[] before = Files.readAllBytes(file);
        CloneStore.CloneFile read = store().read(1, "Old");
        assertTrue(read.legacy());
        assertEquals("Old", read.data().getStringOr("Name", ""));
        assertArrayEquals(before, Files.readAllBytes(file));
    }

    @Test
    void rejects_names_that_escape_the_root() throws Exception {
        String[] bad = {"", ".", "..", "../x", "a/b", "a\\b", "c:x", "a\u0000", "x".repeat(65)};
        CloneStore store = store();
        for (String name : bad) {
            assertThrows(CloneStore.InvalidNameException.class, () -> CloneStore.validName(name), "validName " + name);
            assertThrows(CloneStore.InvalidNameException.class, () -> store.write(1, name, sample()), "write " + name);
            assertThrows(CloneStore.ReadException.class, () -> store.read(1, name), "read " + name);
            assertFalse(store.delete(1, name), "delete " + name);
        }
        assertEquals("Bob (2)", CloneStore.validName("Bob (2)"));
        assertEquals("Bob", CloneStore.validName("§aBob"));
        assertEquals("x".repeat(64), CloneStore.validName("x".repeat(64)));
        try (Stream<Path> files = Files.walk(temp)) {
            assertTrue(files.noneMatch(Files::isRegularFile), "nothing written");
        }
    }

    @Test
    void rejects_windows_device_names() throws Exception {
        String[] bad = {"CON", "con", "Prn", "aux", "NUL", "COM1", "com9", "LPT1", "lpt9", "con.txt", "NUL.json",
                "§aCON", "Com3.tar.gz"};
        CloneStore store = store();
        for (String name : bad) {
            assertThrows(CloneStore.InvalidNameException.class, () -> CloneStore.validName(name), "validName " + name);
            assertThrows(CloneStore.InvalidNameException.class, () -> store.write(1, name, sample()), "write " + name);
        }
        for (String good : new String[] {"Conan", "COM10", "LPT0", "COM", "nul_", "Aux Guard", "context.txt"}) {
            assertEquals(good, CloneStore.validName(good), good);
        }
        try (Stream<Path> files = Files.walk(temp)) {
            assertTrue(files.noneMatch(Files::isRegularFile), "nothing written");
        }
    }

    @Test
    void rejects_leading_and_trailing_whitespace() throws Exception {
        for (String name : new String[] {" Bob", "Bob ", "  ", "§a Bob", "Bob §a", "Bob\t"}) {
            CloneStore.InvalidNameException e = assertThrows(CloneStore.InvalidNameException.class,
                    () -> CloneStore.validName(name), "validName '" + name + "'");
            assertEquals("Invalid clone name \"" + name + "\"", e.getMessage());
            assertThrows(CloneStore.InvalidNameException.class, () -> store().write(1, name, sample()), name);
        }
        assertEquals("Gate Guard", CloneStore.validName("Gate Guard"));
    }

    @Test
    void file_rejects_empty_and_escaping_names() {
        CloneStore store = store();
        assertEquals(null, store.file(1, ""));
        assertEquals(null, store.file(1, "a/b"));
        assertEquals(temp.resolve("clones").resolve("1").resolve("Bob.json"), store.file(1, "Bob"));
    }

    @Test
    void list_and_delete() throws Exception {
        CloneStore store = store();
        store.write(2, "beta", sample());
        store.write(2, "Alpha", sample());
        assertEquals(List.of("Alpha", "beta"), store.list(2));
        assertEquals(List.of(), store.list(5));
        assertTrue(store.delete(2, "Alpha"));
        assertFalse(store.delete(2, "Alpha"));
        assertEquals(List.of("beta"), store.list(2));
    }

    @Test
    void case_collision_prefers_exact() throws IOException {
        Path dir = Files.createDirectories(temp.resolve("clones/3"));
        Files.writeString(dir.resolve("Bob.json"), "{}");
        Assumptions.assumeTrue(!Files.exists(dir.resolve("bob.json")), "case-insensitive file system");
        Files.writeString(dir.resolve("bob.json"), "{}");
        Assumptions.assumeTrue(Files.list(dir).count() == 2, "case-insensitive file system");
        CloneStore store = store();
        assertEquals(List.of("Bob", "bob"), store.list(3));
        assertEquals(Optional.of("bob"), store.resolve(3, "bob"));
        assertEquals(Optional.of("Bob"), store.resolve(3, "BOB"));
        assertEquals(Optional.empty(), store.resolve(3, "Bo_b"));
    }

    @Test
    void resolve_applies_underscore_and_percent_rules() throws Exception {
        CloneStore store = store();
        store.write(1, "Gate Guard", sample());
        assertEquals(Optional.of("Gate Guard"), store.resolve(1, "gate_guard"));
        assertEquals(Optional.of("Gate Guard"), store.resolve(1, "GATE%GUARD"));
        assertEquals(Optional.empty(), store.resolve(1, "Gate"));
        assertEquals(Optional.empty(), store.resolve(1, "../1/Gate Guard"));
    }

    @Test
    void resolve_over_listed_names() {
        List<String> names = List.of("Bob", "bob", "Gate Guard");
        assertEquals(Optional.of("bob"), CloneStore.resolve(names, "bob"));
        assertEquals(Optional.of("Bob"), CloneStore.resolve(names, "BOB"));
        assertEquals(Optional.of("Gate Guard"), CloneStore.resolve(names, "gate_guard"));
        assertEquals(Optional.of("Gate Guard"), CloneStore.resolve(names, "GATE%GUARD"));
        assertEquals(Optional.empty(), CloneStore.resolve(names, "Gate"));
        assertEquals(Optional.empty(), CloneStore.resolve(List.of(), "Bob"));
    }

    @Test
    void entity_kind_by_id() {
        assertEquals(CloneStore.EntityKind.NPC, kind(null));
        assertEquals(CloneStore.EntityKind.NPC, kind("customnpcs:customnpc"));
        assertEquals(CloneStore.EntityKind.NPC, kind("customnpcs.CustomNpc"));
        for (String model : new String[] {"customnpcs:npchumanmale", "customnpcs.npcvillager", "customnpcs:npcorcfmale",
                "customnpcs:customnpcalex", "customnpcs:customnpc64x32", "customnpcs:npcgolem"}) {
            assertEquals(CloneStore.EntityKind.LEGACY_MODEL, kind(model), model);
        }
        for (String other : new String[] {"minecraft:zombie", "Zombie", "othermod:npc", "customnpcs:customnpcprojectile",
                "customnpcs:customnpcchairmount", ""}) {
            assertEquals(CloneStore.EntityKind.NOT_NPC, kind(other), other);
        }
    }

    /** The kind of a tag with {@code id} (none if null); the same before and after {@link CloneStore#cleanTags}. */
    private static CloneStore.EntityKind kind(String id) {
        CompoundTag tag = new CompoundTag();
        if (id != null) {
            tag.putString("id", id);
        }
        CloneStore.EntityKind raw = CloneStore.entityKind(tag);
        CloneStore.cleanTags(tag);
        assertEquals(raw, CloneStore.entityKind(tag), "kind after cleanTags of " + id);
        return raw;
    }

    @Test
    void malformed_file_fails_alone() throws Exception {
        Path dir = Files.createDirectories(temp.resolve("clones/4"));
        Files.writeString(dir.resolve("Good.json"), "{\n\t\"a\": 1\n}");
        Files.writeString(dir.resolve("Bad.json"), "{\"a\": ");
        CloneStore store = store();
        CloneStore.ReadException e = assertThrows(CloneStore.ReadException.class, () -> store.read(4, "Bad"));
        assertEquals("Clone \"Bad\" could not be read", e.getMessage());
        assertEquals(List.of("Bad", "Good"), store.list(4));
        assertEquals(1, store.read(4, "Good").data().getIntOr("a", 0));
    }

    @Test
    void missing_clone_fails_to_read() {
        assertThrows(CloneStore.ReadException.class, () -> store().read(1, "Nobody"));
    }

    @Test
    void old_odd_name_on_disk_reads_and_deletes() throws Exception {
        Path dir = Files.createDirectories(temp.resolve("clones/6"));
        Files.writeString(dir.resolve("Odd!Name.json"), "{\n\t\"a\": 1\n}");
        CloneStore store = store();
        assertThrows(CloneStore.InvalidNameException.class, () -> CloneStore.validName("Odd!Name"));
        assertThrows(CloneStore.InvalidNameException.class, () -> store.write(6, "Odd!Name", sample()));
        assertEquals(1, store.read(6, "Odd!Name").data().getIntOr("a", 0));
        assertEquals(Optional.of("Odd!Name"), store.resolve(6, "odd!name"));
        assertTrue(store.delete(6, "Odd!Name"));
        assertFalse(Files.exists(dir.resolve("Odd!Name.json")));
    }

    @Test
    void clean_tags_drops_position_and_identity() {
        CompoundTag tag = new CompoundTag();
        for (String key : List.of("Pos", "Motion", "Rotation", "UUID", "UUIDMost", "UUIDLeast", "Riding",
                "StartPosNew", "StartPos", "HomeDimension", "HomeDimensionId", "MovingPathNew", "leash", "fall_distance",
                "Fire", "HurtTime", "last_hurt_by_player", "last_hurt_by_player_memory_time", "last_hurt_by_mob",
                "ticks_since_last_hurt_by_mob")) {
            tag.put(key, new ListTag());
        }
        tag.putInt("ItemGiverId", 7);
        tag.putInt("TransporterId", 9);
        tag.putString("Keep", "me");
        tag.putString("id", "customnpcs.CustomNpc");
        CompoundTag role = new CompoundTag();
        role.putInt("TransporterId", 4);
        role.putInt("Other", 1);
        tag.put("TransformRole", role);
        CompoundTag job = new CompoundTag();
        job.putInt("ItemGiverId", 4);
        tag.put("TransformJob", job);
        CompoundTag ai = new CompoundTag();
        ai.put("StartPosNew", new ListTag());
        ai.put("StartPos", new ListTag());
        ai.put("MovingPathNew", new ListTag());
        ai.putInt("Other", 2);
        tag.put("TransformAI", ai);

        CloneStore.cleanTags(tag);

        for (String key : List.of("Pos", "Motion", "Rotation", "UUID", "UUIDMost", "UUIDLeast", "Riding",
                "StartPosNew", "StartPos", "HomeDimension", "HomeDimensionId", "MovingPathNew", "leash", "fall_distance",
                "Fire", "HurtTime", "last_hurt_by_player", "last_hurt_by_player_memory_time", "last_hurt_by_mob",
                "ticks_since_last_hurt_by_mob")) {
            assertFalse(tag.contains(key), key);
        }
        assertEquals(0, tag.getIntOr("ItemGiverId", -9));
        assertEquals(-1, tag.getIntOr("TransporterId", -9));
        assertEquals("me", tag.getStringOr("Keep", ""));
        assertEquals("customnpcs:CustomNpc", tag.getStringOr("id", ""));
        assertEquals(-1, tag.getCompoundOrEmpty("TransformRole").getIntOr("TransporterId", -9));
        assertEquals(1, tag.getCompoundOrEmpty("TransformRole").getIntOr("Other", -9));
        assertEquals(0, tag.getCompoundOrEmpty("TransformJob").getIntOr("ItemGiverId", -9));
        CompoundTag cleanedAi = tag.getCompoundOrEmpty("TransformAI");
        assertFalse(cleanedAi.contains("StartPosNew") || cleanedAi.contains("StartPos")
                || cleanedAi.contains("MovingPathNew"));
        assertEquals(2, cleanedAi.getIntOr("Other", -9));
    }

    @Test
    void clean_tags_leaves_absent_ids_absent() {
        CompoundTag tag = new CompoundTag();
        CloneStore.cleanTags(tag);
        assertFalse(tag.contains("ItemGiverId"));
        assertFalse(tag.contains("TransporterId"));
        assertFalse(tag.contains("TransformRole"));
    }

    @Test
    void clean_tags_strips_spawner_keys_from_neoforge_data() {
        CompoundTag neo = new CompoundTag();
        neo.putString("NpcSpawnerId", "abc");
        neo.putInt("NpcSpawnerSlot", 2);
        neo.putBoolean("NpcSpawnerDead", false);
        neo.putIntArray("NpcSpawnerOwner", new int[] {1, 2, 3, 4});
        neo.putString("Other", "kept");
        CompoundTag tag = new CompoundTag();
        tag.put("NeoForgeData", neo);
        CloneStore.cleanTags(tag);
        CompoundTag after = tag.getCompoundOrEmpty("NeoForgeData");
        for (String key : List.of("NpcSpawnerId", "NpcSpawnerSlot", "NpcSpawnerDead", "NpcSpawnerOwner")) {
            assertFalse(after.contains(key), key + " is stripped");
        }
        assertEquals("kept", after.getStringOr("Other", ""), "other persistent data stays");
    }
}
