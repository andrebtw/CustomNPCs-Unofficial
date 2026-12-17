package noppes.npcs.util;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import noppes.npcs.CustomNpcs;
import noppes.npcs.bank.BankRegistry;
import noppes.npcs.transport.TransportLocation;
import noppes.npcs.transport.TransportRegistry;
import noppes.npcs.world.GlobalData;

/**
 * One-time import of 1.12.2 world files from {@code <world>/customnpcs/} at server start. Never writes a 1.12.2 file.
 */
public final class LegacyWorldImport {

    private static final String TRANSPORT_FILE = "transport.dat";
    private static final String BANK_FILE = "bank.dat";
    private static final String GLOBAL_FILE = "global.dat";

    private LegacyWorldImport() {}

    /**
     * Runs each import on its own: a malformed file is logged and never fails the server start, and one import's
     * failure never skips the other.
     */
    public static void run(MinecraftServer server) {
        Path root = server.getWorldPath(LevelResource.ROOT).resolve("customnpcs");
        try {
            importTransport(TransportRegistry.get(server), root, server.registryAccess());
        } catch (RuntimeException e) {
            CustomNpcs.LOGGER.error("The 1.12.2 transport import from {} failed", root.resolve(TRANSPORT_FILE), e);
        }
        try {
            importBanks(BankRegistry.get(server), root, server.registryAccess());
        } catch (RuntimeException e) {
            CustomNpcs.LOGGER.error("The 1.12.2 bank import from {} failed", root.resolve(BANK_FILE), e);
        }
        try {
            importGlobal(GlobalData.get(server), root);
        } catch (RuntimeException e) {
            CustomNpcs.LOGGER.error("The 1.12.2 global data import from {} failed", root.resolve(GLOBAL_FILE), e);
        }
    }

    /**
     * Raises the item giver id counter to the {@code itemGiverId} of {@code global.dat} (or {@code global.dat_old}),
     * so new item givers never take an id a 1.12.2 giver has. Raising is idempotent, so it runs at every start; an
     * unreadable file is logged and skipped.
     *
     * @return true when the file was read
     */
    public static boolean importGlobal(GlobalData target, Path customnpcsRoot) {
        Optional<CompoundTag> read = NpcFiles.child(customnpcsRoot, GLOBAL_FILE).flatMap(NpcFiles::readLegacyDat);
        if (read.isEmpty()) {
            return false;
        }
        target.raiseTo(read.get().getIntOr("itemGiverId", 0));
        return true;
    }

    /**
     * Imports {@code bank.dat} and the public {@code banks/<id>.dat} of each bank it defines into {@code target} when
     * it was never imported and still holds only defaults.
     *
     * @return true when the file was imported
     */
    public static boolean importBanks(BankRegistry target, Path customnpcsRoot, HolderLookup.Provider registries) {
        List<String> problems = new ArrayList<>();
        boolean imported = importBanks(target, customnpcsRoot, registries, problems);
        problems.forEach(CustomNpcs.LOGGER::warn);
        return imported;
    }

    /** As above, adding each warning (dropped item, refusal) to {@code problems} instead of logging it. */
    public static boolean importBanks(BankRegistry target, Path customnpcsRoot, HolderLookup.Provider registries,
            List<String> problems) {
        if (target.imported1122().isPresent()) {
            return false;
        }
        Optional<Path> file = NpcFiles.child(customnpcsRoot, BANK_FILE);
        if (file.isEmpty()) {
            return false;
        }
        Optional<CompoundTag> read = NpcFiles.readLegacyDat(file.get());
        if (read.isEmpty()) {
            return false;
        }
        if (!target.holdsOnlyDefaults()) {
            problems.add(file.get() + " not imported: the banks already hold data");
            return false;
        }
        CompoundTag tag = read.get();
        LegacyItems items = new LegacyItems(registries);
        ListTag publicData = new ListTag();
        for (Tag entry : tag.getListOrEmpty("Data")) {
            if (!(entry instanceof CompoundTag bank)) {
                continue;
            }
            int id = bank.getIntOr("BankID", -1);
            fixBank(bank, file.get(), id, items, problems);
            if (id >= 0) {
                readPublicContents(customnpcsRoot, id, items, problems).ifPresent(publicData::add);
            }
        }
        if (!publicData.isEmpty()) {
            tag.put("PublicData", publicData);
        }
        target.replaceContent(tag);
        target.markImported(System.currentTimeMillis());
        return true;
    }

    /** Upgrades the items of one bank compound in any of the three 1.12.2 forms; call before {@code Bank.load}. */
    private static void fixBank(CompoundTag bank, Path file, int id, LegacyItems items, List<String> problems) {
        String where = file + " bank " + id;
        if (bank.contains("StartSlots")) {
            for (String key : new String[] {"BankCurrency", "BankUpgrade"}) {
                if (bank.get(key) instanceof CompoundTag inv) {
                    fixInventory(inv, key, where, items, problems);
                }
            }
            return;
        }
        ListTag cells = bank.getListOrEmpty("BankCells");
        if (cells.isEmpty()) {
            cells = bank.getListOrEmpty("BankCeils");
        }
        for (Tag cell : cells) {
            if (cell instanceof CompoundTag cellTag) {
                int number = cellTag.getIntOr("Ceil", -1);
                for (String key : new String[] {"CeilCurrency", "CeilUpgrade"}) {
                    fixCellItem(cellTag, key, where + " cell " + number, items, problems);
                }
            }
        }
    }

