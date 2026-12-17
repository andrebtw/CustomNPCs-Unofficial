package noppes.npcs.quest;

import com.mojang.serialization.MapCodec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Predicate;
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
import noppes.npcs.bank.BankContents;
import noppes.npcs.bank.PlayerBankData;
import noppes.npcs.clone.CloneText;
import noppes.npcs.dialog.PlayerDialogData;
import noppes.npcs.faction.PlayerFactionPoints;
import noppes.npcs.mail.PlayerMail;
import noppes.npcs.money.PlayerMoney;
import noppes.npcs.registry.NpcAttachments;
import noppes.npcs.roles.data.PlayerItemGiverData;
import noppes.npcs.transport.PlayerTransportData;
import noppes.npcs.util.CategoryFolder;
import noppes.npcs.util.LegacyItems;
import noppes.npcs.util.NpcFiles;

/**
 * Ruling 9 (2d-3), extended in 2d-4 and 2d-6: at a player's login, the 1.12.2 player file
 * ({@code playerdata/<uuid>/<name>.json}, any name, the newest wins; else the older {@code playerdata/<uuid>.json})
 * fills the {@code DialogData}, {@code QuestData}, {@code FactionData}, {@code GameData} (money), {@code TransportData},
 * {@code MailData} and {@code ItemGiversList}/{@code ItemGiverChained} attachments, and the private bank files
 * {@code playerdata/<uuid>/banks/<id>.dat} plus the original CustomNPCs {@code BankData} list of the file fill
 * {@code bank_data} (the bank files import even when there is no {@code .json}).
 *
 * <p>The {@code legacy_import} attachment ({@link LegacyImportRecord}) records the sections handled, so each section
 * is imported once, and a player imported earlier gets the new sections at the next login. A section is handled when
 * its file was read, whether or not the file holds its key. Dialogs, quests, faction points and money fill only an
 * attachment that is absent or holds no data; transport unlocks are added to the player's, mail is added to the
 * player's mailbox (ids kept unique, {@code TimeWillCome} converted by {@link PlayerMail#delayFromLegacy} and the
 * mail arriving at the import at the latest, so the 30-day deletion counts from the import), item giver records are
 * added for the givers the player has none of (each time made the import time, so cooldowns count from the import),
 * and a bank the player already holds cells for is kept while the other banks are filled. The log names the sections
 * imported and the parts kept. Everything is read and checked before anything is set: an error is logged and leaves
 * the player as before (the next login tries again), except that a bank file that does not read only leaves
 * {@code banks} (every bank) for the next login. Each section is recorded as soon as it is set. The files are never
 * written.
 *
 * <p>Items are upgraded through {@link LegacyItems}: crafted items in {@code QuestData}'s {@code
 * ExtraData.Crafts[].Item}, {@code MailData[].MailItems[]} and the original {@code BankData[].BankInv[].BankItems
 * .NpcMiscInv[]} (not when the file has an int {@code DataVersion}: then it is not 1.12.2 data), and the bank files'
 * {@code cells[].NpcMiscInv[]}. {@code QuestData} may also be the 1.12.2 top-level {@code ActiveQuests}/{@code
 * CompletedQuests}.
 */
public final class LegacyPlayerImport {

    private static final String EXTENSION = ".json";
    private static final String DAT = ".dat";
    private static final String DAT_OLD = ".dat_old";

    static final String DIALOGS = "dialogs";
    static final String QUESTS = "quests";
    static final String FACTIONS = "factions";
    static final String MONEY = "money";
    static final String TRANSPORT = "transport";
    static final String MAIL = "mail";
    static final String ITEM_GIVERS = "itemgivers";
    static final String BANKS = "banks";
    /** Every section, in import order. */
    static final List<String> SECTIONS = List.of(DIALOGS, QUESTS, FACTIONS, MONEY, TRANSPORT, MAIL, ITEM_GIVERS, BANKS);

    private LegacyPlayerImport() {}

    /** {@code <world>/customnpcs/playerdata}, where 1.12.2 kept its player files. */
    public static Path root(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("customnpcs/playerdata");
    }

