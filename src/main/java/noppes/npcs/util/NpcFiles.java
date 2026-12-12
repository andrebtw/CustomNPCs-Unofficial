package noppes.npcs.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import noppes.npcs.CustomNpcs;

/** File helpers shared by the clone, dialog and quest stores. */
public final class NpcFiles {

    /** Case-insensitive, then natural, so {@code Bob} precedes {@code bob}. */
    public static final Comparator<String> NAME_ORDER =
            String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());

    private NpcFiles() {}

    /** Writes {@code text} (UTF-8) through {@code <file>_new}, then moves it over {@code file}, atomically where supported. */
    public static void writeAtomic(Path file, String text) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + "_new");
        Files.writeString(temp, text, StandardCharsets.UTF_8);
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** {@code dir/name} if {@code name} is a plain file name that stays a direct child of {@code dir}, else empty. */
    public static Optional<Path> child(Path dir, String name) {
        if (name.isEmpty() || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf('\0') >= 0) {
            return Optional.empty();
        }
        Path base = dir.normalize();
        Path file = base.resolve(name).normalize();
        return file.startsWith(base) && !file.equals(base) && base.equals(file.getParent())
                ? Optional.of(file) : Optional.empty();
    }

    /** File names in {@code dir} that pass {@code filter}, in {@link #NAME_ORDER}; empty if {@code dir} is missing. */
    public static List<String> sortedNames(Path dir, Predicate<Path> filter) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(filter).forEach(p -> names.add(p.getFileName().toString()));
        } catch (IOException e) {
            return List.of();
        }
        names.sort(NAME_ORDER);
        return names;
    }

    /**
     * Reads a 1.12.2 gzip NBT {@code .dat} file. When it is missing or unreadable, tries {@code <file>_old} (the
     * 1.12.2 {@code .dat_old} backup) and logs the fallback; empty if neither reads. Never writes.
     */
    public static Optional<CompoundTag> readLegacyDat(Path file) {
        Optional<CompoundTag> main = readCompressedOrEmpty(file);
        if (main.isPresent()) {
            return main;
        }
        Path old = file.resolveSibling(file.getFileName() + "_old");
        Optional<CompoundTag> backup = readCompressedOrEmpty(old);
        if (backup.isPresent()) {
            CustomNpcs.LOGGER.warn("{} is missing or unreadable; using {}", file, old);
        }
        return backup;
    }

    private static Optional<CompoundTag> readCompressedOrEmpty(Path file) {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()));
        } catch (IOException | RuntimeException e) {
            CustomNpcs.LOGGER.warn("Could not read legacy file {}", file, e);
            return Optional.empty();
        }
    }
}
