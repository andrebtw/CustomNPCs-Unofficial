package noppes.npcs.quest;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import noppes.npcs.clone.CloneText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QuestRegistryTest {

    @TempDir
    Path temp;

    private Path root() {
        return temp.resolve("quests");
    }

    /** Writes a 1.12.2 quest file (no {@code DataVersion}) with {@code title}. */
    private Path legacy(String category, String file, String title) throws IOException {
        CompoundTag tag = new CompoundTag();
        tag.putString("Title", title);
        tag.putInt("QuestCompletion", 1);
        Path dir = Files.createDirectories(root().resolve(category));
        Path path = dir.resolve(file);
        Files.writeString(path, CloneText.write(tag), StandardCharsets.UTF_8);
        return path;
    }

    private QuestRegistry loaded() {
        QuestRegistry registry = new QuestRegistry(root());
        registry.load(RegistryAccess.EMPTY);
        return registry;
    }

    @Test
    void loads_categories_and_ids() throws IOException {
        legacy("A", "1.json", "One");
        legacy("A", "2.json", "Two");
        legacy("B", "5.json", "Five");
        Files.writeString(root().resolve("A/notes.txt"), "not a quest");
        legacy("A", "x.json", "Not an id");
        QuestRegistry registry = loaded();
        assertNotNull(registry.get(5));
        assertEquals("B", registry.get(5).category);
        assertEquals("One", registry.get(1).title());
        assertTrue(registry.categories().contains("A"));
        assertTrue(registry.categories().contains("B"));
        assertTrue(registry.all().stream().noneMatch(q -> q.title().equals("Not an id")));
        assertTrue(registry.exists(2));
        assertFalse(registry.exists(3));
    }

    @Test
    void duplicate_id_first_sorted_wins() throws IOException {
        legacy("b", "3.json", "B");
        legacy("a", "3.json", "A");
        assertEquals("A", loaded().get(3).title());
    }

    @Test
    void malformed_files_fail_alone() throws IOException {
        Files.createDirectories(root().resolve("A"));
        Files.writeString(root().resolve("A/1.json"), "{\"Title\": ");
        legacy("A", "2.json", "Good");
        QuestRegistry registry = loaded();
        assertNotNull(registry.get(2));
        assertNull(registry.get(1));
    }

    @Test
    void save_allocates_next_id_and_writes_native() throws Exception {
        Path one = legacy("A", "1.json", "One");
        legacy("A", "5.json", "Five");
        byte[] before = Files.readAllBytes(one);
        QuestRegistry registry = loaded();
        assertArrayEquals(before, Files.readAllBytes(one), "loading never rewrites a 1.12.2 file");

        CompoundTag fresh = new CompoundTag();
        fresh.putString("Title", "Fresh");
        Quest saved = registry.save("A", Quest.load(-1, "A", fresh));
        assertEquals(6, saved.id);
        assertEquals("A", saved.category);
        assertEquals(saved, registry.get(6));
        CompoundTag written = CloneText.parse(Files.readString(root().resolve("A/6.json"), StandardCharsets.UTF_8));
        assertEquals(SharedConstants.getCurrentVersion().dataVersion().version(), written.getIntOr("DataVersion", -1));
        assertEquals("Fresh", written.getStringOr("Title", ""));
    }

    @Test
    void by_title_ignores_case_lowest_id_first() throws IOException {
        legacy("A", "7.json", "Hunt");
        legacy("B", "4.json", "hunt");
        assertEquals(4, loaded().byTitle("HUNT").id);
    }

    @Test
    void delete_removes_file_and_entry() throws IOException {
        Path file = legacy("A", "1.json", "One");
        QuestRegistry registry = loaded();
        assertTrue(registry.delete(1));
        assertNull(registry.get(1));
        assertFalse(Files.exists(file));
        assertFalse(registry.delete(1));
    }

    @Test
    void loading_creates_no_folder() {
        loaded();
        assertFalse(Files.exists(root()));
    }
}
