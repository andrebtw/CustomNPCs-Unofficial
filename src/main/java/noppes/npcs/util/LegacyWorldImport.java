package noppes.npcs.util;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import noppes.npcs.CustomNpcs;
import noppes.npcs.transport.TransportLocation;
import noppes.npcs.transport.TransportRegistry;

/**
 * One-time import of 1.12.2 world files from {@code <world>/customnpcs/} at server start. Never writes a 1.12.2 file.
 */
public final class LegacyWorldImport {

    private static final String TRANSPORT_FILE = "transport.dat";

    private LegacyWorldImport() {}

    public static void run(MinecraftServer server) {
        Path root = server.getWorldPath(LevelResource.ROOT).resolve("customnpcs");
        importTransport(TransportRegistry.get(server), root, server.registryAccess());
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
                problems.add(file + " transport " + id + ": dropped " + what);
            }
        }
        int dimension = location.getIntOr("Dimension", 0);
        if (TransportLocation.level(dimension).isEmpty()) {
            problems.add(file + " transport " + id + ": dimension " + dimension + " is not usable");
        }
    }
}
