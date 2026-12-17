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
import noppes.npcs.bank.Banks;
import noppes.npcs.bank.Banks.CellResult;
import noppes.npcs.bank.BankContents;
import noppes.npcs.bank.BankRegistry;
import noppes.npcs.bank.CellSettings;
import noppes.npcs.transport.Transports;
import noppes.npcs.transport.TransportLocation;
import noppes.npcs.transport.TransportRegistry;
import noppes.npcs.util.CostItems;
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
import noppes.npcs.constants.EnumQuestRepeat;
import noppes.npcs.dialog.Dialog;
import noppes.npcs.dialog.DialogRegistry;
import noppes.npcs.mail.MailOutbox;
import noppes.npcs.mail.Mails;
import noppes.npcs.mail.PlayerMail;
import noppes.npcs.mail.PlayerMailData;
import noppes.npcs.registry.NpcAttachments;
import noppes.npcs.quest.LegacyImportRecord;
import noppes.npcs.roles.JobItemGiver;
import noppes.npcs.roles.data.PlayerItemGiverData;
import noppes.npcs.quest.LegacyPlayerImport;
import net.minecraft.nbt.NbtOps;
import java.util.Set;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import java.util.UUID;

/**
 * GameTests for money, transport, banks and mail (stage 2d-4), run in the combat arena. Tests share one level and
 * one world folder: every category, quest and player tag a test creates is unique to it.
 */
