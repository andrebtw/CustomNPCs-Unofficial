package noppes.npcs.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import noppes.npcs.clone.CloneText;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import noppes.npcs.bank.Bank;
import noppes.npcs.bank.BankContents;
import noppes.npcs.bank.BankRegistry;
import noppes.npcs.bank.CellSettings;
import noppes.npcs.transport.Transports;
import noppes.npcs.transport.TransportLocation;
import noppes.npcs.transport.TransportRegistry;
import noppes.npcs.util.LegacyItems;
import noppes.npcs.util.LegacyWorldImport;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.constants.EnumQuestCompletion;
import noppes.npcs.constants.EnumQuestTask;
import noppes.npcs.money.PlayerMoney;
import noppes.npcs.quest.PlayerQuests;
import noppes.npcs.quest.Quest;

/**
 * GameTests for money, transport, banks and mail (stage 2d-4), run in the combat arena. Tests share one level and
 * one world folder: every category, quest and player tag a test creates is unique to it.
 */
public final class NpcEconomyGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** Tests that replace the server-wide registries: their own environment ({@code customnpcs:economy_import}). */
    static final DeferredRegister<Consumer<GameTestHelper>> IMPORT =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        FUNCTIONS.register("transport_dat_imports_with_items_upgraded", () -> NpcEconomyGameTests::transportDatImports);
        FUNCTIONS.register("dat_old_fallback_loads", () -> NpcEconomyGameTests::datOldFallbackLoads);
        FUNCTIONS.register("transport_import_runs_once", () -> NpcEconomyGameTests::transportImportRunsOnce);
        FUNCTIONS.register("import_refused_over_admin_data", () -> NpcEconomyGameTests::importRefusedOverAdminData);
        IMPORT.register("server_start_imports_transport", () -> NpcEconomyGameTests::serverStartImportsTransport);
        FUNCTIONS.register("bank_dat_imports_with_items_upgraded", () -> NpcEconomyGameTests::bankDatImports);
        FUNCTIONS.register("missing_mod_cell_item_dropped_and_logged", () -> NpcEconomyGameTests::missingModCellItem);
        FUNCTIONS.register("original_bank_form_imports", () -> NpcEconomyGameTests::originalBankFormImports);
        FUNCTIONS.register("bank_import_runs_once_and_not_over_admin_data",
                () -> NpcEconomyGameTests::bankImportOnceAndNotOverAdminData);
        FUNCTIONS.register("quest_pays_money_and_donat", () -> NpcEconomyGameTests::questPaysMoneyAndDonat);
        FUNCTIONS.register("travel_pays_and_teleports", () -> NpcEconomyGameTests::travelPaysAndTeleports);
        FUNCTIONS.register("travel_locked_refused", () -> NpcEconomyGameTests::travelLockedRefused);
        FUNCTIONS.register("travel_short_of_money_or_items_takes_nothing",
                () -> NpcEconomyGameTests::travelShortTakesNothing);
        FUNCTIONS.register("travel_to_missing_level_charges_nothing", () -> NpcEconomyGameTests::travelMissingLevel);
        FUNCTIONS.register("creative_travel_is_free", () -> NpcEconomyGameTests::creativeTravelIsFree);
        FUNCTIONS.register("travel_across_dimensions", () -> NpcEconomyGameTests::travelAcrossDimensions);
        FUNCTIONS.register("travel_twice_pays_twice_only_when_affordable",
                () -> NpcEconomyGameTests::travelTwicePaysTwice);
        FUNCTIONS.register("travel_blocked_takes_nothing", () -> NpcEconomyGameTests::travelBlockedTakesNothing);
        FUNCTIONS.register("fix_inventory_upgrades_and_drops", () -> NpcEconomyGameTests::fixInventoryUpgradesAndDrops);
    }

    private NpcEconomyGameTests() {}

    static final String FIXTURE = "/data/customnpcs/gametest_fixture/economy/";

    /** Writes {@code economy/<fixture>.dat.json} (CloneText) gzip-compressed to {@code target}, creating its folders. */
    static void installDat(String fixture, Path target) {
        try (InputStream in = NpcEconomyGameTests.class.getResourceAsStream(FIXTURE + fixture + ".dat.json")) {
            if (in == null) {
                throw new IllegalStateException("missing fixture " + FIXTURE + fixture + ".dat.json");
            }
            CompoundTag tag = CloneText.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            Files.createDirectories(target.getParent());
            NbtIo.writeCompressed(tag, target);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (CloneText.ParseException e) {
            throw new IllegalStateException("bad fixture " + fixture, e);
        }
    }

    private static void transportDatImports(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "transport_dat_imports_with_items_upgraded");
        try {
            Path file = root.resolve("transport.dat");
            installDat("transport", file);
            byte[] before = Files.readAllBytes(file);
            TransportRegistry registry = new TransportRegistry();
            List<String> problems = new ArrayList<>();

            h.assertTrue(LegacyWorldImport.importTransport(registry, root, h.getLevel().registryAccess(), problems),
                    "imported");

            TransportLocation port = registry.location(9001);
            h.assertTrue(port != null, "location 9001");
            h.assertValueEqual("GtPort", port.name(), "name");
            h.assertValueEqual(1, port.type(), "type");
            h.assertValueEqual(new BlockPos(2, 1, 2), port.pos(), "position");
            h.assertValueEqual(5L, port.cost(), "cost");
            h.assertValueEqual(1, port.costItems().size(), "cost items");
            CompoundTag log = port.costItems().getCompoundOrEmpty(0);
            h.assertValueEqual("minecraft:oak_log", log.getStringOr("id", "?"), "1.12.2 log upgraded");
            h.assertValueEqual(2, log.getIntOr("count", 0), "count");
            h.assertValueEqual("Towns", registry.category(2).title(), "category");
            h.assertTrue(registry.location(9002) != null && registry.location(9002).dimension() == -1, "location 9002");
            TransportLocation modded = registry.location(9003);
            h.assertTrue(modded != null, "location 9003 kept");
            h.assertTrue(modded.costItems().isEmpty(), "unknown coin gone");
            h.assertTrue(problems.stream().anyMatch(d -> d.contains("transport 9003") && d.contains("othermod:coin")),
                    "dropped coin logged with the location id");
            h.assertTrue(problems.stream().anyMatch(d -> d.contains("transport 9003") && d.contains("dimension 7")),
                    "unusable dimension logged");
            h.assertTrue(problems.stream().noneMatch(d -> d.contains("transport 9001") || d.contains("transport 9002")),
                    "nothing else logged");
            h.assertTrue(registry.imported1122().isPresent(), "marked");
            h.assertTrue(Arrays.equals(before, Files.readAllBytes(file)), "1.12.2 file untouched");
            h.succeed();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            NpcStoryGameTests.deleteTree(root);
        }
    }

    private static void datOldFallbackLoads(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "dat_old_fallback_loads");
        try {
            Files.createDirectories(root);
            Files.write(root.resolve("transport.dat"), new byte[] {1, 2, 3, 4});
            installDat("transport", root.resolve("transport.dat_old"));
            TransportRegistry registry = new TransportRegistry();

            h.assertTrue(LegacyWorldImport.importTransport(registry, root, h.getLevel().registryAccess()), "imported");
            h.assertTrue(registry.location(9001) != null, "location 9001 from the backup");
            h.succeed();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            NpcStoryGameTests.deleteTree(root);
        }
    }

    private static void transportImportRunsOnce(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "transport_import_runs_once");
        try {
            installDat("transport", root.resolve("transport.dat"));
            TransportRegistry registry = new TransportRegistry();
            h.assertTrue(LegacyWorldImport.importTransport(registry, root, h.getLevel().registryAccess()), "first");
            registry.removeLocation(9002);
            long stamp = registry.imported1122().getAsLong();

            h.assertFalse(LegacyWorldImport.importTransport(registry, root, h.getLevel().registryAccess()), "second");
            h.assertTrue(registry.location(9002) == null, "the removed location does not come back");
            h.assertValueEqual(stamp, registry.imported1122().getAsLong(), "stamp unchanged");
            h.succeed();
        } finally {
            NpcStoryGameTests.deleteTree(root);
        }
    }

    private static void importRefusedOverAdminData(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "import_refused_over_admin_data");
        try {
            installDat("transport", root.resolve("transport.dat"));
            TransportRegistry registry = new TransportRegistry();
            TransportLocation own = new TransportLocation();
            own.setName("GtAdminSpot");
            registry.saveLocation(1, own);
            List<String> problems = new ArrayList<>();

            h.assertFalse(LegacyWorldImport.importTransport(registry, root, h.getLevel().registryAccess(), problems),
                    "refused");
            h.assertTrue(registry.location(9001) == null, "nothing imported");
            h.assertTrue(registry.byName("GtAdminSpot") != null, "admin location kept");
            h.assertTrue(registry.imported1122().isEmpty(), "not marked");
            h.assertValueEqual(1, problems.size(), "one warning");
            h.succeed();
        } finally {
            NpcStoryGameTests.deleteTree(root);
        }
    }

    private static void bankDatImports(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "bank_dat_imports_with_items_upgraded");
        try {
            Path bankFile = root.resolve("bank.dat");
            Path publicFile = root.resolve("banks").resolve("9001.dat");
            installDat("bank", bankFile);
            installDat("banks/9001", publicFile);
            byte[] bankBefore = Files.readAllBytes(bankFile);
            byte[] publicBefore = Files.readAllBytes(publicFile);
            BankRegistry registry = new BankRegistry();
            List<String> problems = new ArrayList<>();

            h.assertTrue(LegacyWorldImport.importBanks(registry, root, h.getLevel().registryAccess(), problems),
                    "imported");

            Bank bank = registry.bank(9001);
            h.assertTrue(bank != null, "bank 9001");
            h.assertValueEqual("GtVault", bank.name(), "name");
            h.assertTrue(bank.isPublic(), "public");
            h.assertValueEqual(2, bank.cells().size(), "cells");
            CellSettings cell0 = bank.cells().get(0);
            h.assertValueEqual("minecraft:poppy", cell0.openItem().getStringOr("id", "?"), "1.12.2 flower upgraded");
            h.assertValueEqual(4, cell0.openMoney(), "open price kept");
            BankContents contents = registry.publicContents(9001);
            h.assertValueEqual(27, contents.slots(0), "public slots");
            h.assertValueEqual(1, contents.items(0).size(), "public items");
            CompoundTag log = contents.items(0).getCompoundOrEmpty(0);
            h.assertValueEqual("minecraft:oak_log", log.getStringOr("id", "?"), "1.12.2 log upgraded");
            h.assertValueEqual(3, log.getIntOr("count", 0), "count");
            h.assertValueEqual(4, (int) log.getByteOr("Slot", (byte) -1), "slot");
            h.assertTrue(registry.imported1122().isPresent(), "marked");
            h.assertTrue(Arrays.equals(bankBefore, Files.readAllBytes(bankFile)), "bank.dat untouched");
            h.assertTrue(Arrays.equals(publicBefore, Files.readAllBytes(publicFile)), "public file untouched");
            h.succeed();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            NpcStoryGameTests.deleteTree(root);
        }
    }

    private static void missingModCellItem(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "missing_mod_cell_item_dropped_and_logged");
        try {
            installDat("bank", root.resolve("bank.dat"));
            BankRegistry registry = new BankRegistry();
            List<String> problems = new ArrayList<>();

            h.assertTrue(LegacyWorldImport.importBanks(registry, root, h.getLevel().registryAccess(), problems),
                    "imported");

            Bank bank = registry.bank(9001);
            h.assertTrue(bank != null, "bank 9001");
            CellSettings cell1 = bank.cells().get(1);
            h.assertTrue(cell1.upgradeItem().isEmpty(), "unknown coin gone");
            h.assertValueEqual(27, cell1.maxSlots(), "rest of the cell loaded");
            h.assertValueEqual(7, cell1.upgradeMoney(), "upgrade price kept");
            h.assertTrue(problems.stream().anyMatch(d -> d.contains("bank 9001") && d.contains("othermod:coin")),
                    "dropped coin logged with the bank id");
            h.assertTrue(problems.stream().noneMatch(d -> d.contains("minecraft:red_flower")), "flower not logged");
            h.succeed();
        } finally {
            NpcStoryGameTests.deleteTree(root);
        }
    }

    private static void originalBankFormImports(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "original_bank_form_imports");
        try {
            installDat("bank_original", root.resolve("bank.dat"));
            BankRegistry registry = new BankRegistry();

            h.assertTrue(LegacyWorldImport.importBanks(registry, root, h.getLevel().registryAccess()), "imported");

            Bank bank = registry.bank(9002);
            h.assertTrue(bank != null, "bank 9002");
            h.assertValueEqual(2, bank.cells().size(), "two cells");
            h.assertValueEqual("minecraft:poppy", bank.cells().get(0).openItem().getStringOr("id", "?"),
                    "open item upgraded before the cells were built");
            h.assertValueEqual("minecraft:oak_log", bank.cells().get(1).upgradeItem().getStringOr("id", "?"),
                    "upgrade item upgraded");
            h.assertTrue(bank.cells().get(0).upgradeItem().isEmpty(), "cell 0 has no upgrade");
            h.succeed();
        } finally {
            NpcStoryGameTests.deleteTree(root);
        }
    }

    private static void bankImportOnceAndNotOverAdminData(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "bank_import_runs_once_and_not_over_admin_data");
        Path otherRoot = NpcStoryGameTests.privateRoot(h, "bank_import_refused_over_admin_data");
        try {
            installDat("bank", root.resolve("bank.dat"));
            BankRegistry registry = new BankRegistry();
            h.assertTrue(LegacyWorldImport.importBanks(registry, root, h.getLevel().registryAccess()), "first");
            registry.remove(9001);
            long stamp = registry.imported1122().getAsLong();

            h.assertFalse(LegacyWorldImport.importBanks(registry, root, h.getLevel().registryAccess()), "second");
            h.assertTrue(registry.bank(9001) == null, "the removed bank does not come back");
            h.assertValueEqual(stamp, registry.imported1122().getAsLong(), "stamp unchanged");

            installDat("bank", otherRoot.resolve("bank.dat"));
            BankRegistry admin = new BankRegistry();
            CompoundTag ownTag = new CompoundTag();
            ownTag.putInt("BankID", -1);
            ownTag.putString("Username", "GtAdminBank");
            admin.save(Bank.load(ownTag));
            List<String> problems = new ArrayList<>();
            h.assertFalse(LegacyWorldImport.importBanks(admin, otherRoot, h.getLevel().registryAccess(), problems),
                    "refused");
            h.assertTrue(admin.bank(9001) == null, "nothing imported");
            h.assertTrue(admin.banks().stream().anyMatch(b -> b.name().equals("GtAdminBank")), "admin bank kept");
            h.assertTrue(admin.imported1122().isEmpty(), "not marked");
            h.assertValueEqual(1, problems.size(), "one warning");
            h.succeed();
        } finally {
            NpcStoryGameTests.deleteTree(root);
            NpcStoryGameTests.deleteTree(otherRoot);
        }
    }

    private static void serverStartImportsTransport(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        DimensionDataStorage storage = server.overworld().getDataStorage();
        TransportRegistry previous = TransportRegistry.get(server);
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("customnpcs").resolve("transport.dat");
        try {
            installDat("transport", file);
            TransportRegistry fresh = new TransportRegistry();
            storage.set(TransportRegistry.TYPE, fresh);

            LegacyWorldImport.run(server);

            h.assertTrue(TransportRegistry.get(server) == fresh, "the server registry is the fresh one");
            h.assertTrue(fresh.location(9001) != null, "location 9001 imported at server start");
            h.succeed();
        } finally {
            storage.set(TransportRegistry.TYPE, previous);
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private static void fixInventoryUpgradesAndDrops(GameTestHelper h) {
        CompoundTag holder = new CompoundTag();
        ListTag list = new ListTag();
        list.add(legacySlot(0, "minecraft:red_flower", 3));
        list.add(legacySlot(1, "othermod:widget", 1));
        holder.put("NpcMiscInv", list);
        holder.putInt("NpcMiscInvSize", 2);
        List<String> dropped = new ArrayList<>();
        new LegacyItems(h.getLevel().registryAccess()).fixInventory(holder, "inv", dropped);

        ListTag fixed = holder.getListOrEmpty("NpcMiscInv");
        h.assertValueEqual(1, fixed.size(), "entries kept");
        CompoundTag kept = fixed.getCompoundOrEmpty(0);
        h.assertValueEqual("minecraft:poppy", kept.getStringOr("id", "?"), "upgraded id");
        h.assertValueEqual(3, kept.getIntOr("count", 0), "count");
        h.assertTrue(dropped.stream().anyMatch(d -> d.contains("othermod:widget") && d.contains("slot 1")),
                "dropped item reported");
        h.succeed();
    }

    /** A 1.12.2 {@code nbtItemStackList} entry: {@code Slot} plus the item fields flat. */
    private static CompoundTag legacySlot(int slot, String id, int count) {
        CompoundTag entry = new CompoundTag();
        entry.putInt("Slot", slot);
        entry.putString("id", id);
        entry.putByte("Count", (byte) count);
        entry.putShort("Damage", (short) 0);
        return entry;
    }

    private static void questPaysMoneyAndDonat(GameTestHelper h) {
        String category = "GtPayMoney";
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtPayMoneyP");
        try {
            Quest q = NpcStoryGameTests.newQuest("GtPayMoney", EnumQuestCompletion.Instant,
                    NpcStoryGameTests.objective(EnumQuestTask.MANUAL, "GtPayMoneyTask", 1));
            q.setRewardMoney(40);
            q.setRewardDonat(3);
            q = NpcStoryGameTests.quests(h).save(category, q);
            h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start");

            PlayerQuests.setProgress(player, q, q.objectives().get(0), 1);

            h.assertValueEqual(40L, PlayerMoney.of(player).coins(), "coins");
            h.assertValueEqual(3L, PlayerMoney.of(player).donat(), "donat");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.quests(h).deleteCategory(category);
        }
    }

    // ---- transport: unlocking and travelling

    private static TransportLocation travelLocation(GameTestHelper h, String category, String name, int type,
            int dimension) {
        TransportRegistry registry = TransportRegistry.get(h.getLevel().getServer());
        int categoryId = registry.saveCategory(-1, category).id;
        TransportLocation loc = new TransportLocation();
        loc.setName(name);
        loc.setType(type);
        loc.setDimension(dimension);
        loc.setPos(h.absolutePos(new BlockPos(4, 1, 4)));
        return registry.saveLocation(categoryId, loc);
    }

    private static void costs(TransportLocation loc, long coins, int dirt) {
        loc.setCost(coins);
        if (dirt > 0) {
            CompoundTag item = new CompoundTag();
            item.putString("id", "minecraft:dirt");
            item.putInt("count", dirt);
            ListTag list = new ListTag();
            list.add(item);
            loc.setCostItems(list);
        }
    }

    private static void removeCategory(GameTestHelper h, String category, TransportLocation... locs) {
        TransportRegistry registry = TransportRegistry.get(h.getLevel().getServer());
        for (TransportLocation loc : locs) { registry.removeLocation(loc.id()); }
        for (var c : new ArrayList<>(registry.categories())) {
            if (c.title().equals(category)) { registry.removeCategory(c.id); }
        }
    }

    private static int dirt(ServerPlayer player) {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.DIRT)) { count += stack.getCount(); }
        }
        return count;
    }

    private static void travelPaysAndTeleports(GameTestHelper h) {
        String category = "GtTravelA";
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtTravelAP", "GtTravelAPlayer");
        TransportLocation loc = travelLocation(h, category, "GtTravelAPort", 0, 0);
        try {
            loc.setYawPitch(90f, 10f);
            costs(loc, 5, 2);
            Transports.unlock(player, loc.id());
            PlayerMoney.of(player).setCoins(8);
            player.getInventory().add(new ItemStack(Items.DIRT, 3));

            h.assertValueEqual(Transports.TravelResult.TRAVELLED, Transports.travel(player, loc.id()), "result");

            h.assertTrue(player.level() == h.getLevel(), "in the overworld test level");
            h.assertValueEqual(h.absoluteVec(new Vec3(4.5, 1, 4.5)), player.position(), "block centre");
            h.assertValueEqual(90f, player.getYRot(), "yaw");
            h.assertValueEqual(3L, PlayerMoney.of(player).coins(), "coins");
            h.assertValueEqual(1, dirt(player), "dirt");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeCategory(h, category, loc);
        }
    }

    private static void travelLockedRefused(GameTestHelper h) {
        String category = "GtTravelLock";
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtTravelLockP", "GtTravelLockPlayer");
        TransportLocation locked = travelLocation(h, category, "GtTravelLockA", 0, 0);
        TransportLocation open = travelLocation(h, category, "GtTravelLockB", 1, 0);
        try {
            h.assertValueEqual(Transports.TravelResult.LOCKED, Transports.travel(player, locked.id()), "type 0");
            h.assertValueEqual(Transports.TravelResult.TRAVELLED, Transports.travel(player, open.id()), "type 1");
            h.assertValueEqual(Transports.TravelResult.UNKNOWN, Transports.travel(player, 987654), "unknown id");
            h.assertFalse(Transports.unlock(player, 987654), "unknown id cannot be unlocked");
            h.assertTrue(Transports.unlock(player, locked.id()), "unlock");
            h.assertFalse(Transports.unlock(player, locked.id()), "already unlocked");
            h.assertValueEqual(Transports.TravelResult.TRAVELLED, Transports.travel(player, locked.id()), "unlocked");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeCategory(h, category, locked, open);
        }
    }

    private static void travelShortTakesNothing(GameTestHelper h) {
        String category = "GtTravelShort";
        List<net.minecraft.network.chat.Component> messages = new ArrayList<>();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtTravelShortPlayer", messages::add);
        TransportLocation loc = travelLocation(h, category, "GtTravelShortPort", 1, 0);
        try {
            costs(loc, 5, 2);
            player.getInventory().add(new ItemStack(Items.DIRT, 3));
            PlayerMoney.of(player).setCoins(4);

            h.assertValueEqual(Transports.TravelResult.NO_MONEY, Transports.travel(player, loc.id()), "money");
            h.assertValueEqual(4L, PlayerMoney.of(player).coins(), "coins kept");
            h.assertValueEqual(3, dirt(player), "dirt kept");
            h.assertTrue(messages.stream().anyMatch(m -> m.getString().contains("enough money")), "money message");

            player.getInventory().clearContent();
            player.getInventory().add(new ItemStack(Items.DIRT, 1));
            PlayerMoney.of(player).setCoins(8);
            h.assertValueEqual(Transports.TravelResult.NO_ITEMS, Transports.travel(player, loc.id()), "items");
            h.assertValueEqual(8L, PlayerMoney.of(player).coins(), "coins kept");
            h.assertValueEqual(1, dirt(player), "dirt kept");
            h.assertTrue(messages.stream().anyMatch(m -> m.getString().contains("enough items")), "item message");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeCategory(h, category, loc);
        }
    }

    /** Review Focus 2: an unusable level is refused before anything is charged. */
    private static void travelMissingLevel(GameTestHelper h) {
        String category = "GtTravelNoLevel";
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtTravelNoLevelP", "GtTravelNoLevelPlayer");
        TransportLocation loc = travelLocation(h, category, "GtTravelNoLevelPort", 1, 7);
        try {
            costs(loc, 5, 2);
            player.getInventory().add(new ItemStack(Items.DIRT, 3));
            PlayerMoney.of(player).setCoins(8);

            h.assertValueEqual(Transports.TravelResult.NO_LEVEL, Transports.travel(player, loc.id()), "result");
            h.assertValueEqual(8L, PlayerMoney.of(player).coins(), "coins kept");
            h.assertValueEqual(3, dirt(player), "dirt kept");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeCategory(h, category, loc);
        }
    }

    private static void creativeTravelIsFree(GameTestHelper h) {
        String category = "GtTravelFree";
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        TransportLocation loc = travelLocation(h, category, "GtTravelFreePort", 1, 0);
        try {
            costs(loc, 5, 2);
            h.assertValueEqual(0L, PlayerMoney.of(player).coins(), "no coins");
            h.assertValueEqual(Transports.TravelResult.TRAVELLED, Transports.travel(player, loc.id()), "result");
            h.assertValueEqual(0L, PlayerMoney.of(player).coins(), "still no coins");
            h.succeed();
        } finally {
            removeCategory(h, category, loc);
        }
    }

    private static void travelAcrossDimensions(GameTestHelper h) {
        String category = "GtTravelNether";
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtTravelNetherP", "GtTravelNetherPlayer");
        TransportLocation loc = travelLocation(h, category, "GtTravelNetherPort", 1, -1);
        try {
            h.assertValueEqual(Transports.TravelResult.TRAVELLED, Transports.travel(player, loc.id()), "result");
            h.assertValueEqual(net.minecraft.world.level.Level.NETHER, player.level().dimension(), "level");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeCategory(h, category, loc);
        }
    }

    /** A teleport that does not happen (here a removed player) takes nothing and says nothing. */
    private static void travelBlockedTakesNothing(GameTestHelper h) {
        String category = "GtTravelBlocked";
        List<net.minecraft.network.chat.Component> messages = new ArrayList<>();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtTravelBlockedPlayer", messages::add);
        TransportLocation loc = travelLocation(h, category, "GtTravelBlockedPort", 1, 0);
        try {
            costs(loc, 5, 2);
            player.getInventory().add(new ItemStack(Items.DIRT, 3));
            PlayerMoney.of(player).setCoins(8);
            player.discard();

            h.assertValueEqual(Transports.TravelResult.BLOCKED, Transports.travel(player, loc.id()), "result");
            h.assertValueEqual(8L, PlayerMoney.of(player).coins(), "coins kept");
            h.assertValueEqual(3, dirt(player), "dirt kept");
            h.assertTrue(messages.stream().noneMatch(m -> m.getString().contains("leaving")), "no go-way message");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeCategory(h, category, loc);
        }
    }

    /** Travelling twice charges twice only while the player can afford it. */
    private static void travelTwicePaysTwice(GameTestHelper h) {
        String category = "GtTravelTwice";
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtTravelTwiceP", "GtTravelTwicePlayer");
        TransportLocation loc = travelLocation(h, category, "GtTravelTwicePort", 1, 0);
        try {
            costs(loc, 5, 0);
            PlayerMoney.of(player).setCoins(8);
            h.assertValueEqual(Transports.TravelResult.TRAVELLED, Transports.travel(player, loc.id()), "first");
            h.assertValueEqual(Transports.TravelResult.NO_MONEY, Transports.travel(player, loc.id()), "second");
            h.assertValueEqual(3L, PlayerMoney.of(player).coins(), "charged once");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeCategory(h, category, loc);
        }
    }
}