    /** A single item of a cell: an empty stack is removed silently, one that does not load is removed and reported. */
    private static void fixCellItem(CompoundTag cell, String key, String where, LegacyItems items, List<String> problems) {
        if (!(cell.get(key) instanceof CompoundTag item)) {
            return;
        }
        String id = item.getStringOr("id", "");
        if (id.isEmpty() || id.equals("minecraft:air") || item.getByteOr("Count", (byte) 1) <= 0) {
            cell.remove(key);
            return;
        }
        Optional<CompoundTag> fixed = items.fix(item);
        if (fixed.isPresent()) {
            cell.put(key, fixed.get());
        } else {
            cell.remove(key);
            problems.add(where + ": dropped item " + id + " (" + key + ", does not load)");
        }
    }

    private static void fixInventory(CompoundTag inv, String key, String where, LegacyItems items, List<String> problems) {
        List<String> dropped = new ArrayList<>();
        items.fixInventory(inv, key, dropped);
        for (String what : dropped) {
            problems.add(where + ": " + LegacyItems.describeNote(what));
        }
    }

    /** The public contents of {@code banks/<id>.dat} with every cell's items upgraded; empty when there is no file. */
    private static Optional<CompoundTag> readPublicContents(Path root, int id, LegacyItems items, List<String> problems) {
        Optional<Path> file = NpcFiles.child(root, "banks").flatMap(dir -> NpcFiles.child(dir, id + ".dat"));
        if (file.isEmpty()) {
            return Optional.empty();
        }
        Optional<CompoundTag> read = NpcFiles.readLegacyDat(file.get());
        if (read.isEmpty()) {
            return Optional.empty();
        }
        CompoundTag contents = read.get();
        contents.putInt("id", id);
        ListTag cells = contents.getListOrEmpty("cells");
        if (cells.isEmpty()) {
            cells = contents.getListOrEmpty("ceils");
        }
        for (Tag cell : cells) {
            if (cell instanceof CompoundTag cellTag) {
                String where = file.get() + " bank " + id + " cell " + cellTag.getIntOr("ceil", 0);
                fixInventory(cellTag, "NpcMiscInv", where, items, problems);
            }
        }
        return Optional.of(contents);
    }

    /**
     * Imports {@code transport.dat} into {@code target} when it was never imported and still holds only defaults.
     *
     * @return true when the file was imported
     */
    public static boolean importTransport(TransportRegistry target, Path customnpcsRoot, HolderLookup.Provider registries) {
        List<String> problems = new ArrayList<>();
        boolean imported = importTransport(target, customnpcsRoot, registries, problems);
        problems.forEach(CustomNpcs.LOGGER::warn);
        return imported;
    }

    /** As above, adding each warning (dropped item, unusable dimension, refusal) to {@code problems} instead of logging it. */
    public static boolean importTransport(TransportRegistry target, Path customnpcsRoot, HolderLookup.Provider registries,
            List<String> problems) {
        if (target.imported1122().isPresent()) {
            return false;
        }
        Optional<Path> file = NpcFiles.child(customnpcsRoot, TRANSPORT_FILE);
        if (file.isEmpty()) {
            return false;
        }
        Optional<CompoundTag> read = NpcFiles.readLegacyDat(file.get());
        if (read.isEmpty()) {
            return false;
        }
        if (!target.holdsOnlyDefaults()) {
            problems.add(file.get() + " not imported: the transport locations already hold data");
            return false;
        }
        CompoundTag tag = read.get();
        LegacyItems items = new LegacyItems(registries);
        for (Tag category : tag.getListOrEmpty("NPCTransportCategories")) {
            if (!(category instanceof CompoundTag categoryTag)) {
                continue;
            }
            for (Tag entry : categoryTag.getListOrEmpty("CategoryLocations")) {
                if (entry instanceof CompoundTag location) {
                    fixLocation(location, file.get(), items, problems);
                }
            }
        }
        target.replaceContent(tag);
        target.markImported(System.currentTimeMillis());
        return true;
    }

    private static void fixLocation(CompoundTag location, Path file, LegacyItems items, List<String> problems) {
        int id = location.getIntOr("Id", -1);
        if (location.get("CostInv") instanceof CompoundTag costInv) {
            List<String> dropped = new ArrayList<>();
            items.fixInventory(costInv, "CostInv", dropped);
            for (String what : dropped) {
                problems.add(file + " transport " + id + ": " + LegacyItems.describeNote(what));
            }
        }
        int dimension = location.getIntOr("Dimension", 0);
        if (TransportLocation.level(dimension).isEmpty()) {
            problems.add(file + " transport " + id + ": dimension " + dimension + " is not usable");
        }
    }
}
