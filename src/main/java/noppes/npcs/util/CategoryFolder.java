package noppes.npcs.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import noppes.npcs.clone.CloneStore;
import noppes.npcs.clone.CloneText;

/**
 * Files in the 1.12.2 dialog and quest layout: {@code <root>/<category>/<id>.json}, in the {@link CloneText} format. A
 * file without a top-level int {@code DataVersion} is 1.12.2 data ({@code legacy}); files written here carry the current
 * one. Reading never writes, and nothing creates the root except {@link #write}.
 */
public final class CategoryFolder {

    public static final String DATA_VERSION = "DataVersion";
    private static final String EXTENSION = ".json";

    private final Path root;

    public CategoryFolder(Path root) {
        this.root = root;
    }

    public Path root() {
        return root;
    }

    /** A file as read. {@code legacy}: the file has no int {@code DataVersion}, so it is 1.12.2 data. */
    public record Entry(String category, int id, CompoundTag data, boolean legacy) {}

    public static class ReadException extends Exception {
        private static final long serialVersionUID = 1L;

        public ReadException(String category, int id, Throwable cause) {
            super(category + "/" + id + " could not be read", cause);
        }
    }

    /** Category folder names, in {@link NpcFiles#NAME_ORDER}; empty if the root is missing. */
    public List<String> categories() {
        return NpcFiles.sortedNames(root, Files::isDirectory);
    }

    /** The folder of a category: a folder already on disk as listed, or a name {@link CloneStore#validName} accepts. */
    private Optional<Path> categoryDir(String category, boolean mustExist) {
        if (category == null) {
            return Optional.empty();
        }
        boolean onDisk = categories().contains(category);
        if (!onDisk) {
            if (mustExist) {
                return Optional.empty();
            }
            try {
                if (!CloneStore.validName(category).equals(category)) {
                    return Optional.empty();
                }
            } catch (CloneStore.InvalidNameException e) {
                return Optional.empty();
            }
        }
        return NpcFiles.child(root, category);
    }

    private Optional<Path> file(String category, int id, boolean mustExist) {
        if (id < 0) {
            return Optional.empty();
        }
        return categoryDir(category, mustExist).flatMap(dir -> NpcFiles.child(dir, id + EXTENSION));
    }

    /** The ids of the category's {@code <int>.json} files, ascending; other files are ignored. */
    public List<Integer> ids(String category) {
        Optional<Path> dir = categoryDir(category, true);
        if (dir.isEmpty()) {
            return List.of();
        }
        List<Integer> ids = new ArrayList<>();
        for (String name : NpcFiles.sortedNames(dir.get(), Files::isRegularFile)) {
            parseId(name).ifPresent(ids::add);
        }
        ids.sort(Comparator.naturalOrder());
        return ids;
    }

    /** The id of {@code <digits>.json} written without leading zeros (so it is the file {@link #read} opens). */
    private static Optional<Integer> parseId(String fileName) {
        if (!fileName.endsWith(EXTENSION)) {
            return Optional.empty();
        }
        String stem = fileName.substring(0, fileName.length() - EXTENSION.length());
        if (stem.isEmpty() || stem.length() > 10 || !stem.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return Optional.empty();
        }
        try {
            int id = Integer.parseInt(stem);
            return Integer.toString(id).equals(stem) ? Optional.of(id) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    public Entry read(String category, int id) throws ReadException {
        try {
            Path file = file(category, id, true).orElseThrow(() -> new IOException("no such file"));
            CompoundTag data = CloneText.parse(Files.readString(file, StandardCharsets.UTF_8));
            return new Entry(category, id, data, !(data.get(DATA_VERSION) instanceof IntTag));
        } catch (IOException | CloneText.ParseException | RuntimeException e) {
            throw new ReadException(category, id, e);
        }
    }

    /**
     * Writes {@code data} (a copy, with the current {@code DataVersion}) through {@code <id>.json_new}, creating the
     * category folder if needed.
     *
     * @throws IllegalArgumentException if the category is neither on disk nor a valid name, or the id is negative
     */
    public void write(String category, int id, CompoundTag data) throws IOException {
        Path file = file(category, id, false)
                .orElseThrow(() -> new IllegalArgumentException("Invalid category \"" + category + "\" or id " + id));
        CompoundTag stamped = data.copy();
        stamped.putInt(DATA_VERSION, SharedConstants.getCurrentVersion().dataVersion().version());
        Files.createDirectories(file.getParent());
        NpcFiles.writeAtomic(file, CloneText.write(stamped));
    }

    /** True if a file was deleted. */
    public boolean delete(String category, int id) {
        try {
            Optional<Path> file = file(category, id, true);
            return file.isPresent() && Files.deleteIfExists(file.get());
        } catch (IOException e) {
            return false;
        }
    }

    /** Deletes the category folder and everything in it; true if it existed and is gone. */
    public boolean deleteCategory(String category) {
        Optional<Path> dir = categoryDir(category, true);
        if (dir.isEmpty()) {
            return false;
        }
        try (Stream<Path> paths = Files.walk(dir.get())) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