    /**
     * Imports each section of the player's 1.12.2 files from {@code playerdataRoot} not handled before; true if any
     * attachment was filled. Files that were read record their sections even when every part was kept.
     */
    public static boolean importIfNew(ServerPlayer p, Path playerdataRoot) {
        LegacyImportRecord record = p.getExistingDataOrNull(NpcAttachments.LEGACY_IMPORT);
        Set<String> done = record == null ? Set.of() : record.sections();
        if (done.containsAll(SECTIONS)) {
            return false;
        }
        Optional<Path> found = findFile(playerdataRoot, p.getUUID());
        Optional<Path> banksDir = done.contains(BANKS) ? Optional.empty() : banksDir(playerdataRoot, p.getUUID());
        if (found.isEmpty() && banksDir.isEmpty()) {
            return false;
        }
        Path source = found.orElseGet(banksDir::get);
        CompoundTag data = new CompoundTag();
        if (found.isPresent()) {
            try {
                data = CloneText.parse(Files.readString(source, StandardCharsets.UTF_8));
            } catch (IOException | CloneText.ParseException | RuntimeException e) {
                CustomNpcs.LOGGER.error("Could not read the 1.12.2 player file {}", source, e);
                return false;
            }
        }
        long now = System.currentTimeMillis();
        Run run = new Run(p, source, !(data.get(CategoryFolder.DATA_VERSION) instanceof IntTag), now);
        List<String> handled = new ArrayList<>();
        try {
            if (found.isPresent()) {
                for (String section : SECTIONS) {
                    if (!done.contains(section) && !section.equals(BANKS)) {
                        run.current = section;
                        run.section(section, data);
                        handled.add(section);
                    }
                }
            }
            if (!done.contains(BANKS)) {
                run.current = BANKS;
                if (run.banks(data, banksDir)) {
                    handled.add(BANKS);
                }
            }
        } catch (RuntimeException e) {
            // nothing set and nothing recorded: the next login tries again
            CustomNpcs.LOGGER.error("Could not import the 1.12.2 player files {} of {}", source, p.getName().getString(), e);
            return false;
        }
        // each section is recorded right after it is set, so a throw part-way never sets a recorded section again
        LegacyImportRecord recorded = record;
        for (String section : handled) {
            run.pending.getOrDefault(section, List.of()).forEach(Runnable::run);
            recorded = recorded == null ? new LegacyImportRecord(now, Set.of(section)) : recorded.with(Set.of(section), now);
            p.setData(NpcAttachments.LEGACY_IMPORT, recorded);
        }
        String keptText = run.kept.isEmpty() ? "" : "; kept the player's own " + String.join(", ", run.kept);
        if (run.imported.isEmpty()) {
            CustomNpcs.LOGGER.info("1.12.2 player file {} not imported for {}{}", source, p.getName().getString(), keptText);
            return false;
        }
        CustomNpcs.LOGGER.info("Imported 1.12.2 {} of {} from {}{}", String.join(", ", run.imported),
                p.getName().getString(), source, keptText);
        return true;
    }

    /**
     * One import: each section is read and checked into {@link #pending} (by section), which sets the attachments
     * only once every section read without an error.
     */
    private static final class Run {
        final ServerPlayer p;
        final Path file;
        final boolean legacyItems;
        /** The import's clock: imported mail arrives no later than this. */
        final long now;
        final Map<String, List<Runnable>> pending = new HashMap<>();
        /** The section being read; {@link #stage} files its writes under it. */
        String current;
        final List<String> imported = new ArrayList<>();
        final List<String> kept = new ArrayList<>();

        Run(ServerPlayer p, Path file, boolean legacyItems, long now) {
            this.now = now;
            this.p = p;
            this.file = file;
            this.legacyItems = legacyItems;
        }

