package noppes.npcs.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NpcFilesTest {

    @TempDir
    Path dir;

    @Test
    void write_atomic_replaces_and_leaves_no_temp() throws IOException {
        Path file = dir.resolve("Bob.json");
        NpcFiles.writeAtomic(file, "first");
        NpcFiles.writeAtomic(file, "second");
        assertEquals("second", Files.readString(file, StandardCharsets.UTF_8));
        try (Stream<Path> files = Files.list(dir)) {
            assertTrue(files.noneMatch(p -> p.getFileName().toString().endsWith("_new")));
        }
    }

    @Test
    void child_rejects_escapes() {
        for (String bad : new String[] {"", "..", "a/b", "a\\b", "a\u0000"}) {
            assertEquals(Optional.empty(), NpcFiles.child(dir, bad), "name \"" + bad + "\"");
        }
        assertEquals(Optional.of(dir.resolve("Bob.json")), NpcFiles.child(dir, "Bob.json"));
    }

    @Test
    void sorted_names_case_then_natural() throws IOException {
        for (String n : new String[] {"b", "Bob", "bob", "a"}) {
            Files.writeString(dir.resolve(n), "x");
        }
        assertEquals(List.of("a", "b", "Bob", "bob"), NpcFiles.sortedNames(dir, Files::isRegularFile));
        assertEquals(List.of(), NpcFiles.sortedNames(dir.resolve("missing"), p -> true));
    }

    @Test
    void read_legacy_dat_round_trip() throws IOException {
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        tag.putInt("Money", 42);
        tag.putString("Name", "Bob");
        Path file = dir.resolve("bank.dat");
        net.minecraft.nbt.NbtIo.writeCompressed(tag, file);
        assertEquals(Optional.of(tag), NpcFiles.readLegacyDat(file));
    }

    @Test
    void dat_old_used_when_main_is_corrupt() throws IOException {
        net.minecraft.nbt.CompoundTag old = new net.minecraft.nbt.CompoundTag();
        old.putString("From", "old");
        Path file = dir.resolve("transport.dat");
        Files.write(file, new byte[] {9, 8, 7, 6, 5, 4, 3, 2, 1, 0});
        net.minecraft.nbt.NbtIo.writeCompressed(old, dir.resolve("transport.dat_old"));
        assertEquals(Optional.of(old), NpcFiles.readLegacyDat(file));
    }

    @Test
    void missing_dat_is_empty() {
        assertEquals(Optional.empty(), NpcFiles.readLegacyDat(dir.resolve("none.dat")));
    }

    @Test
    void corrupt_dat_without_old_is_empty() throws IOException {
        Path file = dir.resolve("bank.dat");
        Files.write(file, new byte[] {9, 8, 7, 6, 5, 4, 3, 2, 1, 0});
        assertEquals(Optional.empty(), NpcFiles.readLegacyDat(file));
    }
}
