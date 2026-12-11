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
}