        void section(String section, CompoundTag data) {
            switch (section) {
                case DIALOGS -> {
                    if (data.get("DialogData") instanceof ListTag dialogs) {
                        if (!holdsNoData(p, NpcAttachments.DIALOG_DATA, d -> d.readIds().isEmpty())) {
                            kept.add("dialogs");
                        } else {
                            fill(NpcAttachments.DIALOG_DATA, PlayerDialogData.CODEC, "DialogData", dialogs, "dialogs");
                        }
                    }
                }
                case QUESTS -> questSection(data).ifPresent(quests -> {
                    if (!holdsNoData(p, NpcAttachments.QUEST_DATA, PlayerQuestData::isEmpty)) {
                        kept.add("quests");
                    } else {
                        CompoundTag copy = quests.copy();
                        if (legacyItems) {
                            upgradeCrafts(p, copy, file);
                        }
                        fill(NpcAttachments.QUEST_DATA, PlayerQuestData.CODEC, "QuestData", copy, "quests");
                    }
                });
                case FACTIONS -> {
                    if (data.get("FactionData") instanceof ListTag factions) {
                        if (!holdsNoData(p, NpcAttachments.FACTION_POINTS, PlayerFactionPoints::isEmpty)) {
                            kept.add("faction points");
                        } else {
                            fill(NpcAttachments.FACTION_POINTS, PlayerFactionPoints.CODEC, "FactionData", factions,
                                    "faction points");
                        }
                    }
                }
                case MONEY -> {
                    if (data.get("GameData") instanceof CompoundTag game) {
                        if (!holdsNoData(p, NpcAttachments.PLAYER_MONEY, PlayerMoney::isEmpty)) {
                            kept.add("money");
                        } else {
                            fill(NpcAttachments.PLAYER_MONEY, PlayerMoney.CODEC, "GameData", game, "money");
                        }
                    }
                }
                case TRANSPORT -> {
                    if (data.get("TransportData") instanceof ListTag transport) {
                        decode(PlayerTransportData.CODEC, "TransportData", transport).ifPresent(this::addTransport);
                    }
                }
                case MAIL -> {
                    if (data.get("MailData") instanceof ListTag mails) {
                        addMail(mails);
                    }
                }
                case ITEM_GIVERS -> addItemGivers(data);
                default -> throw new IllegalArgumentException(section);
            }
        }

        /** Sets the attachment to {@code {key: value}} decoded with its codec. */
        private <T> void fill(Supplier<AttachmentType<T>> type, MapCodec<T> codec, String key, Tag value, String name) {
            decode(codec, key, value).ifPresent(d -> {
                stage(() -> p.setData(type, d));
                imported.add(name);
            });
        }

        private <T> Optional<T> decode(MapCodec<T> codec, String key, Tag value) {
            CompoundTag wrapper = new CompoundTag();
            wrapper.put(key, value);
            return codec.codec().parse(NbtOps.INSTANCE, wrapper).resultOrPartial(
                    error -> CustomNpcs.LOGGER.warn("1.12.2 player file {}: part of {} not read: {}", file, key, error));
        }

        /** Adds the unlocked locations the player does not have yet. */
        private void addTransport(PlayerTransportData fromFile) {
            PlayerTransportData existing = p.getExistingDataOrNull(NpcAttachments.TRANSPORT_DATA);
            Set<Integer> added = new TreeSet<>(fromFile.ids());
            if (existing != null) {
                added.removeAll(existing.ids());
            }
            if (added.isEmpty()) {
                return;
            }
            stage(() -> added.forEach(p.getData(NpcAttachments.TRANSPORT_DATA)::add));
            imported.add("transport");
        }

        /** Adds each mail to the mailbox with its items upgraded and its {@code TimeWillCome} made a delay. */
        private void addMail(ListTag mails) {
            List<PlayerMail> letters = new ArrayList<>();
            LegacyItems fixer = new LegacyItems(p.level().registryAccess());
            List<String> dropped = new ArrayList<>();
            for (int i = 0; i < mails.size(); i++) {
                if (!(mails.get(i) instanceof CompoundTag tag)) {
                    continue;
                }
                PlayerMail mail = new PlayerMail(tag);
                if (legacyItems) {
                    ListTag items = mail.items();
                    fixer.fixList(items, "MailData[" + i + "].MailItems", dropped);
                    mail.setItems(items);
                }
                // arrives at the import at the latest, so the 30-day deletion counts from the import
                mail.setDelay(Math.max(PlayerMail.delayFromLegacy(mail.receivedAt(), mail.delay()),
                        now - mail.receivedAt()));
                letters.add(mail);
            }
            logDropped(file, dropped);
            if (letters.isEmpty()) {
                return;
            }
            stage(() -> letters.forEach(p.getData(NpcAttachments.MAIL_DATA)::add));
            imported.add("mail");
        }

