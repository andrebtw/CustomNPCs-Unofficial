package noppes.npcs.clone;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import noppes.npcs.command.CmdNpc;

/**
 * Clone files in the 1.12.2 layout: {@code <root>/<tab>/<name>.json}, in the {@link CloneText} format. A file without
 * a top-level int {@code DataVersion} is 1.12.2 data ({@code legacy}); files written here carry the current one.
 * Nothing here rewrites a file it reads.
 */
public final class CloneStore {

    static final String DATA_VERSION = "DataVersion";
    private static final String EXTENSION = ".json";
    private static final int MAX_NAME = 64;

    /** Order of {@link #list}: case-insensitive, then natural, so {@code Bob} precedes {@code bob}. */
    private static final Comparator<String> ORDER = String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());

    private final Path root;

    public CloneStore(Path root) {
        this.root = root;
    }

    public static CloneStore of(MinecraftServer server) {
        return new CloneStore(server.getWorldPath(LevelResource.ROOT).resolve("customnpcs/clones"));
    }

    /** A clone file as read. {@code legacy}: the file has no {@code DataVersion}, so it is 1.12.2 data. */
    public record CloneFile(String name, int tab, CompoundTag data, boolean legacy) {

        /**
         * The entity data to spawn from, as a new tag: {@code data} as it is when native, upgraded by
         * {@link LegacyCloneUpgrader} (which logs what it drops) when legacy.
         */
        public CompoundTag entityData(HolderLookup.Provider registries) {
            return legacy ? LegacyCloneUpgrader.upgrade(data, name, registries) : data.copy();
        }
    }

    public static class InvalidNameException extends Exception {
        private static final long serialVersionUID = 1L;

        public InvalidNameException(String name) {
            super("Invalid clone name \"" + name + "\"");
        }
    }

    public static class ReadException extends Exception {
        private static final long serialVersionUID = 1L;

        public ReadException(String name, Throwable cause) {
            super("Clone \"" + name + "\" could not be read", cause);
        }
    }

    // ---- names ----

    /**
     * Windows device names: a file named one of these, with or without an extension, is the device, not a file.
     */
    private static final Pattern DEVICE_NAME =
            Pattern.compile("(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?", Pattern.CASE_INSENSITIVE);

    /**
     * Colour codes ({@code §x}) are stripped first. The rest must be 1 to 64 letters, digits, spaces and
     * {@code _ - . ' ( )}, must not start or end with a space, and must not be {@code .}, {@code ..} or a Windows
     * device name ({@code CON}, {@code COM1}, {@code con.txt}...). Returns the stripped name.
     */
    public static String validName(String raw) throws InvalidNameException {
        if (raw == null) {
            throw new InvalidNameException("");
        }
        String name = stripColours(raw);
        if (name.isEmpty() || name.length() > MAX_NAME || name.equals(".") || name.equals("..")
                || !name.equals(name.strip()) || DEVICE_NAME.matcher(name).matches()) {
            throw new InvalidNameException(raw);
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!Character.isLetterOrDigit(c) && " _-.'()".indexOf(c) < 0) {
                throw new InvalidNameException(raw);
            }
        }
        return name;
    }

    private static String stripColours(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '§' && i + 1 < raw.length() && "0123456789abcdefklmnorABCDEFKLMNOR".indexOf(raw.charAt(i + 1)) >= 0) {
                i++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    // ---- files ----

    private Path tabDir(int tab) {
        return root.resolve(Integer.toString(tab));
    }

    /** The file of {@code name} in the tab, or null if the name would leave the tab folder. */
    private Path file(int tab, String name) {
        if (name.isEmpty() || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf('\0') >= 0) {
            return null;
        }
        Path dir = tabDir(tab).normalize();
        Path file = dir.resolve(name + EXTENSION).normalize();
        return file.startsWith(dir) && !file.equals(dir) && file.getParent().equals(dir) ? file : null;
    }

    /** The on-disk name for a name given to {@link #read} or {@link #delete}: a name that is on disk, or a valid one. */
    private String diskName(int tab, String name) throws InvalidNameException {
        if (name != null && list(tab).contains(name)) {
            return name;
        }
        return validName(name);
    }

    /** File names of the tab without {@code .json}, case-insensitively sorted; empty if the tab has no folder. */
    public List<String> list(int tab) {
        Path dir = tabDir(tab);
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(Files::isRegularFile).forEach(p -> {
                String file = p.getFileName().toString();
                if (file.endsWith(EXTENSION) && file.length() > EXTENSION.length()) {
                    names.add(file.substring(0, file.length() - EXTENSION.length()));
                }
            });
        } catch (IOException e) {
            return List.of();
        }
        names.sort(ORDER);
        return names;
    }

    /** The exact on-disk name, else the first {@link CmdNpc#nameMatches} one in {@link #list} order. */
    public Optional<String> resolve(int tab, String arg) {
        return resolve(list(tab), arg);
    }

    /** {@link #resolve(int, String)} over names already {@link #list listed}, so callers list a tab once. */
    public static Optional<String> resolve(List<String> names, String arg) {
        if (names.contains(arg)) {
            return Optional.of(arg);
        }
        return names.stream().filter(n -> CmdNpc.nameMatches(n, arg)).findFirst();
    }

    public CloneFile read(int tab, String name) throws ReadException {
        try {
            String disk = diskName(tab, name);
            Path file = file(tab, disk);
            if (file == null) {
                throw new InvalidNameException(name);
            }
            CompoundTag data = CloneText.parse(Files.readString(file, StandardCharsets.UTF_8));
            return new CloneFile(disk, tab, data, !data.contains(DATA_VERSION));
        } catch (IOException | CloneText.ParseException | InvalidNameException | RuntimeException e) {
            throw new ReadException(name, e);
        }
    }

    /** Writes {@code data} (a copy, with the current {@code DataVersion}) through {@code <name>.json_new}. */
    public void write(int tab, String name, CompoundTag data) throws InvalidNameException, IOException {
        String valid = validName(name);
        Path file = file(tab, valid);
        if (file == null) {
            throw new InvalidNameException(name);
        }
        CompoundTag stamped = data.copy();
        stamped.putInt(DATA_VERSION, SharedConstants.getCurrentVersion().dataVersion().version());
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(valid + EXTENSION + "_new");
        Files.writeString(temp, CloneText.write(stamped), StandardCharsets.UTF_8);
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** True if a file was deleted. */
    public boolean delete(int tab, String name) {
        try {
            Path file = file(tab, diskName(tab, name));
            return file != null && Files.deleteIfExists(file);
        } catch (InvalidNameException | IOException e) {
            return false;
        }
    }

    // ---- entity id ----

    /** What a clone's entity data spawns as. */
    public enum EntityKind {
        /** The custom NPC: {@code customnpcs:customnpc}, or no id. */
        NPC,
        /** A 1.12.2 CustomNPCs model entity: spawns as the custom NPC, the model is lost. */
        LEGACY_MODEL,
        /** Any other entity (1.12.2 could clone a zombie): not spawned. */
        NOT_NPC
    }

    private static final String NPC_ID = "customnpcs:customnpc";

    /** The 1.12.2 {@code CustomEntities} NPC registrations other than {@code customnpc}. */
    private static final Set<String> LEGACY_MODEL_IDS = Set.of("npchumanmale", "npcvillager", "npchumanfemale",
            "npcdwarfmale", "npcfurrymale", "npczombiemale", "npczombiefemale", "npcskeleton", "npcdwarffemale",
            "npcfurryfemale", "npcorcfmale", "npcorcfemale", "npcelfmale", "npcelffemale", "npcenderchibi",
            "npcnagamale", "npcnagafemale", "npcenderman", "npcpony", "npccrystal", "npcslime", "npcdragon",
            "npcgolem", "customnpc64x32", "customnpcalex", "customnpcclassic");

    /** The entity {@code id} of clone data, with the 1.12.2 {@code customnpcs.} prefix read as {@code customnpcs:}. */
    public static Optional<String> entityId(CompoundTag data) {
        return data.getString("id").map(id -> id.replace("customnpcs.", "customnpcs:"));
    }

    /** The kind of clone data, before or after {@link #cleanTags} (ids compared ignoring case, as 1.12.2 lower-cased them). */
    public static EntityKind entityKind(CompoundTag data) {
        Optional<String> id = entityId(data);
        if (id.isEmpty()) {
            return EntityKind.NPC;
        }
        String lower = id.get().toLowerCase(Locale.ROOT);
        if (lower.equals(NPC_ID)) {
            return EntityKind.NPC;
        }
        String prefix = "customnpcs:";
        if (lower.startsWith(prefix) && LEGACY_MODEL_IDS.contains(lower.substring(prefix.length()))) {
            return EntityKind.LEGACY_MODEL;
        }
        return EntityKind.NOT_NPC;
    }

    // ---- cleanTags ----

    /**
     * Where the NPC is, who it is, and what last happened to it (leash, falling, fire, hurt and who hurt it, the
     * 1.21.11 {@code Entity}, {@code LivingEntity} and {@code Leashable} keys): none of it belongs to a copy.
     */
    private static final List<String> IDENTITY_KEYS = List.of("Pos", "Motion", "Rotation", "UUID", "UUIDMost",
            "UUIDLeast", "Riding", "StartPosNew", "StartPos", "HomeDimension", "HomeDimensionId", "MovingPathNew",
            "leash", "fall_distance", "Fire", "HurtTime", "last_hurt_by_player", "last_hurt_by_player_memory_time",
            "last_hurt_by_mob", "ticks_since_last_hurt_by_mob");
    private static final List<String> AI_KEYS = List.of("StartPosNew", "StartPos", "MovingPathNew");

    /** 1.12.2 {@code cleanTags} plus the port's own position and home keys: a clone carries no place or identity. */
    public static void cleanTags(CompoundTag tag) {
        if (tag.contains("ItemGiverId")) {
            tag.putInt("ItemGiverId", 0);
        }
        if (tag.contains("TransporterId")) {
            tag.putInt("TransporterId", -1);
        }
        IDENTITY_KEYS.forEach(tag::remove);
        tag.getCompound("TransformRole").ifPresent(role -> role.putInt("TransporterId", -1));
        tag.getCompound("TransformJob").ifPresent(job -> job.putInt("ItemGiverId", 0));
        tag.getCompound("TransformAI").ifPresent(ai -> AI_KEYS.forEach(ai::remove));
        entityId(tag).ifPresent(id -> tag.putString("id", id));
    }
}