public final class NpcEconomyGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** Outbox tests: they swap and expire the server-wide outbox, so they run in {@link MailOutboxEnvironment}. */
    static final DeferredRegister<Consumer<GameTestHelper>> OUTBOX =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** Tests that replace the server-wide registries: their own environment ({@code customnpcs:economy_import}). */
    static final DeferredRegister<Consumer<GameTestHelper>> IMPORT =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /**
     * The exit test: it replaces the server registries and writes {@code <world>/customnpcs/} like {@link #IMPORT}, so it
     * has its own environment ({@code customnpcs:economy_exit}) and never runs beside an import test.
     */
    static final DeferredRegister<Consumer<GameTestHelper>> EXIT =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        FUNCTIONS.register("transport_dat_imports_with_items_upgraded", () -> NpcEconomyGameTests::transportDatImports);
        FUNCTIONS.register("dat_old_fallback_loads", () -> NpcEconomyGameTests::datOldFallbackLoads);
        FUNCTIONS.register("transport_import_runs_once", () -> NpcEconomyGameTests::transportImportRunsOnce);
        FUNCTIONS.register("import_refused_over_admin_data", () -> NpcEconomyGameTests::importRefusedOverAdminData);
        IMPORT.register("server_start_imports_transport", () -> NpcEconomyGameTests::serverStartImportsTransport);
        EXIT.register("exit_legacy_world_economy", () -> NpcEconomyGameTests::exitLegacyWorldEconomy);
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
        FUNCTIONS.register("open_first_cell_pays_and_starts_at_start_slots", () -> NpcEconomyGameTests::openFirstCell);
        FUNCTIONS.register("open_needs_previous_full_or_free", () -> NpcEconomyGameTests::openNeedsPreviousFullOrFree);
        FUNCTIONS.register("open_after_previous_cell_past_its_max", () -> NpcEconomyGameTests::openAfterPastMax);
        FUNCTIONS.register("zero_start_cell_refused_without_charge", () -> NpcEconomyGameTests::zeroStartRefused);
        FUNCTIONS.register("upgrade_charges_per_slot_and_stops_at_max", () -> NpcEconomyGameTests::upgradeCharges);
        FUNCTIONS.register("upgrade_short_takes_nothing", () -> NpcEconomyGameTests::upgradeShortTakesNothing);
        FUNCTIONS.register("public_bank_shared_and_access_list", () -> NpcEconomyGameTests::publicBankShared);
        FUNCTIONS.register("only_owner_opens_public_cells", () -> NpcEconomyGameTests::onlyOwnerOpensPublicCells);
        FUNCTIONS.register("shrunk_settings_keep_items", () -> NpcEconomyGameTests::shrunkSettingsKeepItems);
        FUNCTIONS.register("quest_mail_delivered_at_turn_in", () -> NpcEconomyGameTests::questMailDelivered);
        FUNCTIONS.register("dialog_mail_sent_by_hook", () -> NpcEconomyGameTests::dialogMailSentByHook);
        FUNCTIONS.register("read_starts_quest_once", () -> NpcEconomyGameTests::readStartsQuestOnce);
        FUNCTIONS.register("unarrived_mail_cannot_be_read", () -> NpcEconomyGameTests::unarrivedMailCannotBeRead);
        FUNCTIONS.register("take_money_twice_pays_once", () -> NpcEconomyGameTests::takeMoneyTwicePaysOnce);
        FUNCTIONS.register("ransom_blocks_items_until_paid", () -> NpcEconomyGameTests::ransomBlocksItems);
        FUNCTIONS.register("return_to_sender", () -> NpcEconomyGameTests::returnToSender);
        FUNCTIONS.register("return_without_uuid_to_offline_sender_keeps_mail",
                () -> NpcEconomyGameTests::returnWithoutUuidKeepsMail);
        FUNCTIONS.register("returned_mail_cannot_be_returned_again", () -> NpcEconomyGameTests::returnedNotReturnedAgain);
        FUNCTIONS.register("delete_modes", () -> NpcEconomyGameTests::deleteModes);
        FUNCTIONS.register("outbox_delivers_once_at_login", () -> NpcEconomyGameTests::outboxDeliversOnceAtLogin);
        OUTBOX.register("outbox_mail_not_redelivered_after_player_save",
                () -> NpcEconomyGameTests::outboxMailNotRedeliveredAfterSave);
        OUTBOX.register("outbox_mail_redelivered_when_player_file_lost",
                () -> NpcEconomyGameTests::outboxMailRedeliveredWhenFileLost);
        OUTBOX.register("outbox_entry_dropped_after_player_save",
                () -> NpcEconomyGameTests::outboxEntryDroppedAfterSave);
        OUTBOX.register("outbox_mail_expires_after_90_days", () -> NpcEconomyGameTests::outboxMailExpires);
        OUTBOX.register("received_ids_pruned_after_expiry", () -> NpcEconomyGameTests::receivedIdsPruned);
        FUNCTIONS.register("expired_mail_removed_on_check", () -> NpcEconomyGameTests::expiredMailRemovedOnCheck);
        FUNCTIONS.register("old_outbox_mail_survives_check_after_login",
                () -> NpcEconomyGameTests::oldOutboxMailSurvivesCheck);
        FUNCTIONS.register("import_fills_economy_attachments", () -> NpcEconomyGameTests::importFillsEconomyAttachments);
        FUNCTIONS.register("original_bank_list_imports", () -> NpcEconomyGameTests::originalBankListImports);
        FUNCTIONS.register("bank_list_cell_clash_keeps_both", () -> NpcEconomyGameTests::bankListCellClashKeepsBoth);
        FUNCTIONS.register("import_after_2d3_adds_new_sections_once", () -> NpcEconomyGameTests::importAfter2d3);
        FUNCTIONS.register("economy_sections_keep_player_data", () -> NpcEconomyGameTests::economySectionsKeepPlayerData);
        FUNCTIONS.register("banks_import_without_json", () -> NpcEconomyGameTests::banksImportWithoutJson);
        FUNCTIONS.register("imported_old_mail_survives_expiry_check", () -> NpcEconomyGameTests::importedOldMailSurvives);
        FUNCTIONS.register("unreadable_bank_file_retries_only_banks", () -> NpcEconomyGameTests::unreadableBankFileRetries);
        FUNCTIONS.register("item_giver_import_section", () -> NpcEconomyGameTests::itemGiverImportSection);
        FUNCTIONS.register("item_giver_import_skips_unreadable_file_section_only",
                () -> NpcEconomyGameTests::itemGiverImportSkipsUnreadableFile);
        FUNCTIONS.register("money_get_set_add", () -> NpcEconomyGameTests::moneyGetSetAdd);
        FUNCTIONS.register("money_pay_takes_commission", () -> NpcEconomyGameTests::moneyPayTakesCommission);
        FUNCTIONS.register("money_pay_short_is_an_error", () -> NpcEconomyGameTests::moneyPayShort);
        FUNCTIONS.register("money_pay_self_refused", () -> NpcEconomyGameTests::moneyPaySelfRefused);
        FUNCTIONS.register("money_set_needs_gamemaster", () -> NpcEconomyGameTests::moneySetNeedsGamemaster);
        FUNCTIONS.register("transport_list_shows_location", () -> NpcEconomyGameTests::transportListShowsLocation);
        FUNCTIONS.register("transport_unlock_lock_travel", () -> NpcEconomyGameTests::transportUnlockLockTravel);
        FUNCTIONS.register("transport_unknown_is_an_error", () -> NpcEconomyGameTests::transportUnknownIsAnError);
        FUNCTIONS.register("bank_list_shows_bank", () -> NpcEconomyGameTests::bankListShowsBank);
        FUNCTIONS.register("mail_send_and_list", () -> NpcEconomyGameTests::mailSendAndList);
        FUNCTIONS.register("economy_commands_need_gamemaster", () -> NpcEconomyGameTests::economyCommandsNeedGamemaster);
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

    /**
     * Exit test: a 1.12.2 world's {@code customnpcs/} (transport, banks, one player file) imports at server start and
     * login; the player travels to the imported location paying its upgraded cost, the public bank holds its upgraded
     * items, the imported letter is listed, and a quest pays money and sends mail.
     */
    private static void exitLegacyWorldEconomy(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        DimensionDataStorage storage = server.overworld().getDataStorage();
        TransportRegistry previousTransport = TransportRegistry.get(server);
        BankRegistry previousBanks = BankRegistry.get(server);
        Path root = server.getWorldPath(LevelResource.ROOT).resolve("customnpcs");
        Path playerdata = root.resolve("playerdata");
        UUID uuid = UUID.randomUUID();
        String category = "GtExitEco";
        ServerPlayer player = null;
        try {
            installDat("transport", root.resolve("transport.dat"));
            installDat("bank", root.resolve("bank.dat"));
            installDat("banks/9001", root.resolve("banks").resolve("9001.dat"));
            installLegacyBuyer(playerdata, uuid, true);
            TransportRegistry transport = new TransportRegistry();
            BankRegistry banks = new BankRegistry();
            storage.set(TransportRegistry.TYPE, transport);
            storage.set(BankRegistry.TYPE, banks);

            LegacyWorldImport.run(server);

            player = NpcCommandGameTests.survivalServerPlayer(h, "GtExitEcoPlayer", uuid, m -> {});
            player.addTag("GtExitEcoP");
            h.assertValueEqual(120L, PlayerMoney.of(player).coins(), "coins imported at login");

            player.getInventory().add(new ItemStack(Items.OAK_LOG, 2));
            h.assertValueEqual(2, count(player, Items.OAK_LOG), "2 oak logs given");
            var travel = console(h, "noppes transport travel @a[tag=GtExitEcoP] GtPort");
            h.assertTrue(travel.messages().contains("Player \"GtExitEcoPlayer\" travelled to 9001"),
                    "travel reply: " + travel.messages() + travel.error());
            h.assertValueEqual(new BlockPos(2, 1, 2), player.blockPosition(), "arrived at GtPort");
            h.assertValueEqual(115L, PlayerMoney.of(player).coins(), "5 coins paid");
            h.assertValueEqual(0, count(player, Items.OAK_LOG), "the 2 oak logs (1.12.2 minecraft:log) taken");

            h.assertTrue(banks.bank(9001) != null, "bank 9001 imported");
            BankContents vault = banks.publicContents(9001);
            CompoundTag log = vault.items(0).getCompoundOrEmpty(0);
            h.assertValueEqual("minecraft:oak_log x3 in slot 4", log.getStringOr("id", "?") + " x"
                    + log.getIntOr("count", 0) + " in slot " + log.getByteOr("Slot", (byte) -1), "public bank item");

            var list = console(h, "noppes mail list @a[tag=GtExitEcoP,limit=1]");
            h.assertTrue(list.messages().stream().anyMatch(m -> m.endsWith(": \"GtLegacyLetter\" from Postmaster (unread)")),
                    "imported letter listed: " + list.messages() + list.error());

            Quest q = mailQuest("GtExitEcoQuest", mailTag("GtExitEcoMail", "Mayor"));
            q.setRewardMoney(10);
            q = NpcStoryGameTests.quests(h).save(category, q);
            h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start");
            PlayerQuests.setProgress(player, q, q.objectives().get(0), 1);

            h.assertValueEqual(125L, PlayerMoney.of(player).coins(), "quest reward paid");
            h.assertTrue(bySubject(player, "GtExitEcoMail") != null, "quest mail delivered");
            h.assertTrue(bySubject(player, "GtLegacyLetter") != null, "the imported letter kept");
            h.succeed();
        } finally {
            if (player != null) {
                NpcStoryGameTests.removePlayer(h, player);
            }
            NpcStoryGameTests.quests(h).deleteCategory(category);
            storage.set(TransportRegistry.TYPE, previousTransport);
            storage.set(BankRegistry.TYPE, previousBanks);
            NpcStoryGameTests.deleteTree(playerdata.resolve(uuid.toString()));
            try {
                Files.deleteIfExists(root.resolve("transport.dat"));
                Files.deleteIfExists(root.resolve("bank.dat"));
                Files.deleteIfExists(root.resolve("banks").resolve("9001.dat"));
                deleteIfEmpty(root.resolve("banks"));
                deleteIfEmpty(playerdata);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /** Deletes a folder another test may still be using only when it is empty; that test deletes it otherwise. */
    private static void deleteIfEmpty(Path dir) throws IOException {
        try {
            Files.deleteIfExists(dir);
        } catch (java.nio.file.DirectoryNotEmptyException e) {
            // another test's files are still there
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

    // ---- banks: access, cells and upgrades

    /** A 1.12.2 item compound ({@code Count} byte, {@code Damage}), as {@code Bank.load} keeps it. */
    private static CompoundTag legacyStack(String id, int count) {
        CompoundTag t = new CompoundTag();
        t.putString("id", id);
        t.putByte("Count", (byte) count);
        t.putShort("Damage", (short) 0);
        return t;
    }

    /** A bank cell in the 1.12.2 shape: start and max slots, open and upgrade costs. */
    private static CompoundTag cellTag(int start, int max, CompoundTag openItem, int openMoney, int openDonat,
            CompoundTag upgradeItem, int upgradeMoney, int upgradeDonat, boolean free) {
        CompoundTag c = new CompoundTag();
        c.putInt("StartCeil", start);
        c.putInt("MaxCeil", max);
        if (openItem != null) { c.put("CeilCurrency", openItem); }
        if (upgradeItem != null) { c.put("CeilUpgrade", upgradeItem); }
        c.putInt("CeilCurrencyMoney", openMoney);
        c.putInt("CeilCurrencyDonat", openDonat);
        c.putInt("CeilUpgradeMoney", upgradeMoney);
        c.putInt("CeilUpgradeDonat", upgradeDonat);
        c.putBoolean("Free", free);
        return c;
    }

    private static CompoundTag plainCell(int start, int max) {
        return cellTag(start, max, null, 0, 0, null, 0, 0, false);
    }

    private static CompoundTag bankTag(int id, String name, boolean isPublic, boolean whiteList, String owner,
            List<String> access, CompoundTag... cells) {
        CompoundTag b = new CompoundTag();
        if (id >= 0) { b.putInt("BankID", id); }
        b.putString("Username", name);
        b.putBoolean("IsPublic", isPublic);
        b.putBoolean("IsWhiteList", whiteList);
        b.putString("Owner", owner);
        ListTag names = new ListTag();
        for (String a : access) { names.add(net.minecraft.nbt.StringTag.valueOf(a)); }
        b.put("BankNamesPlayersAccess", names);
        ListTag list = new ListTag();
        for (CompoundTag c : cells) { list.add(c); }
        b.put("BankCells", list);
        return b;
    }

    /** A private bank saved into the server registry; remove it with {@link #removeBank}. */
    private static Bank saveBank(GameTestHelper h, String name, CompoundTag... cells) {
        return BankRegistry.get(h.getLevel().getServer()).save(Bank.load(bankTag(-1, name, false, false, "", List.of(), cells)));
    }

    private static void removeBank(GameTestHelper h, Bank... banks) {
        for (Bank bank : banks) { BankRegistry.get(h.getLevel().getServer()).remove(bank.id()); }
    }

    private static int count(ServerPlayer player, net.minecraft.world.item.Item item) {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) { count += stack.getCount(); }
        }
        return count;
    }

    private static boolean said(List<net.minecraft.network.chat.Component> messages, String key) {
        return messages.stream().anyMatch(m -> m.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().equals(key));
    }

    private static void openFirstCell(GameTestHelper h) {
        List<net.minecraft.network.chat.Component> messages = new ArrayList<>();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtBankOpenPlayer", messages::add);
        Bank bank = saveBank(h, "GtBankOpen", cellTag(27, 54, legacyStack("minecraft:diamond", 1), 10, 2, null, 0, 0, false));
        try {
            PlayerMoney money = PlayerMoney.of(player);
            h.assertValueEqual(CellResult.NO_ITEMS, Banks.openCell(player, bank, 0), "no diamond");
            h.assertTrue(said(messages, "hover.operation.not.items"), "items message");
            player.getInventory().add(new ItemStack(Items.DIAMOND, 1));
            h.assertValueEqual(CellResult.NO_MONEY, Banks.openCell(player, bank, 0), "no coins");
            h.assertTrue(said(messages, "hover.operation.not.money"), "money message");
            money.setCoins(10);
            h.assertValueEqual(CellResult.NO_DONAT, Banks.openCell(player, bank, 0), "no donations");
            h.assertTrue(said(messages, "hover.operation.not.donat"), "donat message");
            h.assertValueEqual(1, count(player, Items.DIAMOND), "diamond kept");
            h.assertValueEqual(10L, money.coins(), "coins kept");
            h.assertValueEqual(0, Banks.contents(player, bank).slots(0), "still locked");

            money.addDonat(2);
            h.assertValueEqual(CellResult.DONE, Banks.openCell(player, bank, 0), "opened");
            h.assertValueEqual(27, Banks.contents(player, bank).slots(0), "start slots");
            h.assertValueEqual(0, count(player, Items.DIAMOND), "diamond taken");
            h.assertValueEqual(0L, money.coins(), "coins taken");
            h.assertValueEqual(0L, money.donat(), "donations taken");

            player.getInventory().add(new ItemStack(Items.DIAMOND, 1));
            money.setCoins(10);
            money.setDonat(2);
            h.assertValueEqual(CellResult.ALREADY_OPEN, Banks.openCell(player, bank, 0), "again");
            h.assertValueEqual(1, count(player, Items.DIAMOND), "second diamond kept");
            h.assertValueEqual(10L, money.coins(), "second coins kept");
            h.assertValueEqual(2L, money.donat(), "second donations kept");
            h.assertValueEqual(CellResult.NO_SUCH_CELL, Banks.openCell(player, bank, 5), "no such cell");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeBank(h, bank);
        }
    }

    private static void openNeedsPreviousFullOrFree(GameTestHelper h) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtBankPrevPlayer");
        Bank strict = saveBank(h, "GtBankPrevStrict", cellTag(9, 27, null, 0, 0, null, 0, 0, false), plainCell(9, 27));
        Bank loose = saveBank(h, "GtBankPrevFree", cellTag(9, 27, null, 0, 0, null, 0, 0, true), plainCell(9, 27));
        try {
            h.assertValueEqual(CellResult.PREVIOUS_NOT_DONE, Banks.openCell(player, strict, 1), "cell 0 locked");
            h.assertValueEqual(CellResult.DONE, Banks.openCell(player, strict, 0), "cell 0 opens");
            h.assertValueEqual(CellResult.PREVIOUS_NOT_DONE, Banks.openCell(player, strict, 1), "cell 0 not full");
            h.assertValueEqual(0, Banks.contents(player, strict).slots(1), "cell 1 still locked");
            h.assertValueEqual(CellResult.DONE, Banks.upgradeCell(player, strict, 0, 18), "cell 0 filled");
            h.assertValueEqual(CellResult.DONE, Banks.openCell(player, strict, 1), "cell 1 after a full cell 0");

            h.assertValueEqual(CellResult.DONE, Banks.openCell(player, loose, 0), "free cell 0 opens");
            h.assertValueEqual(CellResult.DONE, Banks.openCell(player, loose, 1), "cell 1 after a free cell 0");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeBank(h, strict, loose);
        }
    }

    private static void upgradeCharges(GameTestHelper h) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtBankUpPlayer");
        Bank bank = saveBank(h, "GtBankUp", cellTag(27, 30, null, 0, 0, legacyStack("minecraft:gold_ingot", 1), 2, 0, false));
        try {
            PlayerMoney money = PlayerMoney.of(player);
            h.assertValueEqual(CellResult.NOT_OPEN, Banks.upgradeCell(player, bank, 0, 1), "locked cell");
            h.assertValueEqual(CellResult.DONE, Banks.openCell(player, bank, 0), "opened");
            player.getInventory().add(new ItemStack(Items.GOLD_INGOT, 5));
            money.setCoins(10);

            h.assertValueEqual(CellResult.DONE, Banks.upgradeCell(player, bank, 0, 5), "upgraded");
            h.assertValueEqual(30, Banks.contents(player, bank).slots(0), "stops at the max");
            h.assertValueEqual(2, count(player, Items.GOLD_INGOT), "3 gold taken for the 3 slots added");
            h.assertValueEqual(4L, money.coins(), "6 coins taken");

            h.assertValueEqual(CellResult.FULL, Banks.upgradeCell(player, bank, 0, 5), "again");
            h.assertValueEqual(2, count(player, Items.GOLD_INGOT), "gold kept");
            h.assertValueEqual(4L, money.coins(), "coins kept");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeBank(h, bank);
        }
    }

    private static void upgradeShortTakesNothing(GameTestHelper h) {
        List<net.minecraft.network.chat.Component> messages = new ArrayList<>();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtBankShortPlayer", messages::add);
        Bank bank = saveBank(h, "GtBankShort", cellTag(9, 54, null, 0, 0, legacyStack("minecraft:gold_ingot", 1), 2, 3, false));
        try {
            PlayerMoney money = PlayerMoney.of(player);
            h.assertValueEqual(CellResult.DONE, Banks.openCell(player, bank, 0), "opened");
            player.getInventory().add(new ItemStack(Items.GOLD_INGOT, 1));
            money.setCoins(10);
            money.setDonat(10);
            h.assertValueEqual(CellResult.NO_ITEMS, Banks.upgradeCell(player, bank, 0, 2), "1 gold for 2 slots");
            h.assertValueEqual(1, count(player, Items.GOLD_INGOT), "gold kept");
            h.assertValueEqual(10L, money.coins(), "coins kept");
            h.assertValueEqual(10L, money.donat(), "donations kept");
            h.assertTrue(said(messages, "hover.operation.not.items"), "items message");

            player.getInventory().add(new ItemStack(Items.GOLD_INGOT, 1));
            money.setCoins(3);
            h.assertValueEqual(CellResult.NO_MONEY, Banks.upgradeCell(player, bank, 0, 2), "3 coins for 4");
            h.assertValueEqual(2, count(player, Items.GOLD_INGOT), "gold kept");
            h.assertValueEqual(3L, money.coins(), "coins kept");
            h.assertTrue(said(messages, "hover.operation.not.money"), "money message");

            money.setCoins(4);
            money.setDonat(5);
            h.assertValueEqual(CellResult.NO_DONAT, Banks.upgradeCell(player, bank, 0, 2), "5 donations for 6");
            h.assertValueEqual(2, count(player, Items.GOLD_INGOT), "gold kept");
            h.assertValueEqual(4L, money.coins(), "coins kept");
            h.assertValueEqual(5L, money.donat(), "donations kept");
            h.assertTrue(said(messages, "hover.operation.not.donat"), "donat message");
            h.assertValueEqual(9, Banks.contents(player, bank).slots(0), "slots unchanged");

            money.setDonat(6);
            h.assertValueEqual(CellResult.DONE, Banks.upgradeCell(player, bank, 0, 2), "affordable");
            h.assertValueEqual(11, Banks.contents(player, bank).slots(0), "2 slots");
            h.assertValueEqual(0, count(player, Items.GOLD_INGOT), "gold taken");
            h.assertValueEqual(0L, money.coins(), "coins taken");
            h.assertValueEqual(0L, money.donat(), "donations taken");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeBank(h, bank);
        }
    }

    private static void publicBankShared(GameTestHelper h) {
        List<net.minecraft.network.chat.Component> messagesB = new ArrayList<>();
        ServerPlayer a = NpcCommandGameTests.survivalServerPlayer(h, "GtBankA");
        ServerPlayer b = NpcCommandGameTests.survivalServerPlayer(h, "GtBankB", messagesB::add);
        ServerPlayer admin = h.makeMockServerPlayerInLevel();
        BankRegistry registry = BankRegistry.get(h.getLevel().getServer());
        Bank white = registry.save(Bank.load(bankTag(-1, "GtBankPub", true, true, "", List.of("GTBANKA"), plainCell(9, 27))));
        try {
            h.assertTrue(Banks.canAccess(a, white), "listed player, any case");
            h.assertFalse(Banks.canAccess(b, white), "not on the white list");
            h.assertTrue(Banks.canAccess(admin, white), "creative is let in");
            CompoundTag item = legacyStack("minecraft:diamond", 1);
            item.putByte("Slot", (byte) 0);
            Banks.contents(a, white).items(0).add(item);
            h.assertValueEqual(CellResult.NO_ACCESS, Banks.openCell(b, white, 0), "refused");
            h.assertTrue(said(messagesB, "message.bank.not.access"), "refusal message");
            h.assertValueEqual(0, Banks.contents(a, white).slots(0), "nothing opened");

            Bank black = registry.save(Bank.load(bankTag(white.id(), "GtBankPub", true, false, "", List.of("GtBankA"),
                    plainCell(9, 27))));
            h.assertTrue(Banks.canAccess(b, black), "not on the black list");
            h.assertFalse(Banks.canAccess(a, black), "on the black list");
            h.assertValueEqual(1, Banks.contents(b, black).items(0).size(), "B sees A's item");
            h.assertValueEqual("minecraft:diamond", Banks.contents(b, black).items(0).getCompoundOrEmpty(0)
                    .getStringOr("id", "?"), "the same item");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, a);
            NpcStoryGameTests.removePlayer(h, b);
            removeBank(h, white);
        }
    }

    private static void onlyOwnerOpensPublicCells(GameTestHelper h) {
        List<net.minecraft.network.chat.Component> messages = new ArrayList<>();
        ServerPlayer owner = NpcCommandGameTests.survivalServerPlayer(h, "GtOwner");
        ServerPlayer other = NpcCommandGameTests.survivalServerPlayer(h, "GtOwnerOther", messages::add);
        Bank bank = BankRegistry.get(h.getLevel().getServer())
                .save(Bank.load(bankTag(-1, "GtBankOwned", true, false, "gtowner", List.of(), plainCell(9, 27))));
        try {
            h.assertValueEqual(CellResult.NOT_OWNER, Banks.openCell(other, bank, 0), "another player");
            h.assertTrue(said(messages, "bank.hover.changed.false"), "owner message");
            h.assertValueEqual(0, Banks.contents(other, bank).slots(0), "still locked");
            h.assertValueEqual(CellResult.DONE, Banks.openCell(owner, bank, 0), "the owner, any case");
            h.assertValueEqual(CellResult.NOT_OWNER, Banks.upgradeCell(other, bank, 0, 3), "no upgrade either");
            h.assertValueEqual(9, Banks.contents(other, bank).slots(0), "unchanged");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, owner);
            NpcStoryGameTests.removePlayer(h, other);
            removeBank(h, bank);
        }
    }

    /** Review Focus 3: lowering a cell's max, or removing the cell, hides slots but never drops an item. */
    private static void shrunkSettingsKeepItems(GameTestHelper h) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtBankShrinkPlayer");
        Bank wide = Bank.load(bankTag(4001, "GtBankShrink", false, false, "", List.of(), plainCell(9, 30)));
        Bank narrow = Bank.load(bankTag(4001, "GtBankShrink", false, false, "", List.of(), plainCell(9, 27)));
        Bank gone = Bank.load(bankTag(4001, "GtBankShrink", false, false, "", List.of()));
        try {
            noppes.npcs.bank.BankContents contents = Banks.contents(player, wide);
            contents.setSlots(0, 30);
            CompoundTag item = legacyStack("minecraft:diamond", 1);
            item.putByte("Slot", (byte) 29);
            contents.items(0).add(item);

            h.assertValueEqual(30, Banks.visibleSlots(wide, contents, 0), "wide");
            h.assertValueEqual(27, Banks.visibleSlots(narrow, Banks.contents(player, narrow), 0), "narrowed");
            h.assertValueEqual(1, Banks.contents(player, narrow).items(0).size(), "item kept");
            h.assertValueEqual(30, Banks.visibleSlots(wide, Banks.contents(player, wide), 0), "visible again");
            h.assertValueEqual(0, Banks.visibleSlots(gone, Banks.contents(player, gone), 0), "cell removed");
            h.assertValueEqual(1, Banks.contents(player, gone).items(0).size(), "removed cell keeps its item");
            h.assertValueEqual(CellResult.NO_SUCH_CELL, Banks.upgradeCell(player, gone, 0, 1), "no such cell");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    /** Stored slots above a lowered max count as full: the next cell can still be opened. */
    private static void openAfterPastMax(GameTestHelper h) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtBankPastMaxPlayer");
        Bank bank = saveBank(h, "GtBankPastMax", plainCell(9, 27), plainCell(9, 27));
        try {
            h.assertValueEqual(CellResult.DONE, Banks.openCell(player, bank, 0), "cell 0 opens");
            Banks.contents(player, bank).setSlots(0, 30);
            h.assertValueEqual(CellResult.DONE, Banks.openCell(player, bank, 1), "cell 1 after a cell 0 past its max");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeBank(h, bank);
        }
    }

    /** A cell that would open with 0 slots stays unopenable: nothing is charged, however often it is tried. */
    private static void zeroStartRefused(GameTestHelper h) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtBankZeroPlayer");
        Bank bank = saveBank(h, "GtBankZero", cellTag(0, 27, null, 5, 0, null, 0, 0, false));
        try {
            PlayerMoney.of(player).setCoins(10);
            h.assertValueEqual(CellResult.NO_SUCH_CELL, Banks.openCell(player, bank, 0), "first");
            h.assertValueEqual(CellResult.NO_SUCH_CELL, Banks.openCell(player, bank, 0), "second");
            h.assertValueEqual(10L, PlayerMoney.of(player).coins(), "coins kept");
            h.assertValueEqual(0, Banks.contents(player, bank).slots(0), "still locked");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeBank(h, bank);
        }
    }

    // ---- mail (Task 9)

    private static final long DAY = 86_400_000L;

    private static PlayerMailData mailbox(ServerPlayer player) {
        return player.getData(NpcAttachments.MAIL_DATA);
    }

    /** A valid mail compound (subject, sender, one page). */
    private static CompoundTag mailTag(String subject, String sender) {
        PlayerMail mail = new PlayerMail();
        mail.setSubject(subject);
        mail.setSender(sender);
        mail.setPages(List.of("Dear " + subject));
        return mail.save();
    }

    /** Puts a copy of the mail straight into the mailbox, arrived {@code agoMillis} ago; returns the stored mail. */
    private static PlayerMail deliverArrived(ServerPlayer player, PlayerMail mail, long agoMillis) {
        PlayerMail copy = mail.copy();
        copy.setDelay(120_000L);
        copy.setReceivedAt(System.currentTimeMillis() - 120_000L - agoMillis);
        mailbox(player).add(copy);
        return copy;
    }

    private static PlayerMail arrivedMail(ServerPlayer player, String subject, String sender) {
        return deliverArrived(player, new PlayerMail(mailTag(subject, sender)), 1000L);
    }

    private static PlayerMail bySubject(ServerPlayer player, String subject) {
        return mailbox(player).mails().stream().filter(m -> m.subject().equals(subject)).findFirst().orElse(null);
    }

    private static long countSubject(ServerPlayer player, String subject) {
        return mailbox(player).mails().stream().filter(m -> m.subject().equals(subject)).count();
    }

    private static Quest mailQuest(String title, CompoundTag questMail) {
        CompoundTag file = new CompoundTag();
        file.put("QuestMail", questMail);
        Quest q = Quest.load(-1, "unsaved", file);
        q.setTitle(title);
        q.setCompletion(EnumQuestCompletion.Instant);
        q.setRepeat(EnumQuestRepeat.NONE);
        q.setNextQuestId(-1);
        q.objectives().add(NpcStoryGameTests.objective(EnumQuestTask.MANUAL, title + "Task", 1));
        return q;
    }

    /** A valid {@code QuestMail} reaches the player at turn-in; one without a message sends nothing. */
    private static void questMailDelivered(GameTestHelper h) {
        String category = "GtQMail";
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtQMailPlayer");
        try {
            CompoundTag invalid = mailTag("GtQMailBad", "Mayor");
            invalid.remove("Message");
            Quest good = NpcStoryGameTests.quests(h).save(category, mailQuest("GtQMailGood", mailTag("GtQMailOk", "Mayor")));
            Quest bad = NpcStoryGameTests.quests(h).save(category, mailQuest("GtQMailBadQ", invalid));
            for (Quest q : List.of(good, bad)) {
                h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start " + q.id);
                PlayerQuests.setProgress(player, q, q.objectives().get(0), 1);
                h.assertFalse(player.getData(NpcAttachments.QUEST_DATA).active().containsKey(q.id), "turned in " + q.id);
            }

            PlayerMail mail = bySubject(player, "GtQMailOk");
            h.assertTrue(mail != null, "quest mail delivered");
            h.assertValueEqual("Mayor", mail.sender(), "sender");
            h.assertValueEqual(List.of("Dear GtQMailOk"), mail.pages(), "pages");
            h.assertTrue(mail.senderUuid() == null, "no sender UUID");
            h.assertTrue(mail.delay() >= 120_000L && mail.delay() <= 300_000L, "delay " + mail.delay());
            h.assertTrue(bySubject(player, "GtQMailBad") == null, "invalid quest mail not sent");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.quests(h).deleteCategory(category);
        }
    }

    /** {@code sendDialogMail} sends a valid {@code DialogMail}; {@code /noppes dialog read} alone sends none. */
    private static void dialogMailSentByHook(GameTestHelper h) {
        String category = "GtDMail";
        DialogRegistry dialogs = DialogRegistry.get(h.getLevel().getServer());
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtDMailPlayer");
        player.addTag("GtDMailP");
        try {
            CompoundTag file = new CompoundTag();
            file.putString("DialogTitle", "GtDMailDialog");
            file.put("DialogMail", mailTag("GtDMailLetter", "Clerk"));
            Dialog dialog = dialogs.save(category, Dialog.load(-1, category, file));

            var read = NpcCommandGameTests.run(h, new Vec3(8.5d, 1.0d, 8.5d), "noppes dialog read @a[tag=GtDMailP] " + dialog.id);
            h.assertValueEqual(1, read.result(), "read result: " + read.error());
            h.assertTrue(bySubject(player, "GtDMailLetter") == null, "dialog read sends no mail");

            Mails.sendDialogMail(player, dialog);
            PlayerMail mail = bySubject(player, "GtDMailLetter");
            h.assertTrue(mail != null, "dialog mail delivered");
            h.assertValueEqual("Clerk", mail.sender(), "sender");

            CompoundTag noMail = new CompoundTag();
            noMail.putString("DialogTitle", "GtDMailNone");
            CompoundTag invalid = mailTag("GtDMailInvalid", "");
            noMail.put("DialogMail", invalid);
            Mails.sendDialogMail(player, dialogs.save(category, Dialog.load(-1, category, noMail)));
            h.assertTrue(bySubject(player, "GtDMailInvalid") == null, "invalid dialog mail not sent");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            dialogs.deleteCategory(category);
        }
    }

    /** Reading marks the mail read before its quest starts: a second read starts nothing, even for a repeatable quest. */
    private static void readStartsQuestOnce(GameTestHelper h) {
        String category = "GtMailQuest";
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailQuestPlayer");
        try {
            Quest q = NpcStoryGameTests.newQuest("GtMailQuestQ", EnumQuestCompletion.Npc,
                    NpcStoryGameTests.objective(EnumQuestTask.MANUAL, "GtMailQuestTask", 1));
            q.setRepeat(EnumQuestRepeat.REPEATABLE);
            q = NpcStoryGameTests.quests(h).save(category, q);
            PlayerMail letter = new PlayerMail(mailTag("GtMailQuestLetter", "Mayor"));
            letter.setQuestId(q.id);
            PlayerMail mail = deliverArrived(player, letter, 1000L);
            var active = player.getData(NpcAttachments.QUEST_DATA).active();

            h.assertTrue(Mails.read(player, mail.receivedAt()), "first read");
            h.assertTrue(mail.read(), "mail read");
            h.assertTrue(active.containsKey(q.id), "quest started");

            PlayerQuests.finish(player, q, true);
            h.assertFalse(active.containsKey(q.id), "quest finished");
            h.assertFalse(Mails.read(player, mail.receivedAt()), "second read");
            h.assertFalse(active.containsKey(q.id), "quest not started again");
            h.assertFalse(Mails.read(player, mail.receivedAt() + 77L), "no such mail");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.quests(h).deleteCategory(category);
        }
    }

    /** {@code send} to an online survival player: in the mailbox with a 120-300 s delay, not readable yet. */
    private static void unarrivedMailCannotBeRead(GameTestHelper h) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailEarlyPlayer");
        try {
            long before = System.currentTimeMillis();
            Mails.send(h.getLevel().getServer(), player.getUUID(), new PlayerMail(mailTag("GtMailEarly", "Mayor")),
                    player.getRandom());
            PlayerMail mail = bySubject(player, "GtMailEarly");
            h.assertTrue(mail != null, "delivered to the online player");
            h.assertTrue(mail.receivedAt() >= before - 10 && mail.receivedAt() <= System.currentTimeMillis(),
                    "stamped now: " + mail.receivedAt());
            h.assertTrue(mail.delay() >= 120_000L && mail.delay() <= 300_000L, "delay " + mail.delay());
            h.assertFalse(Mails.read(player, mail.receivedAt()), "not arrived");
            h.assertFalse(mail.read(), "still unread");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    /** Money and donations are taken once; a credit that would pass the maximum takes nothing. */
    private static void takeMoneyTwicePaysOnce(GameTestHelper h) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailMoneyPlayer");
        try {
            PlayerMoney money = PlayerMoney.of(player);
            PlayerMail paid = new PlayerMail(mailTag("GtMailMoney", "Mayor"));
            paid.setMoney(30);
            paid.setDonat(2);
            PlayerMail mail = deliverArrived(player, paid, 1000L);

            h.assertTrue(Mails.takeMoney(player, mail.receivedAt()), "taken");
            h.assertValueEqual(30L, money.coins(), "coins");
            h.assertValueEqual(2L, money.donat(), "donations");
            h.assertValueEqual(0, mail.money(), "mail money zeroed");
            h.assertValueEqual(0, mail.donat(), "mail donations zeroed");
            h.assertFalse(Mails.takeMoney(player, mail.receivedAt()), "again");
            h.assertValueEqual(30L, money.coins(), "coins once");
            h.assertValueEqual(2L, money.donat(), "donations once");

            PlayerMail full = deliverArrived(player, paid, 2000L);
            money.setCoins(PlayerMoney.MAX - 10);
            h.assertFalse(Mails.takeMoney(player, full.receivedAt()), "coins would overflow");
            h.assertValueEqual(30, full.money(), "mail keeps its money");
            h.assertValueEqual(2, full.donat(), "mail keeps its donations");
            h.assertValueEqual(PlayerMoney.MAX - 10, money.coins(), "coins unchanged");
            h.assertValueEqual(2L, money.donat(), "donations unchanged");

            money.setCoins(0);
            money.setDonat(PlayerMoney.MAX - 1);
            h.assertFalse(Mails.takeMoney(player, full.receivedAt()), "donations would overflow");
            h.assertValueEqual(0L, money.coins(), "no coins taken when the donations do not fit");
            h.assertValueEqual(30, full.money(), "mail still keeps its money");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    /** The items stay locked until the ransom is paid in full; paying twice charges once. */
    private static void ransomBlocksItems(GameTestHelper h) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailRansomPlayer");
        try {
            PlayerMoney money = PlayerMoney.of(player);
            PlayerMail ransomed = new PlayerMail(mailTag("GtMailRansom", "Mayor"));
            ransomed.setRansom(20);
            PlayerMail mail = deliverArrived(player, ransomed, 1000L);
            money.setCoins(15);

            h.assertFalse(Mails.payRansom(player, mail.receivedAt()), "short");
            h.assertFalse(Mails.canTakeItems(mail), "locked");
            h.assertValueEqual(15L, money.coins(), "nothing taken");
            h.assertValueEqual(20, mail.ransom(), "ransom kept");

            money.setCoins(25);
            h.assertTrue(Mails.payRansom(player, mail.receivedAt()), "paid");
            h.assertValueEqual(5L, money.coins(), "coins");
            h.assertTrue(Mails.canTakeItems(mail), "unlocked");
            h.assertFalse(Mails.payRansom(player, mail.receivedAt()), "again");
            h.assertValueEqual(5L, money.coins(), "charged once");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    private static boolean saidWith(List<Component> messages, String key, String arg) {
        return messages.stream().anyMatch(m -> m.getContents() instanceof TranslatableContents t
                && t.getKey().equals(key) && Arrays.asList(t.getArgs()).contains(arg));
    }

    /**
     * B returns A's mail: it reaches A unread, its sender suffixed and its ransom cleared, by UUID or by the name of
     * an online player (ignoring case). By UUID an offline player with a player file gets it through the outbox; a
     * mail whose UUID is no known player is deleted with the 1.12.2 message.
     */
    private static void returnToSender(GameTestHelper h) {
        List<Component> messages = new ArrayList<>();
        ServerPlayer a = NpcCommandGameTests.survivalServerPlayer(h, "GtMailRetA");
        ServerPlayer b = NpcCommandGameTests.survivalServerPlayer(h, "GtMailRetB", messages::add);
        try {
            String suffix = Language.getInstance().getOrDefault("mailbox.returned");
            PlayerMail byUuid = new PlayerMail(mailTag("GtMailRetUuid", "GtMailRetA"));
            byUuid.setSenderUuid(a.getUUID());
            byUuid.setRansom(10);
            byUuid.setRead(true);
            PlayerMail sent = deliverArrived(b, byUuid, 1000L);

            h.assertValueEqual(Mails.ReturnResult.RETURNED, Mails.returnToSender(b, sent.receivedAt()), "by UUID");
            h.assertTrue(bySubject(b, "GtMailRetUuid") == null, "gone from B");
            PlayerMail back = bySubject(a, "GtMailRetUuid");
            h.assertTrue(back != null, "reached A");
            h.assertFalse(back.read(), "unread");
            h.assertValueEqual("GtMailRetA" + suffix, back.sender(), "sender suffixed");
            h.assertValueEqual(0, back.ransom(), "ransom cleared");
            h.assertTrue(back.returned(), "marked returned");
            h.assertFalse(suffix.equals("mailbox.returned"), "suffix translated: " + suffix);

            PlayerMail byName = deliverArrived(b, new PlayerMail(mailTag("GtMailRetName", "gtmailreta")), 2000L);
            h.assertValueEqual(Mails.ReturnResult.RETURNED, Mails.returnToSender(b, byName.receivedAt()), "by name");
            h.assertTrue(bySubject(a, "GtMailRetName") != null, "reached A by name");

            PlayerMail ghost = new PlayerMail(mailTag("GtMailRetGhost", "GtMailRetGhost"));
            ghost.setSenderUuid(UUID.randomUUID());
            PlayerMail lost = deliverArrived(b, ghost, 3000L);
            h.assertValueEqual(Mails.ReturnResult.DELETED_NO_SENDER, Mails.returnToSender(b, lost.receivedAt()),
                    "no such sender");
            h.assertTrue(bySubject(b, "GtMailRetGhost") == null, "deleted");
            h.assertTrue(saidWith(messages, "mailbox.error.return.player", "GtMailRetGhost"), "error message");

            UUID offline = UUID.randomUUID();
            NpcStoryGameTests.removePlayer(h, NpcCommandGameTests.survivalServerPlayer(h, "GtMailRetOff", offline,
                    m -> {})); // logged out: their player file exists
            PlayerMail toOffline = new PlayerMail(mailTag("GtMailRetOffline", "GtMailRetOff"));
            toOffline.setSenderUuid(offline);
            PlayerMail kept = deliverArrived(b, toOffline, 4000L);
            h.assertValueEqual(Mails.ReturnResult.RETURNED, Mails.returnToSender(b, kept.receivedAt()),
                    "offline known sender");
            List<PlayerMail> waiting = MailOutbox.get(h.getLevel().getServer()).take(offline);
            h.assertTrue(waiting.stream().anyMatch(m -> m.subject().equals("GtMailRetOffline")), "in the outbox");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, a);
            NpcStoryGameTests.removePlayer(h, b);
        }
    }

    /** No {@code SenderUUID} and nobody online by that name: the mail stays as it was, and the reader is told. */
    private static void returnWithoutUuidKeepsMail(GameTestHelper h) {
        List<Component> messages = new ArrayList<>();
        ServerPlayer b = NpcCommandGameTests.survivalServerPlayer(h, "GtMailKeepB", messages::add);
        try {
            PlayerMail letter = new PlayerMail(mailTag("GtMailKeep", "GtMailKeepNobody"));
            letter.setMoney(7);
            letter.setRansom(3);
            ListTag items = new ListTag();
            CompoundTag stick = new CompoundTag();
            stick.putByte("Slot", (byte) 0);
            stick.putString("id", "minecraft:stick");
            stick.putInt("count", 2);
            items.add(stick);
            letter.setItems(items);
            PlayerMail mail = deliverArrived(b, letter, 1000L);
            CompoundTag before = mail.save();

            h.assertValueEqual(Mails.ReturnResult.KEPT_SENDER_OFFLINE, Mails.returnToSender(b, mail.receivedAt()),
                    "kept");
            PlayerMail still = bySubject(b, "GtMailKeep");
            h.assertTrue(still != null, "still in the mailbox");
            h.assertValueEqual(before, still.save(), "unchanged");
            h.assertTrue(saidWith(messages, "mailbox.error.return.offline", "GtMailKeepNobody"), "offline message");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, b);
        }
    }

    /** The copy A gets back is marked returned: returning it again is refused and it stays with A. */
    private static void returnedNotReturnedAgain(GameTestHelper h) {
        ServerPlayer a = NpcCommandGameTests.survivalServerPlayer(h, "GtMailTwiceA");
        ServerPlayer b = NpcCommandGameTests.survivalServerPlayer(h, "GtMailTwiceB");
        try {
            PlayerMail letter = new PlayerMail(mailTag("GtMailTwice", "GtMailTwiceA"));
            letter.setSenderUuid(a.getUUID());
            PlayerMail sent = deliverArrived(b, letter, 1000L);
            h.assertValueEqual(Mails.ReturnResult.RETURNED, Mails.returnToSender(b, sent.receivedAt()), "first");
            PlayerMail back = bySubject(a, "GtMailTwice");
            h.assertTrue(back != null, "reached A");
            back.setDelay(0L); // arrived

            h.assertValueEqual(Mails.ReturnResult.REFUSED, Mails.returnToSender(a, back.receivedAt()), "again");
            h.assertTrue(bySubject(a, "GtMailTwice") != null, "kept by A");
            h.assertTrue(bySubject(b, "GtMailTwice") == null, "not back at B");
            h.assertValueEqual(Mails.ReturnResult.REFUSED, Mails.returnToSender(a, back.receivedAt() + 99L), "missing");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, a);
            NpcStoryGameTests.removePlayer(h, b);
        }
    }

    private static void deleteModes(GameTestHelper h) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailDelPlayer");
        try {
            PlayerMail one = arrivedMail(player, "GtMailDel1", "Mayor");
            arrivedMail(player, "GtMailDel2", "Mayor");
            arrivedMail(player, "GtMailDel3", "Mayor").setRead(true);
            arrivedMail(player, "GtMailDel4", "Mayor");

            h.assertValueEqual(1, Mails.delete(player, Mails.DeleteMode.ONE, one.receivedAt()), "one");
            h.assertTrue(bySubject(player, "GtMailDel1") == null, "one deleted");
            h.assertValueEqual(0, Mails.delete(player, Mails.DeleteMode.ONE, one.receivedAt()), "one again");
            h.assertValueEqual(1, Mails.delete(player, Mails.DeleteMode.READ, 0L), "read");
            h.assertTrue(bySubject(player, "GtMailDel3") == null, "read one deleted");
            h.assertTrue(bySubject(player, "GtMailDel2") != null, "unread kept");
            h.assertValueEqual(2, Mails.delete(player, Mails.DeleteMode.ALL, 0L), "all");
            h.assertTrue(mailbox(player).isEmpty(), "empty");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    /** Mail for an offline player waits in the outbox and reaches them at their next login, once. */
    private static void outboxDeliversOnceAtLogin(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        UUID uuid = UUID.randomUUID();
        h.assertTrue(server.getPlayerList().getPlayer(uuid) == null, "nobody online");
        Mails.send(server, uuid, new PlayerMail(mailTag("GtMailOutbox", "Mayor")), server.overworld().getRandom());

        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailOutboxP", uuid, m -> {});
        ServerPlayer again = null;
        try {
            h.assertValueEqual(1L, countSubject(player, "GtMailOutbox"), "delivered at login");
            NpcStoryGameTests.removePlayer(h, player); // writes the player file, which confirms the delivery
            player = null;
            h.assertTrue(MailOutbox.get(server).waiting(uuid).isEmpty(), "outbox emptied once the file is saved");

            again = NpcCommandGameTests.returningSurvivalPlayer(h, "GtMailOutboxP", uuid, m -> {});
            h.assertValueEqual(1L, countSubject(again, "GtMailOutbox"), "still one mail after the next login");
            h.succeed();
        } finally {
            if (player != null) { NpcStoryGameTests.removePlayer(h, player); }
            if (again != null) { NpcStoryGameTests.removePlayer(h, again); }
            MailOutbox.get(server).take(uuid);
        }
    }

    // ---- outbox exactly once and expiry (stage 2d-6 goals 13, 14); synchronous, in MailOutboxEnvironment ----

    /** A snapshot of the outbox as the level save would write it (a crash restores this). */
    private static MailOutbox outboxSnapshot(MinecraftServer server) {
        var saved = MailOutbox.CODEC.encodeStart(NbtOps.INSTANCE, MailOutbox.get(server)).getOrThrow();
        return MailOutbox.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
    }

    private static void restoreOutbox(MinecraftServer server, MailOutbox snapshot) {
        server.overworld().getDataStorage().set(MailOutbox.TYPE, snapshot);
    }

    private static void deletePlayerFile(MinecraftServer server, UUID uuid) {
        try {
            Files.deleteIfExists(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR)
                    .resolve(uuid + ".dat"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static long outboxCount(MinecraftServer server, UUID uuid, String subject) {
        return MailOutbox.get(server).waiting(uuid).stream().filter(m -> m.subject().equals(subject)).count();
    }

    /** Delivery keeps the outbox entry and the saved player file's ids stop a second copy, even if the level save is lost. */
    private static void outboxMailNotRedeliveredAfterSave(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        UUID uuid = UUID.randomUUID();
        Mails.send(server, uuid, new PlayerMail(mailTag("GtMailNoRedo", "Mayor")), server.overworld().getRandom());
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailNoRedoP", uuid, m -> {});
        ServerPlayer again = null;
        try {
            h.assertValueEqual(1L, countSubject(player, "GtMailNoRedo"), "delivered at login");
            h.assertValueEqual(1L, outboxCount(server, uuid, "GtMailNoRedo"), "the entry stays until the file is saved");
            MailOutbox beforeConfirm = outboxSnapshot(server);
            NpcStoryGameTests.removePlayer(h, player); // saves the player file
            player = null;
            restoreOutbox(server, beforeConfirm); // a crash before the level save: the outbox still has the entry
            h.assertValueEqual(1L, outboxCount(server, uuid, "GtMailNoRedo"), "precondition: the entry is back");

            again = NpcCommandGameTests.returningSurvivalPlayer(h, "GtMailNoRedoP", uuid, m -> {});
            h.assertValueEqual(1L, countSubject(again, "GtMailNoRedo"), "one mail, not two");
            h.succeed();
        } finally {
            if (player != null) { NpcStoryGameTests.removePlayer(h, player); }
            if (again != null) { NpcStoryGameTests.removePlayer(h, again); }
            MailOutbox.get(server).take(uuid);
            deletePlayerFile(server, uuid);
        }
    }

    /** Neither the player file nor the outbox was saved: the mail is delivered again, once. */
    private static void outboxMailRedeliveredWhenFileLost(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        UUID uuid = UUID.randomUUID();
        Mails.send(server, uuid, new PlayerMail(mailTag("GtMailLost", "Mayor")), server.overworld().getRandom());
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailLostP", uuid, m -> {});
        ServerPlayer again = null;
        try {
            h.assertValueEqual(1L, countSubject(player, "GtMailLost"), "delivered at login");
            MailOutbox beforeConfirm = outboxSnapshot(server);
            NpcStoryGameTests.removePlayer(h, player);
            player = null;
            deletePlayerFile(server, uuid); // the file written at logout is lost ...
            restoreOutbox(server, beforeConfirm); // ... and so is the outbox save that followed it

            again = NpcCommandGameTests.returningSurvivalPlayer(h, "GtMailLostP", uuid, m -> {});
            h.assertValueEqual(1L, countSubject(again, "GtMailLost"), "delivered once more, from the outbox");
            h.succeed();
        } finally {
            if (player != null) { NpcStoryGameTests.removePlayer(h, player); }
            if (again != null) { NpcStoryGameTests.removePlayer(h, again); }
            MailOutbox.get(server).take(uuid);
            deletePlayerFile(server, uuid);
        }
    }

    /** Once the player file is written the outbox forgets the delivered mail. */
    private static void outboxEntryDroppedAfterSave(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        UUID uuid = UUID.randomUUID();
        Mails.send(server, uuid, new PlayerMail(mailTag("GtMailDrop", "Mayor")), server.overworld().getRandom());
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailDropP", uuid, m -> {});
        try {
            h.assertValueEqual(1L, outboxCount(server, uuid, "GtMailDrop"), "waiting until the save");
            // the periodic check delivers again without a second copy
            player.tickCount = 400;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            h.assertValueEqual(1L, countSubject(player, "GtMailDrop"), "the 200-tick check adds no second copy");
            NpcStoryGameTests.removePlayer(h, player);
            player = null;
            h.assertTrue(MailOutbox.get(server).waiting(uuid).isEmpty(), "the entry is dropped after the player save");
            h.succeed();
        } finally {
            if (player != null) { NpcStoryGameTests.removePlayer(h, player); }
            MailOutbox.get(server).take(uuid);
            deletePlayerFile(server, uuid);
        }
    }

    /** An outbox entry sent 91 days ago is dropped at the 200-tick check with a log line; 89 days stays. */
    private static void outboxMailExpires(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        UUID uuid = UUID.randomUUID();
        PlayerMail old = new PlayerMail(mailTag("GtMailOutOld", "Mayor"));
        old.setReceivedAt(System.currentTimeMillis() - 91 * DAY);
        MailOutbox.get(server).add(uuid, old);
        PlayerMail recent = new PlayerMail(mailTag("GtMailOutRecent", "Mayor"));
        recent.setReceivedAt(System.currentTimeMillis() - 89 * DAY);
        MailOutbox.get(server).add(uuid, recent);
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailOutExpireP");
        try {
            // the player is online, so its tick runs the check; the outbox mails belong to someone else
            player.tickCount = 400;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            h.assertValueEqual(0L, outboxCount(server, uuid, "GtMailOutOld"), "91 days: dropped");
            h.assertValueEqual(1L, outboxCount(server, uuid, "GtMailOutRecent"), "89 days: kept");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            MailOutbox.get(server).take(uuid);
            deletePlayerFile(server, player.getUUID());
        }
    }

    /** Received ids older than the outbox expiry are forgotten at the check; newer ones stay. */
    private static void receivedIdsPruned(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailPruneP");
        try {
            long now = System.currentTimeMillis();
            mailbox(player).markReceived("gt-old-id", now - 91 * DAY);
            mailbox(player).markReceived("gt-new-id", now - 89 * DAY);
            player.tickCount = 400;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            h.assertFalse(mailbox(player).hasReceived("gt-old-id"), "91 days: pruned");
            h.assertTrue(mailbox(player).hasReceived("gt-new-id"), "89 days: kept");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            deletePlayerFile(server, player.getUUID());
        }
    }

    /** The 200-tick check drops mail 30 days past arrival and delivers outbox mail of an online player. */
    private static void expiredMailRemovedOnCheck(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailExpirePlayer");
        try {
            deliverArrived(player, new PlayerMail(mailTag("GtMailOld", "Mayor")), 31 * DAY);
            deliverArrived(player, new PlayerMail(mailTag("GtMailRecent", "Mayor")), 29 * DAY);
            PlayerMail waiting = new PlayerMail(mailTag("GtMailLate", "Mayor"));
            waiting.setReceivedAt(System.currentTimeMillis());
            MailOutbox.get(server).add(player.getUUID(), waiting);

            player.tickCount = 401;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            h.assertTrue(bySubject(player, "GtMailOld") != null, "not checked off the 200-tick beat");

            player.tickCount = 400;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            h.assertTrue(bySubject(player, "GtMailOld") == null, "31 days: removed");
            h.assertTrue(bySubject(player, "GtMailRecent") != null, "29 days: kept");
            h.assertTrue(bySubject(player, "GtMailLate") != null, "outbox re-check delivered");
            h.assertValueEqual(1L, countSubject(player, "GtMailLate"), "delivered once");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            MailOutbox.get(server).take(player.getUUID());
        }
    }

    /**
     * Final review F1: outbox mail sent 31 days ago (the player stayed offline) arrives at the login and the 30-day
     * deletion counts from there, so the next 200-tick check keeps it.
     */
    private static void oldOutboxMailSurvivesCheck(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        UUID uuid = UUID.randomUUID();
        PlayerMail old = new PlayerMail(mailTag("GtMailOldOutbox", "Mayor"));
        old.setDelay(120_000L);
        old.setReceivedAt(System.currentTimeMillis() - 31 * DAY);
        MailOutbox.get(server).add(uuid, old);

        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMailOldOutboxP", uuid, m -> {});
        try {
            h.assertTrue(bySubject(player, "GtMailOldOutbox") != null, "delivered at login");
            player.tickCount = 400;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            PlayerMail mail = bySubject(player, "GtMailOldOutbox");
            h.assertTrue(mail != null, "the 31-day-old outbox mail survives the check after login");
            h.assertTrue(Mails.arrived(mail, System.currentTimeMillis(), false), "it has arrived");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            MailOutbox.get(server).take(uuid);
        }
    }

    // ---- 1.12.2 player import (Task 10) ----

    /** The fixture player's folder; the UUID is only a template (ruling P5). */
    private static final String LEGACY_BUYER = "playerdata/7b1d4e2a-3c5f-4a8b-9e6d-1f2a3b4c5d6e/";
    /** An older {@code <uuid>.json} with the original CustomNPCs {@code BankData} list. */
    private static final String LEGACY_OLD_BANKER = "playerdata/5e8c2f1a-9b7d-4c3e-8a2f-6d1e0b9c7a43.json";
    private static final Set<String> ALL_SECTIONS =
            Set.of("dialogs", "quests", "factions", "money", "transport", "mail", "itemgivers", "banks");
    /** A 1.12.2 player file with item giver records only: a timer time (2017), a daily day and a chained index. */
    private static final String LEGACY_GIVER = "playerdata/GtLegacyGiver.json";

    /** Copies {@code economy/<fixture>} to {@code target}, creating its folders. */
    private static void copyEconomyFixture(String fixture, Path target) {
        try (InputStream in = NpcEconomyGameTests.class.getResourceAsStream(FIXTURE + fixture)) {
            if (in == null) {
                throw new IllegalStateException("missing fixture " + FIXTURE + fixture);
            }
            Files.createDirectories(target.getParent());
            Files.copy(in, target);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Installs the buyer's {@code .json} (when asked) and private {@code banks/0.dat} under {@code <playerdata>/<uuid>/}. */
    private static Path installLegacyBuyer(Path playerdata, UUID uuid, boolean withJson) {
        Path dir = playerdata.resolve(uuid.toString());
        installDat(LEGACY_BUYER + "banks/0", dir.resolve("banks/0.dat"));
        Path json = dir.resolve("GtLegacyBuyer.json");
        if (withJson) {
            copyEconomyFixture(LEGACY_BUYER + "GtLegacyBuyer.json", json);
        }
        return json;
    }

    private static Set<String> importedSections(ServerPlayer player) {
        LegacyImportRecord record = player.getExistingDataOrNull(NpcAttachments.LEGACY_IMPORT);
        return record == null ? Set.of() : record.sections();
    }

    /** The first item of a list as {@code id x count}. */
    private static String firstItem(ListTag items) {
        CompoundTag item = items.getCompoundOrEmpty(0);
        return item.getStringOr("id", "?") + " x" + item.getIntOr("count", 0);
    }

    private static void importFillsEconomyAttachments(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "import_fills_economy_attachments");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtLegacyBuyerA");
        try {
            Path json = installLegacyBuyer(root.resolve("playerdata"), player.getUUID(), true);
            Path dat = json.resolveSibling("banks/0.dat");
            byte[] jsonBefore = Files.readAllBytes(json);
            byte[] datBefore = Files.readAllBytes(dat);

            long before = System.currentTimeMillis();
            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "imported");
            long after = System.currentTimeMillis();

            PlayerMoney money = PlayerMoney.of(player);
            h.assertValueEqual(120L, money.coins(), "coins");
            h.assertValueEqual(4L, money.donat(), "donations");
            h.assertTrue(player.getData(NpcAttachments.TRANSPORT_DATA).has(9002), "location 9002 unlocked");
            PlayerMail letter = bySubject(player, "GtLegacyLetter");
            h.assertTrue(letter != null, "the 1.12.2 letter imported");
            long arrival = letter.receivedAt() + letter.delay();
            h.assertTrue(arrival >= before && arrival <= after, "the 2017 letter arrives at the import (TimeWillCome "
                    + "made a delay, then raised to the import time): arrival " + arrival + " not in " + before + ".." + after);
            h.assertValueEqual("minecraft:poppy x1", firstItem(letter.items()), "mail item upgraded (red_flower)");
            BankContents bank = player.getData(NpcAttachments.BANK_DATA).get(0);
            h.assertValueEqual(27, bank.slots(0), "bank 0 cell 0 slots");
            h.assertValueEqual("minecraft:oak_log x2", firstItem(bank.items(0)), "bank item upgraded (log)");
            h.assertValueEqual(ALL_SECTIONS, importedSections(player), "every section recorded");
            h.assertTrue(Arrays.equals(jsonBefore, Files.readAllBytes(json)), "the player file is unchanged");
            h.assertTrue(Arrays.equals(datBefore, Files.readAllBytes(dat)), "the bank file is unchanged");
            h.succeed();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(root);
        }
    }

    private static void originalBankListImports(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "original_bank_list_imports");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtLegacyOldBanker");
        try {
            copyEconomyFixture(LEGACY_OLD_BANKER, root.resolve("playerdata").resolve(player.getUUID() + ".json"));

            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "imported");

            BankContents bank = player.getData(NpcAttachments.BANK_DATA).get(0);
            h.assertValueEqual(54, bank.slots(0), "upgraded cell 0 has 54 slots");
            h.assertValueEqual("minecraft:oak_planks x3", firstItem(bank.items(0)), "bank item upgraded (planks)");
            h.assertTrue(importedSections(player).contains("banks"), "banks recorded");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(root);
        }
    }

    /**
     * Final review F2: a bank file's cell 0 and the original {@code BankData} list's cell 0 both hold items; the list's
     * cell is kept under a new cell number (locked), so both sets of items are in {@code bank_data}.
     */
    private static void bankListCellClashKeepsBoth(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "bank_list_cell_clash_keeps_both");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtLegacyBankClash");
        try {
            Path playerdata = root.resolve("playerdata");
            copyEconomyFixture(LEGACY_OLD_BANKER, playerdata.resolve(player.getUUID() + ".json"));
            installDat(LEGACY_BUYER + "banks/0", playerdata.resolve(player.getUUID().toString()).resolve("banks/0.dat"));

            h.assertTrue(LegacyPlayerImport.importIfNew(player, playerdata), "imported");

            BankContents bank = player.getData(NpcAttachments.BANK_DATA).get(0);
            h.assertValueEqual("minecraft:oak_log x2", firstItem(bank.items(0)), "the bank file's cell 0 kept");
            h.assertValueEqual(27, bank.slots(0), "the bank file's cell 0 keeps its slots");
            h.assertValueEqual("minecraft:oak_planks x3", firstItem(bank.items(1)), "the list's cell 0 kept as cell 1");
            h.assertValueEqual(0, bank.slots(1), "the moved cell is locked");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(root);
        }
    }

    /** Review Focus 1: a player imported by 2d-3 gets the new sections at the next import, once; the old ones stay. */
    private static void importAfter2d3(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "import_after_2d3_adds_new_sections_once");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtLegacyBuyer2d3");
        try {
            installLegacyBuyer(root.resolve("playerdata"), player.getUUID(), true);
            CompoundTag saved2d3 = new CompoundTag();
            saved2d3.putLong("LegacyImport", 5L);
            player.setData(NpcAttachments.LEGACY_IMPORT,
                    LegacyImportRecord.CODEC.codec().parse(NbtOps.INSTANCE, saved2d3).getOrThrow());
            player.getData(NpcAttachments.DIALOG_DATA).read(9555);

            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "new sections imported");

            h.assertValueEqual(120L, PlayerMoney.of(player).coins(), "money imported");
            h.assertTrue(player.getData(NpcAttachments.TRANSPORT_DATA).has(9002), "transport imported");
            h.assertTrue(bySubject(player, "GtLegacyLetter") != null, "mail imported");
            h.assertValueEqual(27, player.getData(NpcAttachments.BANK_DATA).get(0).slots(0), "banks imported");
            h.assertValueEqual(Set.of(9555), player.getData(NpcAttachments.DIALOG_DATA).readIds(), "dialogs unchanged");
            var quests = player.getExistingDataOrNull(NpcAttachments.QUEST_DATA);
            h.assertTrue(quests == null || quests.isEmpty(), "quests not imported again");
            var factions = player.getExistingDataOrNull(NpcAttachments.FACTION_POINTS);
            h.assertTrue(factions == null || factions.isEmpty(), "faction points not imported again");
            h.assertValueEqual(ALL_SECTIONS, importedSections(player), "every section recorded");

            h.assertFalse(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "second import");
            h.assertValueEqual(1L, countSubject(player, "GtLegacyLetter"), "the letter imported once");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(root);
        }
    }

    /** Money is kept when the player already has a balance; the file's mail is added beside the player's own. */
    private static void economySectionsKeepPlayerData(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "economy_sections_keep_player_data");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtLegacyBuyerKeep");
        try {
            installLegacyBuyer(root.resolve("playerdata"), player.getUUID(), true);
            PlayerMoney.of(player).setCoins(7L);
            deliverArrived(player, new PlayerMail(mailTag("GtLegacyOwnMail", "Mayor")), 0L);

            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "imported");

            h.assertValueEqual(7L, PlayerMoney.of(player).coins(), "the player's coins kept");
            h.assertValueEqual(0L, PlayerMoney.of(player).donat(), "the money section kept whole");
            h.assertValueEqual(1L, countSubject(player, "GtLegacyOwnMail"), "the player's mail kept");
            h.assertValueEqual(1L, countSubject(player, "GtLegacyLetter"), "the file's mail added");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(root);
        }
    }

    private static void banksImportWithoutJson(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "banks_import_without_json");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtLegacyBanksOnly");
        try {
            installLegacyBuyer(root.resolve("playerdata"), player.getUUID(), false);

            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "banks imported");

            h.assertValueEqual("minecraft:oak_log x2",
                    firstItem(player.getData(NpcAttachments.BANK_DATA).get(0).items(0)), "bank 0 cell 0 imported");
            h.assertValueEqual(Set.of("banks"), importedSections(player), "only banks recorded");
            h.assertFalse(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "second import");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(root);
        }
    }

    /** Fix round 1: 1.12.2 mail arrived years ago; the 200-tick expiry counts 30 days from the import, not from then. */
    private static void importedOldMailSurvives(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "imported_old_mail_survives_expiry_check");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtLegacyBuyerOld");
        try {
            installLegacyBuyer(root.resolve("playerdata"), player.getUUID(), true);
            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "imported");

            player.tickCount = 400;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));

            PlayerMail letter = bySubject(player, "GtLegacyLetter");
            h.assertTrue(letter != null, "the imported letter survives the expiry check");
            h.assertTrue(Mails.arrived(letter, System.currentTimeMillis(), false), "the imported letter has arrived");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(root);
        }
    }

    /** Fix round 1: a bank file that does not read leaves only {@code banks} to retry; nothing is imported twice. */
    private static void unreadableBankFileRetries(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "unreadable_bank_file_retries_only_banks");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtLegacyBuyerBadBank");
        try {
            Path json = installLegacyBuyer(root.resolve("playerdata"), player.getUUID(), true);
            Path dat = json.resolveSibling("banks/0.dat");
            Files.writeString(dat, "not gzip nbt");

            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "the readable sections imported");
            h.assertValueEqual(120L, PlayerMoney.of(player).coins(), "money imported");
            h.assertValueEqual(1L, countSubject(player, "GtLegacyLetter"), "mail imported");
            h.assertFalse(importedSections(player).contains("banks"), "banks not recorded: " + importedSections(player));
            h.assertTrue(importedSections(player).contains("mail"), "mail recorded");

            Files.delete(dat);
            installDat(LEGACY_BUYER + "banks/0", dat);
            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "banks imported on retry");
            h.assertValueEqual("minecraft:oak_log x2",
                    firstItem(player.getData(NpcAttachments.BANK_DATA).get(0).items(0)), "bank 0 cell 0 imported");
            h.assertValueEqual(1L, countSubject(player, "GtLegacyLetter"), "mail not added twice");
            h.assertValueEqual(ALL_SECTIONS, importedSections(player), "every section recorded");
            h.succeed();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(root);
        }
    }

    /**
     * The {@code itemgivers} section: every imported time counts from the import, so a timer giver refuses at once
     * and an imported daily entry becomes today; the chained index is kept. Imported once.
     */
    private static void itemGiverImportSection(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "item_giver_import_section");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtLegacyGiverA");
        try {
            Path playerdata = root.resolve("playerdata");
            copyEconomyFixture(LEGACY_GIVER, playerdata.resolve(player.getUUID() + ".json"));

            long before = System.currentTimeMillis();
            h.assertTrue(LegacyPlayerImport.importIfNew(player, playerdata), "imported");
            long after = System.currentTimeMillis();

            PlayerItemGiverData data = player.getData(NpcAttachments.ITEM_GIVER_DATA);
            long time = data.time(900101).orElse(-1L);
            h.assertTrue(time >= before && time <= after, "the 2017 time counts from the import: " + time);
            h.assertTrue(data.isImported(900101) && data.isImported(900102), "the entries are marked imported");
            h.assertValueEqual(2, data.index(900103), "the chained index is kept");
            h.assertTrue(importedSections(player).contains("itemgivers"), "itemgivers recorded: " + importedSections(player));
            h.assertFalse(LegacyPlayerImport.importIfNew(player, playerdata), "imported once");

            var timer = NpcCombatGameTests.npc(h, 0, 0);
            NpcJobGameTests.merge(h, timer, "{NpcJob:4, ItemGiverId:900101, igCooldownType:0, igGivingMethod:1,"
                    + " igCooldown:600, igJobInventory:{NpcMiscInv:[{Slot:0, id:\"minecraft:apple\", count:1}]}}");
            h.assertFalse(((JobItemGiver) timer.job()).offer(player), "a timer giver counts its cooldown from the import");

            var daily = NpcCombatGameTests.npc(h, 3, 0);
            NpcJobGameTests.merge(h, daily, "{NpcJob:4, ItemGiverId:900102, igCooldownType:2, igGivingMethod:1,"
                    + " igJobInventory:{NpcMiscInv:[{Slot:0, id:\"minecraft:apple\", count:1}]}}");
            h.assertFalse(((JobItemGiver) daily.job()).offer(player), "an imported daily entry is today");
            h.assertValueEqual(h.getLevel().getGameTime() / 24000L, data.time(900102).orElse(-1L), "made the current day");
            h.assertFalse(data.isImported(900102), "the mark is cleared");
            h.assertValueEqual(0L, CostItems.count(player.getInventory(), Items.APPLE), "nothing given");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(root);
        }
    }

    /** A player file that does not read leaves the recorded sections as they were and {@code itemgivers} to retry. */
    private static void itemGiverImportSkipsUnreadableFile(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "item_giver_import_skips_unreadable_file_section_only");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtLegacyGiverB");
        Set<String> before2d6 = Set.of("dialogs", "quests", "factions", "money", "transport", "mail", "banks");
        try {
            Path playerdata = root.resolve("playerdata");
            Path file = playerdata.resolve(player.getUUID() + ".json");
            Files.createDirectories(playerdata);
            Files.writeString(file, "{ItemGiversList: [ this is not a player file");
            player.setData(NpcAttachments.LEGACY_IMPORT, new LegacyImportRecord(5L, before2d6));

            h.assertFalse(LegacyPlayerImport.importIfNew(player, playerdata), "nothing imported from a garbage file");
            h.assertValueEqual(before2d6, importedSections(player), "the other sections still recorded as before");

            Files.delete(file);
            copyEconomyFixture(LEGACY_GIVER, file);
            h.assertTrue(LegacyPlayerImport.importIfNew(player, playerdata), "itemgivers retried at the next login");
            h.assertValueEqual(2, player.getData(NpcAttachments.ITEM_GIVER_DATA).index(900103), "the records imported");
            h.assertValueEqual(ALL_SECTIONS, importedSections(player), "itemgivers recorded");
            h.succeed();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(root);
        }
    }

    // ---- commands (Task 11) ----

    private static final Vec3 COMMAND_SOURCE = new Vec3(8.5d, 1.0d, 8.5d);

    /** The outcome of a command run as a player: the replies as components, and the error if it failed. */
    private record Run(int result, List<net.minecraft.network.chat.Component> replies,
            net.minecraft.network.chat.Component error) {
        boolean said(String key) {
            return replies.stream().anyMatch(m -> m.getContents() instanceof TranslatableContents t && t.getKey().equals(key));
        }

        boolean failedWith(String key) {
            return error != null && error.getContents() instanceof TranslatableContents t && t.getKey().equals(key);
        }

        /** The arguments of the first reply with this key, as text. */
        List<String> args(String key) {
            for (var m : replies) {
                if (m.getContents() instanceof TranslatableContents t && t.getKey().equals(key)) {
                    return Arrays.stream(t.getArgs()).map(String::valueOf).toList();
                }
            }
            return List.of();
        }
    }

    /** Runs {@code command} with {@code player} as the source (position, name and entity) and these permissions. */
    private static Run runAs(GameTestHelper h, ServerPlayer player, String command,
            net.minecraft.server.permissions.PermissionSet permissions) {
        List<net.minecraft.network.chat.Component> replies = new ArrayList<>();
        net.minecraft.commands.CommandSource recorder = new net.minecraft.commands.CommandSource() {
            @Override
            public void sendSystemMessage(net.minecraft.network.chat.Component component) { replies.add(component); }

            @Override
            public boolean acceptsSuccess() { return true; }

            @Override
            public boolean acceptsFailure() { return true; }

            @Override
            public boolean shouldInformAdmins() { return false; }
        };
        var server = h.getLevel().getServer();
        var source = new net.minecraft.commands.CommandSourceStack(recorder, player.position(),
                net.minecraft.world.phys.Vec2.ZERO, h.getLevel(), permissions, player.getName().getString(),
                player.getName(), server, player);
        try {
            return new Run(server.getCommands().getDispatcher().execute(command, source), replies, null);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            net.minecraft.network.chat.Component error = e.getRawMessage() instanceof net.minecraft.network.chat.Component c
                    ? c : net.minecraft.network.chat.Component.literal(e.getRawMessage().getString());
            return new Run(-1, replies, error);
        }
    }

    private static Run runAsGamemaster(GameTestHelper h, ServerPlayer player, String command) {
        return runAs(h, player, command, net.minecraft.server.permissions.LevelBasedPermissionSet.GAMEMASTER);
    }

    private static Run runAsEveryone(GameTestHelper h, ServerPlayer player, String command) {
        return runAs(h, player, command, net.minecraft.server.permissions.LevelBasedPermissionSet.ALL);
    }

    private static NpcCommandGameTests.CommandRun console(GameTestHelper h, String command) {
        return NpcCommandGameTests.run(h, COMMAND_SOURCE, command);
    }

    private static void moneyGetSetAdd(GameTestHelper h) {
        List<net.minecraft.network.chat.Component> told = new ArrayList<>();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtMoneyGetP", told::add);
        ServerPlayer admin = NpcCommandGameTests.survivalServerPlayer(h, "GtMoneyGetAdmin");
        player.addTag("GtMoneyGet");
        try {
            Run set = runAsGamemaster(h, admin, "moneynpc set money @a[tag=GtMoneyGet] 50");
            h.assertValueEqual(1, set.result(), "set result: " + set.error());
            h.assertValueEqual(50L, PlayerMoney.of(player).coins(), "coins set");
            h.assertTrue(set.said("command.money.set.money.player"), "source told: " + set.replies());
            h.assertValueEqual(List.of("GtMoneyGetP", "50", "\u20ac"), set.args("command.money.set.money.player"),
                    "set reply args");
            h.assertTrue(said(told, "command.money.set.money"), "the player is told");

            Run add = runAsGamemaster(h, admin, "moneynpc add money @a[tag=GtMoneyGet] 25");
            h.assertValueEqual(75L, PlayerMoney.of(player).coins(), "coins added");
            h.assertValueEqual(List.of("GtMoneyGetP", "25", "75", "\u20ac"), add.args("command.money.add.money.player"),
                    "add reply args");
            h.assertTrue(said(told, "command.money.add.money"), "the player is told of the add");

            runAsGamemaster(h, admin, "moneynpc set donat @a[tag=GtMoneyGet] 7");
            runAsGamemaster(h, admin, "moneynpc add donat @a[tag=GtMoneyGet] 3");
            h.assertValueEqual(10L, PlayerMoney.of(player).donat(), "donations");
            h.assertValueEqual(75L, PlayerMoney.of(player).coins(), "coins untouched by donat");

            Run overflow = runAsGamemaster(h, admin, "moneynpc add money @a[tag=GtMoneyGet] " + PlayerMoney.MAX);
            h.assertTrue(overflow.error() != null, "add past MAX is refused");
            h.assertTrue(overflow.error().getString().contains("exceed"), "error text: " + overflow.error().getString());
            h.assertValueEqual(75L, PlayerMoney.of(player).coins(), "coins unchanged by the refused add");

            Run own = runAsEveryone(h, player, "moneynpc get money");
            h.assertValueEqual(List.of("75", "\u20ac"), own.args("command.money.get.money"), "own coins: " + own.replies());
            Run ownDonat = runAsEveryone(h, player, "moneynpc get donat");
            h.assertValueEqual(List.of("10", "\u20b1"), ownDonat.args("command.money.get.donat"),
                    "get donat shows donations: " + ownDonat.replies());
            Run other = runAsGamemaster(h, admin, "moneynpc get donat @a[tag=GtMoneyGet,limit=1]");
            h.assertValueEqual(List.of("GtMoneyGetP", "10", "\u20b1"), other.args("command.money.get.donat.player"),
                    "get donat of another player: " + other.replies());
            var console = console(h, "moneynpc get money @a[tag=GtMoneyGet,limit=1]");
            h.assertTrue(console.messages().size() == 1, "console can get another player: " + console.error());
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.removePlayer(h, admin);
        }
    }

    private static void moneyPayTakesCommission(GameTestHelper h) {
        ServerPlayer a = NpcCommandGameTests.survivalServerPlayer(h, "GtPayA");
        ServerPlayer b = NpcCommandGameTests.survivalServerPlayer(h, "GtPayB");
        try {
            PlayerMoney.of(a).setCoins(100);
            Run pay = runAsEveryone(h, a, "moneynpc pay GtPayB 40");
            h.assertTrue(pay.error() == null, "pay runs at level 0: " + (pay.error() == null ? "" : pay.error().getString()));
            h.assertValueEqual(58L, PlayerMoney.of(a).coins(), "payer: 40 plus 5 percent (2)");
            h.assertValueEqual(40L, PlayerMoney.of(b).coins(), "recipient");

            PlayerMoney.of(a).setCoins(10);
            PlayerMoney.of(b).setCoins(0);
            runAsEveryone(h, a, "moneynpc pay GtPayB 5");
            h.assertValueEqual(4L, PlayerMoney.of(a).coins(), "the commission is at least 1: 5 + 1");
            h.assertValueEqual(5L, PlayerMoney.of(b).coins(), "recipient of the small pay");

            PlayerMoney.of(a).setCoins(100);
            PlayerMoney.of(b).setCoins(PlayerMoney.MAX - 10);
            Run over = runAsEveryone(h, a, "moneynpc pay GtPayB 40");
            h.assertTrue(over.error() != null, "refused when the recipient would overflow");
            h.assertValueEqual(100L, PlayerMoney.of(a).coins(), "payer charged nothing");
            h.assertValueEqual(PlayerMoney.MAX - 10, PlayerMoney.of(b).coins(), "recipient unchanged");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, a);
            NpcStoryGameTests.removePlayer(h, b);
        }
    }

    private static void moneyPayShort(GameTestHelper h) {
        ServerPlayer a = NpcCommandGameTests.survivalServerPlayer(h, "GtPayShortA");
        ServerPlayer b = NpcCommandGameTests.survivalServerPlayer(h, "GtPayShortB");
        try {
            PlayerMoney.of(a).setCoins(41);
            Run pay = runAsEveryone(h, a, "moneynpc pay GtPayShortB 40");
            h.assertTrue(pay.error() != null, "41 coins cannot pay 40 plus 2");
            h.assertTrue(pay.error().getString().contains("command.money.not.balance.1")
                    || pay.error().getContents() instanceof TranslatableContents t && t.getKey().equals("command.money.not.balance.1"),
                    "error is not.balance.1: " + pay.error());
            h.assertValueEqual(41L, PlayerMoney.of(a).coins(), "nothing charged");
            h.assertValueEqual(0L, PlayerMoney.of(b).coins(), "nothing received");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, a);
            NpcStoryGameTests.removePlayer(h, b);
        }
    }

    private static void moneyPaySelfRefused(GameTestHelper h) {
        ServerPlayer a = NpcCommandGameTests.survivalServerPlayer(h, "GtPaySelf");
        try {
            PlayerMoney.of(a).setCoins(100);
            Run pay = runAsEveryone(h, a, "moneynpc pay GtPaySelf 10");
            h.assertTrue(pay.failedWith("argument.entity.selector.not_allowed"), "refused: " + pay.error());
            h.assertValueEqual(100L, PlayerMoney.of(a).coins(), "nothing charged");
            var console = console(h, "moneynpc pay GtPaySelf 10");
            h.assertTrue(console.error() != null, "players only");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, a);
        }
    }

    private static void moneySetNeedsGamemaster(GameTestHelper h) {
        ServerPlayer a = NpcCommandGameTests.survivalServerPlayer(h, "GtMoneyPerm");
        a.addTag("GtMoneyPerm");
        try {
            PlayerMoney.of(a).setCoins(5);
            h.assertTrue(runAsEveryone(h, a, "moneynpc set money GtMoneyPerm 999").error() != null, "set refused");
            h.assertTrue(runAsEveryone(h, a, "moneynpc add donat GtMoneyPerm 999").error() != null, "add refused");
            h.assertTrue(runAsEveryone(h, a, "moneynpc get money GtMoneyPerm").error() != null, "get of a named player refused");
            h.assertValueEqual(5L, PlayerMoney.of(a).coins(), "unchanged");
            h.assertValueEqual(0L, PlayerMoney.of(a).donat(), "unchanged donat");
            Run own = runAsEveryone(h, a, "moneynpc get money");
            h.assertTrue(own.error() == null && own.said("command.money.get.money"), "own get works: " + own.replies());
            h.assertTrue(runAsGamemaster(h, a, "moneynpc set money @a[tag=GtMoneyPerm] -1").error() != null, "negative refused");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, a);
        }
    }

    private static void transportListShowsLocation(GameTestHelper h) {
        String category = "GtTrList";
        TransportLocation loc = travelLocation(h, category, "GtTrListPort", 0, 0);
        try {
            String line = loc.id() + ": " + category + "/GtTrListPort 0 0 " + loc.pos().getX() + " " + loc.pos().getY()
                    + " " + loc.pos().getZ();
            var all = console(h, "noppes transport list");
            h.assertTrue(all.messages().contains("--- Transport ---"), "header in " + all.messages());
            h.assertTrue(all.messages().contains(line), "line '" + line + "' in " + all.messages());
            h.assertTrue(all.messages().contains("------------------------------------"), "footer");
            var one = console(h, "noppes transport list " + category);
            h.assertTrue(one.messages().contains(line), "category list has it: " + one.messages());
            h.assertValueEqual(1, one.result(), "one location in the category");
            h.assertTrue(one.messages().stream().noneMatch(m -> m.contains("/GtTrListOther")), "only that category");
            h.succeed();
        } finally {
            removeCategory(h, category, loc);
        }
    }

    private static void transportUnlockLockTravel(GameTestHelper h) {
        String category = "GtTrUse";
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtTrUseP", "GtTrUsePlayer");
        TransportLocation loc = travelLocation(h, category, "GtTrUsePort", 0, 0);
        try {
            var travelLocked = console(h, "noppes transport travel @a[tag=GtTrUseP] " + loc.id());
            h.assertTrue(travelLocked.messages().contains("Player \"GtTrUsePlayer\" could not travel to " + loc.id() + ": LOCKED"),
                    "locked reply: " + travelLocked.messages() + travelLocked.error());

            var unlock = console(h, "noppes transport unlock @a[tag=GtTrUseP] " + loc.id());
            h.assertTrue(unlock.messages().contains("Player \"GtTrUsePlayer\" unlocked location " + loc.id()),
                    "unlock reply: " + unlock.messages() + unlock.error());
            h.assertTrue(Transports.data(player).has(loc.id()), "unlocked");

            var travel = console(h, "noppes transport travel @a[tag=GtTrUseP] GtTrUsePort");
            h.assertTrue(travel.messages().contains("Player \"GtTrUsePlayer\" travelled to " + loc.id()),
                    "travel reply (by name): " + travel.messages() + travel.error());
            h.assertValueEqual(h.absoluteVec(new Vec3(4.5, 1, 4.5)), player.position(), "arrived");

            var lock = console(h, "noppes transport lock @a[tag=GtTrUseP] " + loc.id());
            h.assertTrue(lock.messages().contains("Player \"GtTrUsePlayer\" locked location " + loc.id()),
                    "lock reply: " + lock.messages() + lock.error());
            h.assertFalse(Transports.data(player).has(loc.id()), "locked again");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            removeCategory(h, category, loc);
        }
    }

    private static void transportUnknownIsAnError(GameTestHelper h) {
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtTrUnkP", "GtTrUnkPlayer");
        try {
            var location = console(h, "noppes transport unlock @a[tag=GtTrUnkP] GtNoSuchLocation");
            h.assertValueEqual("Unknown transport location \"GtNoSuchLocation\"", location.error(), "unknown location");
            var id = console(h, "noppes transport travel @a[tag=GtTrUnkP] 987654");
            h.assertValueEqual("Unknown transport location \"987654\"", id.error(), "unknown id");
            var category = console(h, "noppes transport list GtNoSuchCategory");
            h.assertValueEqual("Unknown transport category \"GtNoSuchCategory\"", category.error(), "unknown category");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    private static void bankListShowsBank(GameTestHelper h) {
        Bank bank = saveBank(h, "GtBankList", plainCell(9, 27), plainCell(9, 27), plainCell(9, 27));
        try {
            var run = console(h, "noppes bank list");
            String line = bank.id() + ": GtBankList (private, 3 cells)";
            h.assertTrue(run.messages().contains(line), "line '" + line + "' in " + run.messages() + run.error());
            h.succeed();
        } finally {
            removeBank(h, bank);
        }
    }

    private static void mailSendAndList(GameTestHelper h) {
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtMailCmdP", "GtMailCmdPlayer");
        ServerPlayer sender = NpcStoryGameTests.questPlayer(h, "GtMailCmdS", "GtMailCmdSender");
        try {
            var send = console(h, "noppes mail send @a[tag=GtMailCmdP] GtMailSubject Hello there, friend");
            h.assertTrue(send.messages().contains("Mail sent to \"GtMailCmdPlayer\""), "reply: " + send.messages() + send.error());
            PlayerMail mail = player.getData(NpcAttachments.MAIL_DATA).mails().get(0);
            h.assertValueEqual("GtMailSubject", mail.subject(), "subject");
            h.assertValueEqual("test", mail.sender(), "sender is the source name");
            h.assertValueEqual(List.of("Hello there, friend"), mail.pages(), "one page of text");
            h.assertTrue(mail.senderUuid() == null, "a non-player source has no UUID");

            var list = console(h, "noppes mail list @a[tag=GtMailCmdP,limit=1]");
            String line = mail.receivedAt() + ": \"GtMailSubject\" from test (on its way)";
            h.assertTrue(list.messages().contains(line), "line '" + line + "' in " + list.messages() + list.error());

            runAsGamemaster(h, sender, "noppes mail send @a[tag=GtMailCmdP] \"Second subject\" Hi");
            var both = console(h, "noppes mail list @a[tag=GtMailCmdP,limit=1]");
            h.assertTrue(both.messages().stream().anyMatch(m -> m.endsWith(": \"Second subject\" from GtMailCmdSender (on its way)")),
                    "player source is the sender: " + both.messages());
            PlayerMail second = player.getData(NpcAttachments.MAIL_DATA).mails().get(1);
            h.assertValueEqual(sender.getUUID(), second.senderUuid(), "a player source sets SenderUUID");

            second.setReceivedAt(System.currentTimeMillis() - second.delay() - 1000L);
            var arrived = console(h, "noppes mail list @a[tag=GtMailCmdP,limit=1]");
            h.assertTrue(arrived.messages().stream().anyMatch(m -> m.endsWith("\"Second subject\" from GtMailCmdSender (unread)")),
                    "arrived mail is unread: " + arrived.messages());
            second.setRead(true);
            h.assertTrue(console(h, "noppes mail list @a[tag=GtMailCmdP,limit=1]").messages().stream()
                    .anyMatch(m -> m.endsWith("\"Second subject\" from GtMailCmdSender (read)")), "read mail");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.removePlayer(h, sender);
        }
    }

    private static void economyCommandsNeedGamemaster(GameTestHelper h) {
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtEcoPermP", "GtEcoPermPlayer");
        try {
            var all = net.minecraft.server.permissions.LevelBasedPermissionSet.ALL;
            for (String command : List.of("noppes transport list", "noppes bank list",
                    "noppes mail list @a[tag=GtEcoPermP]", "noppes mail send @a[tag=GtEcoPermP] s t",
                    "noppes transport unlock @a[tag=GtEcoPermP] 1", "noppes transport lock @a[tag=GtEcoPermP] 1",
                    "noppes transport travel @a[tag=GtEcoPermP] 1")) {
                h.assertTrue(NpcCommandGameTests.run(h, COMMAND_SOURCE, command, all).error() != null,
                        command + " refused at level 0");
            }
            h.assertTrue(player.getData(NpcAttachments.MAIL_DATA).mails().isEmpty(), "no mail was sent");
            var help = console(h, "noppes help");
            for (String line : List.of("transport: Transport operations", "bank: Bank operations", "mail: Mail operations")) {
                h.assertTrue(help.messages().contains(line), "help lists '" + line + "': " + help.messages());
            }
            for (var entry : List.of(
                    List.of("transport", "list", "unlock", "lock", "travel"),
                    List.of("bank", "list"), List.of("mail", "list", "send"))) {
                var sub = console(h, "noppes help " + entry.get(0));
                h.assertValueEqual(1, sub.result(), "help " + entry.get(0) + ": " + sub.error());
                for (String name : entry.subList(1, entry.size())) {
                    h.assertTrue(sub.messages().stream().anyMatch(m -> m.startsWith(name + ": ")),
                            "help " + entry.get(0) + " lists " + name + ": " + sub.messages());
                }
            }
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }
}