        /**
         * Adds the item giver records the player has none of: each time ({@code ItemGiversList}) becomes the import
         * time, marked imported, since 1.12.2 dates do not count here; each chained index ({@code ItemGiverChained})
         * is kept.
         */
        private void addItemGivers(CompoundTag data) {
            PlayerItemGiverData existing = p.getExistingDataOrNull(NpcAttachments.ITEM_GIVER_DATA);
            Set<Integer> times = new TreeSet<>();
            for (Tag t : data.getListOrEmpty("ItemGiversList")) {
                if (t instanceof CompoundTag entry) {
                    int id = entry.getIntOr("Slot", 0);
                    if (existing == null || existing.time(id).isEmpty()) {
                        times.add(id);
                    }
                }
            }
            Map<Integer, Integer> indexes = new TreeMap<>();
            for (Tag t : data.getListOrEmpty("ItemGiverChained")) {
                if (t instanceof CompoundTag entry) {
                    int id = entry.getIntOr("Slot", 0);
                    if (existing == null || !existing.hasIndex(id)) {
                        indexes.put(id, entry.getIntOr("Integer", 0));
                    }
                }
            }
            if (times.isEmpty() && indexes.isEmpty()) {
                return;
            }
            stage(() -> {
                PlayerItemGiverData giverData = p.getData(NpcAttachments.ITEM_GIVER_DATA);
                times.forEach(id -> giverData.setImportedTime(id, now));
                indexes.forEach(giverData::setIndex);
            });
            imported.add("item givers");
        }

        /**
         * The private bank files and the original {@code BankData} list of the file, merged per bank; each bank the
         * player holds cells for is kept, the others are filled.
         */
        boolean banks(CompoundTag data, Optional<Path> banksDir) {
            LegacyItems fixer = new LegacyItems(p.level().registryAccess());
            Map<Integer, CompoundTag> banks = new TreeMap<>();
            if (banksDir.isPresent()) {
                Optional<Path> unreadable = readBankFiles(banksDir.get(), fixer, banks);
                if (unreadable.isPresent()) {
                    CustomNpcs.LOGGER.warn("Could not read the 1.12.2 bank file {} of {}; its banks are imported at a "
                            + "later login", unreadable.get(), p.getName().getString());
                    return false;
                }
            }
            if (data.get("BankData") instanceof ListTag original) {
                readOriginalBanks(original, fixer, banks);
            }
            PlayerBankData existing = p.getExistingDataOrNull(NpcAttachments.BANK_DATA);
            List<BankContents> fill = new ArrayList<>();
            for (Map.Entry<Integer, CompoundTag> bank : banks.entrySet()) {
                if (existing != null && holdsCells(existing, bank.getKey())) {
                    kept.add("bank " + bank.getKey());
                } else {
                    fill.add(new BankContents(bank.getValue()));
                }
            }
            if (fill.isEmpty()) {
                return true;
            }
            stage(() -> fill.forEach(p.getData(NpcAttachments.BANK_DATA)::put));
            imported.add("banks");
            return true;
        }

        private void stage(Runnable write) {
            pending.computeIfAbsent(current, k -> new ArrayList<>()).add(write);
        }

