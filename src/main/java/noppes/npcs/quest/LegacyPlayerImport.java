package noppes.npcs.quest;

import com.mojang.serialization.MapCodec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.attachment.AttachmentType;
import noppes.npcs.CustomNpcs;
import noppes.npcs.clone.CloneText;
import noppes.npcs.dialog.PlayerDialogData;
import noppes.npcs.faction.PlayerFactionPoints;
import noppes.npcs.registry.NpcAttachments;
import noppes.npcs.util.CategoryFolder;
import noppes.npcs.util.LegacyItems;
import noppes.npcs.util.NpcFiles;

/**
 * Ruling 9: at a player's login, the 1.12.2 player file ({@code playerdata/<uuid>/<name>.json}, any name, the newest
 * wins; else the older {@code playerdata/<uuid>.json}) fills the {@code DialogData}, {@code QuestData} and
 * {@code FactionData} attachments, each only if the player has none yet, so a player is imported once. The rest of the
 * file (banks, mail, transport...) is not read, and the file is never written. {@code QuestData} may also be the
 * 1.12.2 top-level {@code ActiveQuests}/{@code CompletedQuests}; crafted items in {@code ExtraData.Crafts[].Item} are
 * upgraded through {@link LegacyItems} (a file with an int {@code DataVersion} is not 1.12.2 data and is not upgraded).
 */
public final class LegacyPlayerImport {

    private static final String EXTENSION = ".json";

    private LegacyPlayerImport() {}

    /** {@code <world>/customnpcs/playerdata}, where 1.12.2 kept its player files. */
    public static Path root(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("customnpcs/playerdata");
    }

    /** Imports the player's 1.12.2 file from {@code playerdataRoot}; true if any attachment was filled. */
    public static boolean importIfNew(ServerPlayer p, Path playerdataRoot) {
        if (p.hasData(NpcAttachments.DIALOG_DATA) && p.hasData(NpcAttachments.QUEST_DATA)
                && p.hasData(NpcAttachments.FACTION_POINTS)) {
            return false;
        }
        Optional<Path> found = findFile(playerdataRoot, p.getUUID());
        if (found.isEmpty()) {
            return false;
        }
        Path file = found.get();
        CompoundTag data;
        try {
            data = CloneText.parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | CloneText.ParseException | RuntimeException e) {
            CustomNpcs.LOGGER.error("Could not read the 1.12.2 player file {}", file, e);
            return false;
        }
        List<String> imported = new ArrayList<>();
        if (data.get("DialogData") instanceof ListTag dialogs
                && fill(p, NpcAttachments.DIALOG_DATA, PlayerDialogData.CODEC, "DialogData", dialogs, file)) {
            imported.add("dialogs");
        }
        Optional<CompoundTag> quests = questSection(data);
        if (quests.isPresent() && !p.hasData(NpcAttachments.QUEST_DATA)) {
            CompoundTag section = quests.get().copy();
            if (!(data.get(CategoryFolder.DATA_VERSION) instanceof IntTag)) {
                upgradeCrafts(p, section, file);
            }
            if (fill(p, NpcAttachments.QUEST_DATA, PlayerQuestData.CODEC, "QuestData", section, file)) {
                imported.add("quests");
            }
        }
        if (data.get("FactionData") instanceof ListTag factions
                && fill(p, NpcAttachments.FACTION_POINTS, PlayerFactionPoints.CODEC, "FactionData", factions, file)) {
            imported.add("faction points");
        }
        if (imported.isEmpty()) {
            return false;
        }
        CustomNpcs.LOGGER.info("Imported 1.12.2 {} of {} from {}", String.join(", ", imported),
                p.getName().getString(), file);
        return true;
    }

    /** Decodes {@code {key: value}} with the attachment's codec and sets it, unless the player already has one. */
    private static <T> boolean fill(ServerPlayer p, Supplier<AttachmentType<T>> type, MapCodec<T> codec, String key,
            Tag value, Path file) {
        if (p.hasData(type)) {
            return false;
        }
        CompoundTag wrapper = new CompoundTag();
        wrapper.put(key, value);
        Optional<T> decoded = codec.codec().parse(NbtOps.INSTANCE, wrapper).resultOrPartial(
                error -> CustomNpcs.LOGGER.warn("1.12.2 player file {}: part of {} not read: {}", file, key, error));
        decoded.ifPresent(d -> p.setData(type, d));
        return decoded.isPresent();
    }

    /** Upgrades each active quest's {@code ExtraData.Crafts[].Item}; a crafted item that does not load is dropped. */
    private static void upgradeCrafts(ServerPlayer p, CompoundTag section, Path file) {
        LegacyItems fixer = new LegacyItems(p.level().registryAccess());
        List<String> dropped = new ArrayList<>();
        for (Tag t : section.getListOrEmpty("ActiveQuests")) {
            if (t instanceof CompoundTag active && active.get("ExtraData") instanceof CompoundTag extra
                    && extra.get("Crafts") instanceof ListTag crafts) {
                fixer.fixList(crafts, "quest " + active.getIntOr("Quest", 0) + " Crafts", dropped);
            }
        }
        for (String d : dropped) {
            CustomNpcs.LOGGER.warn("1.12.2 player file {}: removed {}", file, d);
        }
    }

    /**
     * The player's file: the newest {@code *.json} in {@code <root>/<uuid>/} (ties in name order), else
     * {@code <root>/<uuid>.json}. Only the player's own UUID names a path.
     */
    static Optional<Path> findFile(Path root, UUID uuid) {
        String id = uuid.toString();
        Optional<Path> dir = NpcFiles.child(root, id).filter(Files::isDirectory);
        if (dir.isPresent()) {
            Path newest = null;
            FileTime newestTime = null;
            for (String name : NpcFiles.sortedNames(dir.get(), f -> Files.isRegularFile(f) && f.toString().endsWith(EXTENSION))) {
                Path file = dir.get().resolve(name);
                try {
                    FileTime time = Files.getLastModifiedTime(file);
                    if (newestTime == null || time.compareTo(newestTime) > 0) {
                        newest = file;
                        newestTime = time;
                    }
                } catch (IOException e) {
                    CustomNpcs.LOGGER.warn("Could not read the date of {}", file, e);
                }
            }
            if (newest != null) {
                return Optional.of(newest);
            }
        }
        return NpcFiles.child(root, id + EXTENSION).filter(Files::isRegularFile);
    }

    /**
     * The quest section as 1.12.2 {@code PlayerQuestData.load} found it: the {@code QuestData} compound, else the file
     * itself when it has a top-level {@code ActiveQuests} or {@code CompletedQuests} list (only those two kept).
     */
    static Optional<CompoundTag> questSection(CompoundTag file) {
        if (file.get("QuestData") instanceof CompoundTag nested) {
            return Optional.of(nested);
        }
        CompoundTag top = new CompoundTag();
        for (String key : List.of("ActiveQuests", "CompletedQuests")) {
            if (file.get(key) instanceof ListTag list) {
                top.put(key, list);
            }
        }
        return top.isEmpty() ? Optional.empty() : Optional.of(top);
    }
}
