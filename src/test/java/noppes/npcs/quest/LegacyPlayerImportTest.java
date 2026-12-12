package noppes.npcs.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LegacyPlayerImportTest {

    private static final UUID PLAYER = UUID.fromString("3f2a7c1e-5b4d-4e8a-9c61-0d7e2b9a4f15");

    @TempDir
    Path root;

    private Path write(Path file, long modifiedMillis) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{}");
        Files.setLastModifiedTime(file, FileTime.fromMillis(modifiedMillis));
        return file;
    }

    @Test
    void newest_file_in_the_uuid_folder_wins() throws IOException {
        Path dir = root.resolve(PLAYER.toString());
        write(dir.resolve("OldName.json"), 1_000L);
        Path newest = write(dir.resolve("NewName.json"), 2_000L);
        write(dir.resolve("Newer.json_new"), 3_000L);
        write(dir.resolve("banks").resolve("0.json"), 4_000L);
        assertEquals(Optional.of(newest), LegacyPlayerImport.findFile(root, PLAYER));
    }

    @Test
    void older_uuid_file_is_used_without_a_folder_file() throws IOException {
        Path old = write(root.resolve(PLAYER + ".json"), 1_000L);
        Files.createDirectories(root.resolve(PLAYER.toString()));
        assertEquals(Optional.of(old), LegacyPlayerImport.findFile(root, PLAYER));
    }

    @Test
    void folder_file_wins_over_the_older_uuid_file() throws IOException {
        write(root.resolve(PLAYER + ".json"), 9_000L);
        Path folder = write(root.resolve(PLAYER.toString()).resolve("Name.json"), 1_000L);
        assertEquals(Optional.of(folder), LegacyPlayerImport.findFile(root, PLAYER));
    }

    @Test
    void another_players_files_and_a_missing_root_find_nothing() throws IOException {
        write(root.resolve(UUID.randomUUID().toString()).resolve("Other.json"), 1_000L);
        assertTrue(LegacyPlayerImport.findFile(root, PLAYER).isEmpty());
        assertTrue(LegacyPlayerImport.findFile(root.resolve("missing"), PLAYER).isEmpty());
    }

    private static CompoundTag quest(int id) {
        CompoundTag q = new CompoundTag();
        q.putInt("Quest", id);
        return q;
    }

    private static ListTag list(CompoundTag entry) {
        ListTag list = new ListTag();
        list.add(entry);
        return list;
    }

    @Test
    void quest_section_reads_the_nested_and_the_top_level_form() {
        CompoundTag nested = new CompoundTag();
        CompoundTag data = new CompoundTag();
        data.put("ActiveQuests", list(quest(5)));
        nested.put("QuestData", data);
        assertEquals(Optional.of(data), LegacyPlayerImport.questSection(nested));

        CompoundTag top = new CompoundTag();
        top.put("CompletedQuests", list(quest(6)));
        CompoundTag expected = new CompoundTag();
        expected.put("CompletedQuests", list(quest(6)));
        assertEquals(Optional.of(expected), LegacyPlayerImport.questSection(top));

        CompoundTag none = new CompoundTag();
        none.putString("PlayerName", "Bob");
        assertTrue(LegacyPlayerImport.questSection(none).isEmpty());
    }
}