        /**
         * Reads {@code <dir>/<id>.dat} (or {@code .dat_old}) for each bank id named there, items upgraded; the first
         * file that does not read, if any.
         */
        private Optional<Path> readBankFiles(Path dir, LegacyItems fixer, Map<Integer, CompoundTag> banks) {
            for (int id : bankFileIds(dir)) {
                Path bankFile = NpcFiles.child(dir, id + DAT).orElseThrow();
                Optional<CompoundTag> read = NpcFiles.readLegacyDat(bankFile);
                if (read.isEmpty()) {
                    return Optional.of(bankFile);
                }
                CompoundTag contents = read.get();
                CompoundTag bank = new CompoundTag();
                bank.putInt("id", id);
                ListTag cells = contents.getListOrEmpty("cells");
                if (cells.isEmpty()) {
                    cells = contents.getListOrEmpty("ceils");
                }
                List<String> dropped = new ArrayList<>();
                for (Tag cell : cells) {
                    if (cell instanceof CompoundTag cellTag) {
                        fixer.fixInventory(cellTag, "bank " + id + " cell " + cellTag.getIntOr("ceil", 0), dropped);
                    }
                }
                logDropped(bankFile, dropped);
                bank.put("cells", cells);
                banks.put(id, bank);
            }
            return Optional.empty();
        }

        /**
         * The original CustomNPCs form {@code [{DataBankId, unlockedCeils, UpdatedSlots: [{Slot, Boolean}], BankInv:
         * [{Slot, BankItems: {NpcMiscInv}}]}]} (1.12.2 {@code PlayerBankData.load}, never reached there): cell
         * {@code Slot} is open when {@code Slot <= unlockedCeils} (the older {@code UnlockedSlots} count, read by
         * 1.12.2 {@code PlayerDataController}, when {@code unlockedCeils} is absent), with 54 slots when upgraded,
         * else 27. A locked cell that holds items keeps them, locked. A cell joins a bank file's cell only when that
         * holds no items (1.12.2 wrote an empty file when the bank was opened); otherwise the file's cell is kept and
         * the list's cell, when it holds items, is kept locked under the next unused cell number (hidden, not deleted).
         */
        private void readOriginalBanks(ListTag original, LegacyItems fixer, Map<Integer, CompoundTag> banks) {
            List<String> dropped = new ArrayList<>();
            Map<Integer, List<CompoundTag>> clashes = new TreeMap<>();
            for (Tag t : original) {
                if (!(t instanceof CompoundTag entry)) {
                    continue;
                }
                int id = entry.getIntOr("DataBankId", 0);
                int lastOpen = entry.contains("unlockedCeils") || !entry.contains("UnlockedSlots")
                        ? entry.getIntOr("unlockedCeils", 0) : entry.getIntOr("UnlockedSlots", 0) - 1;
                Set<Integer> upgraded = new TreeSet<>();
                for (Tag u : entry.getListOrEmpty("UpdatedSlots")) {
                    if (u instanceof CompoundTag flag && flag.getBooleanOr("Boolean", false)) {
                        upgraded.add(flag.getIntOr("Slot", 0));
                    }
                }
                for (Tag c : entry.getListOrEmpty("BankInv")) {
                    if (!(c instanceof CompoundTag inv)) {
                        continue;
                    }
                    int cell = inv.getIntOr("Slot", 0);
                    ListTag items = inv.getCompoundOrEmpty("BankItems").getListOrEmpty("NpcMiscInv").copy();
                    if (legacyItems) {
                        fixer.fixList(items, "BankData bank " + id + " cell " + cell, dropped);
                    }
                    boolean open = cell <= lastOpen;
                    if (!open && items.isEmpty()) {
                        continue;
                    }
                    if (!open) {
                        CustomNpcs.LOGGER.warn("1.12.2 player file {}: bank {} cell {} is locked; its items are kept in "
                                + "the locked cell", file, id, cell);
                    }
                    CompoundTag cellTag = new CompoundTag();
                    cellTag.putInt("ceil", cell);
                    cellTag.putInt("slots", open ? (upgraded.contains(cell) ? 54 : 27) : 0);
                    cellTag.put("NpcMiscInv", items);
                    if (!joinCell(banks.computeIfAbsent(id, LegacyPlayerImport::emptyBank), cellTag)
                            && !items.isEmpty()) {
                        clashes.computeIfAbsent(id, k -> new ArrayList<>()).add(cellTag);
                    }
                }
            }
            clashes.forEach((id, cells) -> cells.forEach(cell -> keepClash(banks.get(id), id, cell)));
            logDropped(file, dropped);
        }

        /** Adds the list's cell to the bank, or joins the file's cell of that number; false when that holds items. */
        private boolean joinCell(CompoundTag bank, CompoundTag cell) {
            ListTag cells = bank.getListOrEmpty("cells");
            int number = cell.getIntOr("ceil", 0);
            for (int i = 0; i < cells.size(); i++) {
                if (cells.get(i) instanceof CompoundTag present && present.getIntOr("ceil", 0) == number) {
                    if (!present.getListOrEmpty("NpcMiscInv").isEmpty()) {
                        return false;
                    }
                    cell.putInt("slots", Math.max(cell.getIntOr("slots", 0), present.getIntOr("slots", 0)));
                    cells.set(i, cell);
                    return true;
                }
            }
            cells.add(cell);
            bank.put("cells", cells);
            return true;
        }

        /**
         * A list cell whose number the bank file's cell (holding items) took: kept locked under the highest cell number
         * + 1, after every list cell has joined, so no other cell moves.
         */
        private void keepClash(CompoundTag bank, int id, CompoundTag cell) {
            ListTag cells = bank.getListOrEmpty("cells");
            int number = cell.getIntOr("ceil", 0);
            int free = number + 1;
            for (Tag t : cells) {
                if (t instanceof CompoundTag present) {
                    free = Math.max(free, present.getIntOr("ceil", 0) + 1);
                }
            }
            cell.putInt("ceil", free);
            cell.putInt("slots", 0);
            cells.add(cell);
            bank.put("cells", cells);
            CustomNpcs.LOGGER.warn("1.12.2 player file {}: bank {} cell {} of the BankData list clashes with the bank "
                    + "file's cell, which holds items; its {} item(s) are kept in the locked cell {}", file, id, number,
                    cell.getListOrEmpty("NpcMiscInv").size(), free);
        }
    }

    private static CompoundTag emptyBank(int id) {
        CompoundTag bank = new CompoundTag();
        bank.putInt("id", id);
        bank.put("cells", new ListTag());
        return bank;
    }

    /** True when the player's contents of the bank have a cell with slots or items. */
    private static boolean holdsCells(PlayerBankData data, int bankId) {
        for (BankContents contents : data.all()) {
            if (contents.bankId() != bankId) {
                continue;
            }
            for (Tag t : contents.save().getListOrEmpty("cells")) {
                if (t instanceof CompoundTag cell
                        && (cell.getIntOr("slots", 0) > 0 || !cell.getListOrEmpty("NpcMiscInv").isEmpty())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** {@code <root>/<uuid>/banks} when it has a bank file. */
    private static Optional<Path> banksDir(Path root, UUID uuid) {
        return NpcFiles.child(root, uuid.toString()).flatMap(dir -> NpcFiles.child(dir, BANKS))
                .filter(Files::isDirectory).filter(dir -> !bankFileIds(dir).isEmpty());
    }

    /** The bank ids of the {@code <id>.dat} and {@code <id>.dat_old} files in {@code dir}. */
    private static Set<Integer> bankFileIds(Path dir) {
        Set<Integer> ids = new TreeSet<>();
        for (String name : NpcFiles.sortedNames(dir, Files::isRegularFile)) {
            String stem = name.endsWith(DAT) ? name.substring(0, name.length() - DAT.length())
                    : name.endsWith(DAT_OLD) ? name.substring(0, name.length() - DAT_OLD.length()) : null;
            if (stem == null) {
                continue;
            }
            try {
                ids.add(Integer.parseInt(stem));
            } catch (NumberFormatException e) {
                CustomNpcs.LOGGER.warn("Not a 1.12.2 bank file: {}", dir.resolve(name));
            }
        }
        return ids;
    }

    private static void logDropped(Path file, List<String> dropped) {
        for (String d : dropped) {
            CustomNpcs.LOGGER.warn("1.12.2 player file {}: {}", file, LegacyItems.describeNote(d));
        }
    }

    /** True if the player has no such attachment, or one that holds no data (created empty by a {@code getData}). */
    private static <T> boolean holdsNoData(ServerPlayer p, Supplier<AttachmentType<T>> type, Predicate<T> empty) {
        T existing = p.getExistingDataOrNull(type);
        return existing == null || empty.test(existing);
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
        logDropped(file, dropped);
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
