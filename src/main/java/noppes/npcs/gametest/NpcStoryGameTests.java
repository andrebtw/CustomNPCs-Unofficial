package noppes.npcs.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.constants.EnumQuestTask;
import noppes.npcs.dialog.Dialog;
import noppes.npcs.dialog.DialogRegistry;
import noppes.npcs.quest.Quest;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.storage.TagValueOutput;
import noppes.npcs.constants.EnumQuestCompletion;
import noppes.npcs.constants.EnumQuestRepeat;
import noppes.npcs.constants.EnumRewardType;
import noppes.npcs.entity.data.DropSet;
import noppes.npcs.faction.Faction;
import noppes.npcs.faction.FactionRegistry;
import noppes.npcs.quest.LegacyPlayerImport;
import noppes.npcs.quest.PlayerQuestData;
import noppes.npcs.quest.PlayerQuests;
import noppes.npcs.quest.QuestObjective;
import noppes.npcs.registry.NpcAttachments;
import noppes.npcs.quest.QuestRegistry;

/**
 * GameTests for dialogs and quests (stage 2d-3), run in the combat arena. Tests share one level and one world folder:
 * fixtures are copied into a private root per test and deleted afterwards; dialogs and quests a test saves into the
 * server registries use a category unique to the test.
 */
public final class NpcStoryGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** Tests that reload the server-wide registries: their own environment, so they never run beside other story tests. */
    static final DeferredRegister<Consumer<GameTestHelper>> RELOAD =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** Tests that need command blocks off: their own environment ({@code customnpcs:no_command_blocks}) sets the rule. */
    static final DeferredRegister<Consumer<GameTestHelper>> NO_COMMAND_BLOCKS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** The hand-built 1.12.2 {@code customnpcs/} fixture (see the files for their contents). */
    static final String FIXTURE = "/data/customnpcs/gametest_fixture/story/";
    static final List<String> FIXTURE_FILES = List.of("dialogs/Legacy Talk/9001.json", "dialogs/Legacy Talk/9002.json",
            "quests/Legacy Jobs/9001.json", "quests/Legacy Jobs/9002.json", "quests/Legacy Jobs/9003.json");

    static {
        FUNCTIONS.register("legacy_items_upgraded_and_logged", () -> NpcStoryGameTests::legacyItemsUpgradedAndLogged);
        FUNCTIONS.register("legacy_cross_references_intact", () -> NpcStoryGameTests::legacyCrossReferencesIntact);
        FUNCTIONS.register("registry_loads_on_server_start", () -> NpcStoryGameTests::registryLoadsOnServerStart);
        FUNCTIONS.register("start_refuses_unset_quest", () -> NpcStoryGameTests::startRefusesUnsetQuest);
        FUNCTIONS.register("instant_kill_quest_turns_in", () -> NpcStoryGameTests::instantKillQuestTurnsIn);
        FUNCTIONS.register("npc_quest_stays_completed", () -> NpcStoryGameTests::npcQuestStaysCompleted);
        FUNCTIONS.register("item_quest_takes_items_with_leave_item", () -> NpcStoryGameTests::itemQuestTakesItemsWithLeaveItem);
        FUNCTIONS.register("step_rules", () -> NpcStoryGameTests::stepRules);
        FUNCTIONS.register("repeatable_finish_forgets", () -> NpcStoryGameTests::repeatableFinishForgets);
        FUNCTIONS.register("one_select_gives_no_item", () -> NpcStoryGameTests::oneSelectGivesNoItem);
        FUNCTIONS.register("random_one_gives_one", () -> NpcStoryGameTests::randomOneGivesOne);
        FUNCTIONS.register("missing_quest_is_ignored", () -> NpcStoryGameTests::missingQuestIsIgnored);
        FUNCTIONS.register("self_chained_item_quest_turns_in_once", () -> NpcStoryGameTests::selfChainedItemQuestTurnsInOnce);
        FUNCTIONS.register("quest_command_substitutes_dp_and_npc", () -> NpcStoryGameTests::questCommandSubstitutesDpAndNpc);
        FUNCTIONS.register("kill_counts_toward_quest", () -> NpcStoryGameTests::killCountsTowardQuest);
        FUNCTIONS.register("kill_matches_by_name_and_title", () -> NpcStoryGameTests::killMatchesByNameAndTitle);
        FUNCTIONS.register("kill_outside_dimension_does_not_count", () -> NpcStoryGameTests::killOutsideDimensionDoesNotCount);
        FUNCTIONS.register("area_kill_counts_once_per_player", () -> NpcStoryGameTests::areaKillCountsOncePerPlayer);
        FUNCTIONS.register("tamed_wolf_kill_counts_for_owner", () -> NpcStoryGameTests::tamedWolfKillCountsForOwner);
        FUNCTIONS.register("craft_counts_toward_quest", () -> NpcStoryGameTests::craftCountsTowardQuest);
        FUNCTIONS.register("item_poll_completes_item_quest", () -> NpcStoryGameTests::itemPollCompletesItemQuest);
        FUNCTIONS.register("progress_chat_off_sends_no_progress_lines", () -> NpcStoryGameTests::progressChatOffSendsNoProgressLines);
        FUNCTIONS.register("item_poll_waits_for_its_tick", () -> NpcStoryGameTests::itemPollWaitsForItsTick);
        FUNCTIONS.register("recheck_turns_in_stranded_instant_quests", () -> NpcStoryGameTests::recheckTurnsInStrandedInstantQuests);
        FUNCTIONS.register("dead_player_turn_in_waits_for_respawn", () -> NpcStoryGameTests::deadPlayerTurnInWaitsForRespawn);
        FUNCTIONS.register("step_one_orders_kill_progress", () -> NpcStoryGameTests::stepOneOrdersKillProgress);
        FUNCTIONS.register("already_read_dialog_quest_completes", () -> NpcStoryGameTests::alreadyReadDialogQuestCompletes);
        FUNCTIONS.register("dialog_read_and_unread", () -> NpcStoryGameTests::dialogReadAndUnread);
        FUNCTIONS.register("dialog_read_completes_dialog_quest", () -> NpcStoryGameTests::dialogReadCompletesDialogQuest);
        FUNCTIONS.register("dialog_unknown_id_is_an_error", () -> NpcStoryGameTests::dialogUnknownIdIsAnError);
        FUNCTIONS.register("dialog_list_shows_dialog", () -> NpcStoryGameTests::dialogListShowsDialog);
        FUNCTIONS.register("dialog_needs_gamemaster", () -> NpcStoryGameTests::dialogNeedsGamemaster);
        RELOAD.register("dialog_reload_reads_new_file", () -> NpcStoryGameTests::dialogReloadReadsNewFile);
        FUNCTIONS.register("quest_start_by_id_and_title", () -> NpcStoryGameTests::questStartByIdAndTitle);
        FUNCTIONS.register("quest_start_unset_is_an_error", () -> NpcStoryGameTests::questStartUnsetIsAnError);
        FUNCTIONS.register("quest_finish_records_without_rewards", () -> NpcStoryGameTests::questFinishRecordsWithoutRewards);
        FUNCTIONS.register("quest_stop_and_remove", () -> NpcStoryGameTests::questStopAndRemove);
        FUNCTIONS.register("quest_objective_lists_and_sets", () -> NpcStoryGameTests::questObjectiveListsAndSets);
        FUNCTIONS.register("quest_objective_item_is_an_error", () -> NpcStoryGameTests::questObjectiveItemIsAnError);
        FUNCTIONS.register("quest_unknown_is_an_error", () -> NpcStoryGameTests::questUnknownIsAnError);
        FUNCTIONS.register("quest_list_shows_quest", () -> NpcStoryGameTests::questListShowsQuest);
        FUNCTIONS.register("quest_needs_gamemaster", () -> NpcStoryGameTests::questNeedsGamemaster);
        RELOAD.register("quest_reload_reads_new_file", () -> NpcStoryGameTests::questReloadReadsNewFile);
        FUNCTIONS.register("import_fills_attachments", () -> NpcStoryGameTests::importFillsAttachments);
        FUNCTIONS.register("import_runs_once", () -> NpcStoryGameTests::importRunsOnce);
        FUNCTIONS.register("import_skips_existing_faction_points", () -> NpcStoryGameTests::importSkipsExistingFactionPoints);
        FUNCTIONS.register("import_fills_attachments_created_empty", () -> NpcStoryGameTests::importFillsAttachmentsCreatedEmpty);
        FUNCTIONS.register("login_imports_legacy_player", () -> NpcStoryGameTests::loginImportsLegacyPlayer);
        RELOAD.register("exit_legacy_world_quest_completes", () -> NpcStoryGameTests::exitLegacyWorldQuestCompletes);
        NO_COMMAND_BLOCKS.register("command_blocks_disabled_skip_quest_command", () -> NpcStoryGameTests::commandBlocksDisabledSkipQuestCommand);
    }

    private NpcStoryGameTests() {}

    // ---- fixture ----

    /** {@code <world>/customnpcs-gt/<test>}: a test's own folder, deleted by {@link #deleteTree}. */
    static Path privateRoot(GameTestHelper h, String test) {
        return h.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("customnpcs-gt").resolve(test);
    }

    /** Copies the fixture into {@code root} as {@code root/dialogs/...} and {@code root/quests/...}. */
    static void installFixture(Path root) {
        for (String name : FIXTURE_FILES) {
            copyFixture(name, root.resolve(name));
        }
    }

    /** Copies one fixture file to {@code target}, creating its folders. */
    static void copyFixture(String name, Path target) {
        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = NpcStoryGameTests.class.getResourceAsStream(FIXTURE + name)) {
                if (in == null) {
                    throw new IllegalStateException("missing fixture " + FIXTURE + name);
                }
                Files.copy(in, target);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The 1.12.2 player file; its UUID folder is only a template (ruling P5). */
    static final String FIXTURE_PLAYER = "playerdata/3f2a7c1e-5b4d-4e8a-9c61-0d7e2b9a4f15/LegacyPlayer.json";

    /** Copies the fixture player file to {@code <playerdata>/<uuid>/LegacyPlayer.json} and returns it. */
    static Path installPlayerFile(Path playerdata, UUID uuid) {
        Path file = playerdata.resolve(uuid.toString()).resolve("LegacyPlayer.json");
        copyFixture(FIXTURE_PLAYER, file);
        return file;
    }

    static void deleteTree(Path root) {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The fixture loaded into private registries. */
    private record Loaded(DialogRegistry dialogs, QuestRegistry quests) {}

    private static Loaded load(GameTestHelper h, Path root) {
        installFixture(root);
        DialogRegistry dialogs = new DialogRegistry(root.resolve("dialogs"));
        QuestRegistry quests = new QuestRegistry(root.resolve("quests"));
        dialogs.load(h.getLevel().registryAccess());
        quests.load(h.getLevel().registryAccess());
        return new Loaded(dialogs, quests);
    }

    private static ItemStack decode(GameTestHelper h, Tag item) {
        return ItemStack.CODEC.parse(h.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), item)
                .getOrThrow();
    }

    private static Item firstItem(GameTestHelper h, CompoundTag holder, String list) {
        return decode(h, holder.getListOrEmpty(list).getCompoundOrEmpty(0)).getItem();
    }

    // ---- tests ----

    private static void legacyItemsUpgradedAndLogged(GameTestHelper h) {
        Path root = privateRoot(h, "legacy_items_upgraded_and_logged");
        try {
            Loaded loaded = load(h, root);
            Quest firewood = loaded.quests().get(9002);
            h.assertTrue(firewood != null, "quest 9002 loaded");
            var objective = firewood.objectives().get(0);
            h.assertValueEqual(Items.OAK_LOG, decode(h, objective.itemTag).getItem(), "objective item (1.12.2 log:0)");
            h.assertValueEqual(3, objective.maxProgress, "objective count");
            h.assertValueEqual(Items.WITHER_SKELETON_SKULL,
                    firstItem(h, firewood.save().getCompoundOrEmpty("QuestMail"), "MailItems"), "quest mail (skull:1)");

            Quest shift = loaded.quests().get(9001);
            CompoundTag reward = shift.rewardTags().get(0);
            h.assertValueEqual(Items.BREAD, decode(h, reward.getCompoundOrEmpty("Item")).getItem(), "reward bread");
            h.assertValueEqual(Items.POPPY, firstItem(h, reward.getCompoundOrEmpty("Availability"), "NpcMiscInv"),
                    "reward availability item (red_flower:0)");

            Quest hello = loaded.quests().get(9003);
            h.assertValueEqual(1, hello.rewardTags().size(), "unknown reward removed, the other kept");
            ItemStack planks = decode(h, hello.rewardTags().get(0).getCompoundOrEmpty("Item"));
            h.assertValueEqual(Items.SPRUCE_PLANKS, planks.getItem(), "old-format reward (planks:1)");
            h.assertValueEqual(5, hello.rewardTags().get(0).getIntArray("Amount").orElseThrow()[0], "old reward amount");
            h.assertTrue(loaded.quests().problems().stream()
                            .anyMatch(p -> p.contains("Legacy Jobs/9003") && p.contains("othermod:widget")),
                    "unknown reward reported: " + loaded.quests().problems());

            CompoundTag talk = loaded.dialogs().get(9001).save();
            h.assertValueEqual(Items.RED_WOOL, firstItem(h, talk, "NpcMiscInv"), "availability item (wool:14)");
            CompoundTag optionDialog = talk.getListOrEmpty("Options").getCompoundOrEmpty(0).getCompoundOrEmpty("Option")
                    .getListOrEmpty("Dialogs").getCompoundOrEmpty(0);
            h.assertValueEqual(Items.BIRCH_LOG, firstItem(h, optionDialog, "NpcMiscInv"), "option availability (log:2)");
            h.assertValueEqual(Items.LAPIS_LAZULI,
                    firstItem(h, loaded.dialogs().get(9002).save().getCompoundOrEmpty("DialogMail"), "MailItems"),
                    "dialog mail (dye:4)");
            h.succeed();
        } finally {
            deleteTree(root);
        }
    }

    private static void legacyCrossReferencesIntact(GameTestHelper h) {
        Path root = privateRoot(h, "legacy_cross_references_intact");
        try {
            Loaded loaded = load(h, root);
            Dialog job = loaded.dialogs().get(9002);
            h.assertValueEqual(9001, job.quest(), "dialog 9002 gives quest 9001");
            Dialog hello = loaded.dialogs().get(9001);
            h.assertValueEqual("Hello", hello.title(), "dialog title");
            h.assertValueEqual(List.of(9002), hello.options().get(0).dialogIds, "option 0 leads to dialog 9002");
            h.assertValueEqual(9002, loaded.quests().get(9001).nextQuestId(), "quest 9001 next");
            var objective = loaded.quests().get(9003).objectives().get(0);
            h.assertValueEqual(EnumQuestTask.DIALOG, objective.type, "old Type 1 objective");
            h.assertValueEqual(9001, objective.targetId, "old Type 1 dialog");
            h.assertTrue(loaded.quests().categories().contains("Legacy Jobs"), "quest category");
            h.assertTrue(loaded.dialogs().categories().contains("Legacy Talk"), "dialog category");
            h.succeed();
        } finally {
            deleteTree(root);
        }
    }

    private static void registryLoadsOnServerStart(GameTestHelper h) {
        var server = h.getLevel().getServer();
        Path world = server.getWorldPath(LevelResource.ROOT);
        QuestRegistry quests = QuestRegistry.get(server);
        h.assertTrue(quests != null, "quest registry");
        h.assertValueEqual(world.resolve("customnpcs/quests").normalize(), quests.root().normalize(), "quest root");
        DialogRegistry dialogs = DialogRegistry.get(server);
        h.assertTrue(dialogs != null, "dialog registry");
        h.assertValueEqual(world.resolve("customnpcs/dialogs").normalize(), dialogs.root().normalize(), "dialog root");
        h.assertTrue(quests == QuestRegistry.get(server), "one instance per server");
        h.succeed();
    }

    // ---- quest rules (Task 6) ----

    /** A survival player standing in the test's arena, so {@code @p} from its position is this player. */
    private static ServerPlayer questPlayer(GameTestHelper h, String tag) {
        return questPlayer(h, tag, "test-survival-player");
    }

    private static ServerPlayer questPlayer(GameTestHelper h, String tag, String name) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, name);
        player.snapTo(h.absoluteVec(new Vec3(16.5d, 1.0d, 16.5d)));
        player.addTag(tag);
        return player;
    }

    private static void removePlayer(GameTestHelper h, ServerPlayer player) {
        h.getLevel().getServer().getPlayerList().remove(player);
    }

    private static QuestRegistry quests(GameTestHelper h) {
        return QuestRegistry.get(h.getLevel().getServer());
    }

    private static PlayerQuestData questData(ServerPlayer player) {
        return player.getData(NpcAttachments.QUEST_DATA);
    }

    private static CompoundTag itemTag(GameTestHelper h, ItemStack stack) {
        return (CompoundTag) ItemStack.CODEC.encodeStart(
                h.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow();
    }

    /** A {@code DropSet} compound giving {@code stack} (its count) at {@code chance} percent. */
    private static CompoundTag reward(GameTestHelper h, ItemStack stack, double chance) {
        DropSet drop = new DropSet();
        drop.item = stack.copyWithCount(1);
        drop.setAmount(stack.getCount(), stack.getCount());
        drop.setChance(chance);
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, h.getLevel().registryAccess());
        drop.save(out);
        return out.buildResult();
    }

    private static QuestObjective objective(EnumQuestTask type, String target, int max) {
        QuestObjective o = new QuestObjective(type);
        o.targetName = target;
        o.maxProgress = max;
        return o;
    }

    /** A new quest (id allocated by the registry on save). */
    private static Quest newQuest(String title, EnumQuestCompletion completion, QuestObjective... objectives) {
        Quest q = Quest.load(-1, "unsaved", new CompoundTag());
        q.setTitle(title);
        q.setCompletion(completion);
        q.setRepeat(EnumQuestRepeat.NONE);
        q.setNextQuestId(-1);
        q.objectives().addAll(List.of(objectives));
        return q;
    }

    private static int count(ServerPlayer player, Item item) {
        return player.getInventory().countItem(item);
    }

    private static void startRefusesUnsetQuest(GameTestHelper h) {
        String category = "GtUnset";
        ServerPlayer player = questPlayer(h, "GtUnsetP");
        try {
            Quest q = quests(h).save(category, newQuest("GtUnset", EnumQuestCompletion.Instant));
            h.assertValueEqual(PlayerQuests.StartResult.NOT_SET_UP, PlayerQuests.start(player, q, true), "forced start");
            h.assertValueEqual(PlayerQuests.StartResult.NOT_SET_UP, PlayerQuests.start(player, q, false), "start");
            h.assertFalse(questData(player).active().containsKey(q.id), "nothing active");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    /** A KILL zombie x1 quest with every reward kind; {@code next} is started on turn-in. */
    private static Quest rewardedKillQuest(GameTestHelper h, String category, String title, EnumQuestCompletion completion,
            String tag, int next) {
        Quest q = newQuest(title, completion, objective(EnumQuestTask.KILL, "minecraft:zombie", 1));
        q.setRewardType(EnumRewardType.ALL);
        q.rewardTags().add(reward(h, new ItemStack(Items.BREAD, 2), 100.0d));
        q.setRewardExp(10);
        q.questFactionPoints().add(new Quest.FactionReward(1, 25, false));
        q.setCommand("tag @p add " + tag);
        q.setNextQuestId(next);
        return quests(h).save(category, q);
    }

    private static void instantKillQuestTurnsIn(GameTestHelper h) {
        String category = "GtInstant";
        ServerPlayer player = questPlayer(h, "GtInstantP");
        try {
            Faction faction = FactionRegistry.get(h.getLevel().getServer()).get(1);
            h.assertTrue(faction != null, "faction 1 exists");
            int before = player.getData(NpcAttachments.FACTION_POINTS).get(faction);
            Quest next = quests(h).save(category, newQuest("GtInstantNext", EnumQuestCompletion.Npc,
                    objective(EnumQuestTask.MANUAL, "GtInstantNextTask", 1)));
            Quest q = rewardedKillQuest(h, category, "GtInstant", EnumQuestCompletion.Instant, "GtInstantDone", next.id);
            h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start");
            h.assertTrue(questData(player).active().containsKey(q.id), "active after start");

            PlayerQuests.setProgress(player, q, q.objectives().get(0), 1);

            h.assertFalse(questData(player).active().containsKey(q.id), "no longer active");
            h.assertTrue(questData(player).isFinished(q.id), "finished");
            h.assertValueEqual(2, count(player, Items.BREAD), "bread reward");
            h.assertValueEqual(10, player.totalExperience, "xp reward");
            h.assertValueEqual(before + 25, player.getData(NpcAttachments.FACTION_POINTS).get(faction), "faction points");
            h.assertTrue(player.getTags().contains("GtInstantDone"), "quest command ran as @p = the player");
            h.assertTrue(questData(player).active().containsKey(next.id), "next quest started");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void npcQuestStaysCompleted(GameTestHelper h) {
        String category = "GtNpcDone";
        ServerPlayer player = questPlayer(h, "GtNpcDoneP");
        try {
            Faction faction = FactionRegistry.get(h.getLevel().getServer()).get(1);
            int before = player.getData(NpcAttachments.FACTION_POINTS).get(faction);
            Quest next = quests(h).save(category, newQuest("GtNpcDoneNext", EnumQuestCompletion.Npc,
                    objective(EnumQuestTask.MANUAL, "GtNpcDoneNextTask", 1)));
            Quest q = rewardedKillQuest(h, category, "GtNpcDone", EnumQuestCompletion.Npc, "GtNpcDoneTurnedIn", next.id);
            PlayerQuests.start(player, q, false);

            PlayerQuests.setProgress(player, q, q.objectives().get(0), 1);

            PlayerQuestData.ActiveQuest active = questData(player).active().get(q.id);
            h.assertTrue(active != null, "still active");
            h.assertTrue(active.completed, "completed");
            h.assertTrue(PlayerQuests.isComplete(player, q), "objectives complete");
            h.assertFalse(questData(player).isFinished(q.id), "not finished");
            h.assertValueEqual(0, count(player, Items.BREAD), "no bread");
            h.assertValueEqual(0, player.totalExperience, "no xp");
            h.assertValueEqual(before, player.getData(NpcAttachments.FACTION_POINTS).get(faction), "no faction points");
            h.assertFalse(player.getTags().contains("GtNpcDoneTurnedIn"), "no quest command");
            h.assertFalse(questData(player).active().containsKey(next.id), "no next quest");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void itemQuestTakesItemsWithLeaveItem(GameTestHelper h) {
        String category = "GtItemTake";
        ServerPlayer player = questPlayer(h, "GtItemTakeP");
        try {
            for (boolean leaveItem : new boolean[] {true, false}) {
                QuestObjective o = new QuestObjective(EnumQuestTask.ITEM);
                o.itemTag = itemTag(h, new ItemStack(Items.DIRT));
                o.maxProgress = 3;
                o.leaveItem = leaveItem;
                Quest q = quests(h).save(category, newQuest("GtItemTake" + leaveItem, EnumQuestCompletion.Instant, o));
                player.getInventory().clearContent();
                h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start");
                h.assertValueEqual(0, PlayerQuests.progress(player, q, q.objectives().get(0)), "progress with no dirt");
                player.getInventory().add(new ItemStack(Items.DIRT, 5));
                h.assertValueEqual(3, PlayerQuests.progress(player, q, q.objectives().get(0)), "progress capped at max");

                PlayerQuests.checkCompletion(player, q.id);

                h.assertTrue(questData(player).isFinished(q.id), "finished, LeaveItem " + leaveItem);
                h.assertValueEqual(leaveItem ? 2 : 5, count(player, Items.DIRT), "dirt left, LeaveItem " + leaveItem);
            }
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void stepRules(GameTestHelper h) {
        String category = "GtStep";
        ServerPlayer player = questPlayer(h, "GtStepP");
        try {
            for (int step : new int[] {1, 2}) {
                Quest q = newQuest("GtStep" + step, EnumQuestCompletion.Npc,
                        objective(EnumQuestTask.MANUAL, "GtStepA", 1), objective(EnumQuestTask.MANUAL, "GtStepB", 1));
                q.setStep(step);
                q = quests(h).save(category, q);
                PlayerQuests.start(player, q, false);

                PlayerQuests.setProgress(player, q, q.objectives().get(1), 1);

                h.assertValueEqual(step == 2, questData(player).active().get(q.id).completed,
                        "Step " + step + ": only the second objective done");
            }
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void repeatableFinishForgets(GameTestHelper h) {
        String category = "GtRepeat";
        DialogRegistry dialogs = DialogRegistry.get(h.getLevel().getServer());
        ServerPlayer player = questPlayer(h, "GtRepeatP");
        try {
            Dialog objectiveDialog = dialogs.save(category, Dialog.load(-1, category, new CompoundTag()));
            Dialog forgotten = dialogs.save(category, Dialog.load(-1, category, new CompoundTag()));
            QuestObjective o = new QuestObjective(EnumQuestTask.DIALOG);
            o.targetId = objectiveDialog.id;
            Quest q = newQuest("GtRepeat", EnumQuestCompletion.Instant, o);
            q.setRepeat(EnumQuestRepeat.REPEATABLE);
            q.setForgetDialogues(new int[] {forgotten.id});
            q = quests(h).save(category, q);
            var read = player.getData(NpcAttachments.DIALOG_DATA);
            read.read(forgotten.id);
            h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start");
            read.read(objectiveDialog.id);

            PlayerQuests.checkCompletion(player, q.id);

            h.assertTrue(questData(player).isFinished(q.id), "finished");
            h.assertFalse(read.has(objectiveDialog.id), "objective dialog forgotten");
            h.assertFalse(read.has(forgotten.id), "ForgetDialogues dialog forgotten");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
            dialogs.deleteCategory(category);
        }
    }

    /** Turns in a MANUAL quest rewarding 1 bread and 1 apple (chance 100) by {@code type}. */
    private static void turnInTwoRewards(GameTestHelper h, String name, EnumRewardType type, int expectedItems) {
        String category = "Gt" + name;
        ServerPlayer player = questPlayer(h, "Gt" + name + "P");
        try {
            Quest q = newQuest("Gt" + name, EnumQuestCompletion.Instant, objective(EnumQuestTask.MANUAL, "Gt" + name, 1));
            q.setRewardType(type);
            q.rewardTags().add(reward(h, new ItemStack(Items.BREAD), 100.0d));
            q.rewardTags().add(reward(h, new ItemStack(Items.APPLE), 100.0d));
            q = quests(h).save(category, q);
            PlayerQuests.start(player, q, false);

            PlayerQuests.setProgress(player, q, q.objectives().get(0), 1);

            h.assertTrue(questData(player).isFinished(q.id), "finished");
            h.assertValueEqual(expectedItems, count(player, Items.BREAD) + count(player, Items.APPLE), type + " reward items");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void oneSelectGivesNoItem(GameTestHelper h) {
        turnInTwoRewards(h, "OneSelect", EnumRewardType.ONE_SELECT, 0);
    }

    private static void randomOneGivesOne(GameTestHelper h) {
        turnInTwoRewards(h, "RandomOne", EnumRewardType.RANDOM_ONE, 1);
    }

    private static void missingQuestIsIgnored(GameTestHelper h) {
        ServerPlayer player = questPlayer(h, "GtMissingP");
        try {
            int missing = 2_000_000_000;
            while (quests(h).exists(missing)) {
                missing++;
            }
            questData(player).active().put(missing, new PlayerQuestData.ActiveQuest());
            Quest unsaved = Quest.load(missing, "GtMissing", new CompoundTag());
            unsaved.objectives().add(objective(EnumQuestTask.KILL, "minecraft:zombie", 1));

            PlayerQuests.checkCompletion(player, missing);
            h.assertValueEqual(0, PlayerQuests.progress(player, unsaved, unsaved.objectives().get(0)), "progress");

            h.assertTrue(questData(player).active().containsKey(missing), "entry kept");
            h.assertFalse(questData(player).active().get(missing).completed, "not completed");
            h.assertTrue(PlayerQuests.remove(player, missing), "remove");
            h.assertFalse(questData(player).active().containsKey(missing), "removed");
            h.succeed();
        } finally {
            removePlayer(h, player);
        }
    }

    /** The turn-in guard: an instant item quest whose next quest is itself is turned in once, then active again. */
    private static void selfChainedItemQuestTurnsInOnce(GameTestHelper h) {
        String category = "GtSelfChain";
        ServerPlayer player = questPlayer(h, "GtSelfChainP");
        try {
            QuestObjective o = new QuestObjective(EnumQuestTask.ITEM);
            o.itemTag = itemTag(h, new ItemStack(Items.DIRT));
            o.maxProgress = 1;
            o.leaveItem = false;
            Quest q = newQuest("GtSelfChain", EnumQuestCompletion.Instant, o);
            q.setRepeat(EnumQuestRepeat.REPEATABLE);
            q.rewardTags().add(reward(h, new ItemStack(Items.BREAD), 100.0d));
            q = quests(h).save(category, q);
            q.setNextQuestId(q.id);
            q = quests(h).save(category, q);
            h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start");
            player.getInventory().add(new ItemStack(Items.DIRT, 1));

            PlayerQuests.checkCompletion(player, q.id);

            h.assertTrue(questData(player).isFinished(q.id), "finished");
            PlayerQuestData.ActiveQuest again = questData(player).active().get(q.id);
            h.assertTrue(again != null, "active again as its own next quest");
            h.assertFalse(again.completed, "the restarted quest is not completed yet");
            h.assertValueEqual(1, count(player, Items.BREAD), "one set of rewards");
            h.assertValueEqual(1, count(player, Items.DIRT), "LeaveItem false keeps the dirt");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    /** 1.12.2 runCommand: {@code @dp} is the player's name, {@code @npc} is QuestCompletion; start records StartIn. */
    private static void questCommandSubstitutesDpAndNpc(GameTestHelper h) {
        String category = "GtDp";
        ServerPlayer player = questPlayer(h, "GtDpP", "GtDpPlayer");
        try {
            Quest q = newQuest("GtDp", EnumQuestCompletion.Instant, objective(EnumQuestTask.MANUAL, "GtDp", 1));
            q.setCommand("tag @dp add GtDp@npc");
            q = quests(h).save(category, q);
            long before = System.currentTimeMillis();
            PlayerQuests.start(player, q, false);
            long startedAt = questData(player).active().get(q.id).startedAt;
            h.assertTrue(startedAt >= before && startedAt <= System.currentTimeMillis(), "StartIn is the start time: " + startedAt);

            PlayerQuests.setProgress(player, q, q.objectives().get(0), 1);

            h.assertTrue(questData(player).isFinished(q.id), "finished");
            h.assertTrue(player.getTags().contains("GtDpQuestCompletion"), "tag from @dp/@npc: " + player.getTags());
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    /** 1.12.2 runCommand: no quest command while command blocks do not work; the rest of the turn-in happens. */
    private static void commandBlocksDisabledSkipQuestCommand(GameTestHelper h) {
        String category = "GtNoCmd";
        ServerPlayer player = questPlayer(h, "GtNoCmdP");
        try {
            h.assertFalse(h.getLevel().isCommandBlockEnabled(), "the environment turns command blocks off");
            Quest q = newQuest("GtNoCmd", EnumQuestCompletion.Instant, objective(EnumQuestTask.MANUAL, "GtNoCmd", 1));
            q.setCommand("tag @s add GtNoCmdTag");
            q.rewardTags().add(reward(h, new ItemStack(Items.BREAD), 100.0d));
            q = quests(h).save(category, q);
            PlayerQuests.start(player, q, false);

            PlayerQuests.setProgress(player, q, q.objectives().get(0), 1);

            h.assertTrue(questData(player).isFinished(q.id), "finished");
            h.assertValueEqual(1, count(player, Items.BREAD), "rewards given");
            h.assertFalse(player.getTags().contains("GtNoCmdTag"), "command not run");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    // ---- progress from the world (Task 7) ----

    /** A survival player at {@code (x, 1, 16.5)} in the arena whose system messages go to {@code messages}. */
    private static ServerPlayer questPlayerAt(GameTestHelper h, String tag, String name, double x, List<Component> messages) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, name, messages::add);
        player.snapTo(h.absoluteVec(new Vec3(x, 1.0d, 16.5d)));
        player.addTag(tag);
        return player;
    }

    private static void playerKills(GameTestHelper h, ServerPlayer player, LivingEntity victim) {
        victim.hurtServer(h.getLevel(), h.getLevel().damageSources().playerAttack(player), 1000.0f);
        h.assertTrue(victim.isDeadOrDying(), victim.getType() + " killed");
    }

    private static boolean sent(List<Component> messages, String key) {
        return messages.stream().anyMatch(m -> m.getContents() instanceof TranslatableContents t && t.getKey().equals(key));
    }

    /** The kill count of objective {@code index} of the player's active quest {@code q}. */
    private static int kills(ServerPlayer player, Quest q, int index) {
        PlayerQuestData.ActiveQuest active = questData(player).active().get(q.id);
        return active == null ? -1 : active.count(index);
    }

    private static QuestObjective killObjective(EnumQuestTask type, String target, int max, int dimension) {
        QuestObjective o = objective(type, target, max);
        o.dimension = dimension;
        return o;
    }

    private static void killCountsTowardQuest(GameTestHelper h) {
        String category = "GtKill";
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = questPlayerAt(h, "GtKillP", "GtKillPlayer", 16.5d, messages);
        try {
            Quest q = quests(h).save(category, newQuest("GtKill", EnumQuestCompletion.Instant,
                    objective(EnumQuestTask.KILL, "minecraft:zombie", 2)));
            PlayerQuests.start(player, q, false);

            playerKills(h, player, h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 0)));
            h.assertValueEqual(1, kills(player, q, 0), "count after one kill");
            h.assertTrue(sent(messages, "quest.message.kill.0"), "progress message: " + messages);

            playerKills(h, player, h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 1)));
            h.assertTrue(questData(player).isFinished(q.id), "second kill completes and turns in");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void killMatchesByNameAndTitle(GameTestHelper h) {
        String category = "GtKillName";
        ServerPlayer player = questPlayerAt(h, "GtKillNameP", "GtKillNamePlayer", 16.5d, new ArrayList<>());
        try {
            QuestObjective title = objective(EnumQuestTask.KILL, "GtTitleGuard", 5);
            title.targetTitle = true;
            Quest q = quests(h).save(category, newQuest("GtKillName", EnumQuestCompletion.Npc,
                    objective(EnumQuestTask.KILL, "zombie", 5), objective(EnumQuestTask.KILL, "Zombie", 5), title,
                    objective(EnumQuestTask.KILL, "skeleton", 5)));
            PlayerQuests.start(player, q, false);
            var guard = NpcCombatGameTests.aggressive(h, -2, 0); // a friendly faction refuses the player's hit
            guard.display.setTitle("GtTitleGuard");

            playerKills(h, player, h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 0)));
            playerKills(h, player, guard);

            h.assertValueEqual(1, kills(player, q, 0), "type path zombie");
            h.assertValueEqual(1, kills(player, q, 1), "display name Zombie");
            h.assertValueEqual(1, kills(player, q, 2), "NPC title GtTitleGuard");
            h.assertValueEqual(0, kills(player, q, 3), "skeleton");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    /** Ruling 7: Dimension -1/0/1 is nether/overworld/end, below -1 anywhere, any other id never. */
    private static void killOutsideDimensionDoesNotCount(GameTestHelper h) {
        String category = "GtKillDim";
        ServerPlayer player = questPlayerAt(h, "GtKillDimP", "GtKillDimPlayer", 16.5d, new ArrayList<>());
        try {
            Quest q = quests(h).save(category, newQuest("GtKillDim", EnumQuestCompletion.Npc,
                    killObjective(EnumQuestTask.KILL, "minecraft:zombie", 5, -1),
                    killObjective(EnumQuestTask.KILL, "minecraft:zombie", 5, 0),
                    killObjective(EnumQuestTask.KILL, "minecraft:zombie", 5, -2),
                    killObjective(EnumQuestTask.KILL, "minecraft:zombie", 5, 7)));
            PlayerQuests.start(player, q, false);

            playerKills(h, player, h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 0)));

            h.assertValueEqual(0, kills(player, q, 0), "nether objective, overworld kill");
            h.assertValueEqual(1, kills(player, q, 1), "overworld objective");
            h.assertValueEqual(1, kills(player, q, 2), "anywhere objective");
            h.assertValueEqual(0, kills(player, q, 3), "unknown dimension");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    /**
     * Review Focus 2: one kill counts once per objective per player. The killer's two AREAKILL quests fan the kill
     * out once; the player in range counts it for both their AREAKILL and KILL quests (1.12.2
     * {@code doKillQuest(pl, entity, false)}), the player out of range not at all.
     */
    private static void areaKillCountsOncePerPlayer(GameTestHelper h) {
        String category = "GtArea";
        ServerPlayer killer = questPlayerAt(h, "GtAreaK", "GtAreaKiller", 6.5d, new ArrayList<>());
        ServerPlayer near = questPlayerAt(h, "GtAreaN", "GtAreaNear", 11.5d, new ArrayList<>());
        ServerPlayer far = questPlayerAt(h, "GtAreaF", "GtAreaFar", 26.5d, new ArrayList<>());
        try {
            QuestObjective area = objective(EnumQuestTask.AREAKILL, "minecraft:zombie", 5);
            area.range = 10;
            Quest areaQuest = quests(h).save(category, newQuest("GtArea", EnumQuestCompletion.Npc, area));
            QuestObjective area2 = objective(EnumQuestTask.AREAKILL, "minecraft:zombie", 5);
            area2.range = 10;
            Quest areaQuest2 = quests(h).save(category, newQuest("GtArea2", EnumQuestCompletion.Npc, area2));
            Quest killQuest = quests(h).save(category, newQuest("GtAreaKill", EnumQuestCompletion.Npc,
                    objective(EnumQuestTask.KILL, "minecraft:zombie", 5)));
            for (ServerPlayer p : List.of(killer, near, far)) {
                PlayerQuests.start(p, areaQuest, false);
            }
            PlayerQuests.start(killer, areaQuest2, false);
            PlayerQuests.start(killer, killQuest, false);
            PlayerQuests.start(near, killQuest, false);

            playerKills(h, killer, h.spawn(EntityType.ZOMBIE, new Vec3(6.5d, 1.0d, 14.5d)));

            h.assertValueEqual(1, kills(killer, areaQuest, 0), "killer AREAKILL");
            h.assertValueEqual(1, kills(killer, areaQuest2, 0), "killer second AREAKILL");
            h.assertValueEqual(1, kills(killer, killQuest, 0), "killer KILL");
            h.assertValueEqual(1, kills(near, areaQuest, 0), "player 5 blocks away AREAKILL");
            h.assertValueEqual(1, kills(near, killQuest, 0), "player 5 blocks away KILL (1.12.2 bystander rule)");
            h.assertValueEqual(0, kills(far, areaQuest, 0), "player 20 blocks away AREAKILL");
            h.succeed();
        } finally {
            removePlayer(h, killer);
            removePlayer(h, near);
            removePlayer(h, far);
            quests(h).deleteCategory(category);
        }
    }

    private static void tamedWolfKillCountsForOwner(GameTestHelper h) {
        String category = "GtWolf";
        ServerPlayer player = questPlayerAt(h, "GtWolfP", "GtWolfOwner", 16.5d, new ArrayList<>());
        try {
            Quest q = quests(h).save(category, newQuest("GtWolf", EnumQuestCompletion.Npc,
                    objective(EnumQuestTask.KILL, "minecraft:zombie", 5)));
            PlayerQuests.start(player, q, false);
            Wolf wolf = h.spawn(EntityType.WOLF, NpcCombatGameTests.offset(-2, 0));
            wolf.tame(player);
            LivingEntity zombie = h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 0));

            zombie.hurtServer(h.getLevel(), h.getLevel().damageSources().mobAttack(wolf), 1000.0f);

            h.assertTrue(zombie.isDeadOrDying(), "zombie killed by the wolf");
            h.assertValueEqual(1, kills(player, q, 0), "the owner's kill count");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void craftCountsTowardQuest(GameTestHelper h) {
        String category = "GtCraft";
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = questPlayerAt(h, "GtCraftP", "GtCraftPlayer", 16.5d, messages);
        try {
            QuestObjective o = new QuestObjective(EnumQuestTask.CRAFT);
            o.itemTag = itemTag(h, new ItemStack(Items.STICK));
            o.maxProgress = 4;
            Quest q = quests(h).save(category, newQuest("GtCraft", EnumQuestCompletion.Instant, o));
            PlayerQuests.start(player, q, false);

            NeoForge.EVENT_BUS.post(new PlayerEvent.ItemCraftedEvent(player, new ItemStack(Items.STICK, 4), new SimpleContainer(4)));

            h.assertTrue(sent(messages, "quest.message.craft.1"), "crafted message: " + messages);
            h.assertTrue(questData(player).isFinished(q.id), "4 sticks crafted complete the quest");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    /**
     * Mock players are not ticked by a connection, so the test posts the player tick event the server would. Runs
     * {@code check} after 40 ticks, then removes the player and the category.
     */
    private static void afterPlayerTicks(GameTestHelper h, ServerPlayer player, String category, Runnable check) {
        h.onEachTick(() -> NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player)));
        h.runAfterDelay(40, () -> {
            try {
                check.run();
                h.succeed();
            } finally {
                removePlayer(h, player);
                quests(h).deleteCategory(category);
                DialogRegistry.get(h.getLevel().getServer()).deleteCategory(category);
            }
        });
    }

    private static void itemPollCompletesItemQuest(GameTestHelper h) {
        String category = "GtItemPoll";
        ServerPlayer player = questPlayerAt(h, "GtItemPollP", "GtItemPollPlayer", 16.5d, new ArrayList<>());
        try {
            QuestObjective o = new QuestObjective(EnumQuestTask.ITEM);
            o.itemTag = itemTag(h, new ItemStack(Items.DIRT));
            o.maxProgress = 3;
            Quest q = quests(h).save(category, newQuest("GtItemPoll", EnumQuestCompletion.Instant, o));
            PlayerQuests.start(player, q, false);
            h.assertTrue(questData(player).active().containsKey(q.id), "active with no dirt");
            player.getInventory().add(new ItemStack(Items.DIRT, 3));

            afterPlayerTicks(h, player, category,
                    () -> h.assertTrue(questData(player).isFinished(q.id), "finished by the item poll"));
        } catch (RuntimeException e) {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
            throw e;
        }
    }

    /** Ledger ruling: with Step 1 a kill counts for an objective only when every earlier objective is done. */
    private static void stepOneOrdersKillProgress(GameTestHelper h) {
        String category = "GtStepKill";
        ServerPlayer player = questPlayerAt(h, "GtStepKillP", "GtStepKillPlayer", 16.5d, new ArrayList<>());
        try {
            Quest q = newQuest("GtStepKill", EnumQuestCompletion.Npc,
                    objective(EnumQuestTask.KILL, "minecraft:zombie", 1), objective(EnumQuestTask.KILL, "minecraft:skeleton", 1));
            q.setStep(1);
            q = quests(h).save(category, q);
            PlayerQuests.start(player, q, false);

            playerKills(h, player, h.spawn(EntityType.SKELETON, NpcCombatGameTests.offset(2, 0)));
            h.assertValueEqual(0, kills(player, q, 1), "skeleton before the zombie objective is done");

            playerKills(h, player, h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 1)));
            h.assertValueEqual(1, kills(player, q, 0), "zombie");
            h.assertValueEqual(0, kills(player, q, 1), "the zombie kill does not count for the skeleton");

            playerKills(h, player, h.spawn(EntityType.SKELETON, NpcCombatGameTests.offset(2, 2)));
            h.assertValueEqual(1, kills(player, q, 1), "skeleton after the zombie objective is done");
            h.assertTrue(questData(player).active().get(q.id).completed, "completed");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    /**
     * Task 6 carry-over: a DIALOG objective read before the start completes the quest on start, and on the poll for a
     * next quest started by a turn-in (not checked there, see {@code PlayerQuests.start}).
     */
    private static void alreadyReadDialogQuestCompletes(GameTestHelper h) {
        String category = "GtReadDlg";
        DialogRegistry dialogs = DialogRegistry.get(h.getLevel().getServer());
        ServerPlayer player = questPlayerAt(h, "GtReadDlgP", "GtReadDlgPlayer", 16.5d, new ArrayList<>());
        try {
            Dialog dialog = dialogs.save(category, Dialog.load(-1, category, new CompoundTag()));
            player.getData(NpcAttachments.DIALOG_DATA).read(dialog.id);
            QuestObjective direct = new QuestObjective(EnumQuestTask.DIALOG);
            direct.targetId = dialog.id;
            Quest started = quests(h).save(category, newQuest("GtReadDlgStart", EnumQuestCompletion.Instant, direct));

            PlayerQuests.start(player, started, false);
            h.assertTrue(questData(player).isFinished(started.id), "finished on start");

            QuestObjective chained = new QuestObjective(EnumQuestTask.DIALOG);
            chained.targetId = dialog.id;
            Quest next = quests(h).save(category, newQuest("GtReadDlgNext", EnumQuestCompletion.Instant, chained));
            Quest first = newQuest("GtReadDlgFirst", EnumQuestCompletion.Instant, objective(EnumQuestTask.MANUAL, "GtReadDlg", 1));
            first.setNextQuestId(next.id);
            first = quests(h).save(category, first);
            PlayerQuests.start(player, first, false);
            PlayerQuests.setProgress(player, first, first.objectives().get(0), 1);
            h.assertTrue(questData(player).isFinished(first.id), "first quest turned in");
            h.assertTrue(questData(player).active().containsKey(next.id), "next quest started");

            afterPlayerTicks(h, player, category,
                    () -> h.assertTrue(questData(player).isFinished(next.id), "next quest finished by the poll"));
        } catch (RuntimeException e) {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
            dialogs.deleteCategory(category);
            throw e;
        }
    }

    /** 1.12.2 {@code ShowProgressInChat} false: kills and crafts count, but no kill or craft progress line is sent. */
    private static void progressChatOffSendsNoProgressLines(GameTestHelper h) {
        String category = "GtChatOff";
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = questPlayerAt(h, "GtChatOffP", "GtChatOffPlayer", 16.5d, messages);
        try {
            QuestObjective craft = new QuestObjective(EnumQuestTask.CRAFT);
            craft.itemTag = itemTag(h, new ItemStack(Items.STICK));
            craft.maxProgress = 8;
            Quest q = newQuest("GtChatOff", EnumQuestCompletion.Npc, objective(EnumQuestTask.KILL, "minecraft:zombie", 2), craft);
            q.setShowProgressInChat(false);
            q = quests(h).save(category, q);
            PlayerQuests.start(player, q, false);

            playerKills(h, player, h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 0)));
            playerKills(h, player, h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 1)));
            NeoForge.EVENT_BUS.post(new PlayerEvent.ItemCraftedEvent(player, new ItemStack(Items.STICK, 4), new SimpleContainer(4)));

            h.assertValueEqual(2, kills(player, q, 0), "kills counted");
            h.assertValueEqual(4, questData(player).active().get(q.id).crafted(1), "craft counted");
            for (String key : List.of("quest.message.kill.0", "quest.message.kill.1", "quest.message.craft.0",
                    "quest.message.craft.1")) {
                h.assertFalse(sent(messages, key), key + " not sent: " + messages);
            }
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    /** The poll runs on a player's every 20th tick only. */
    private static void itemPollWaitsForItsTick(GameTestHelper h) {
        String category = "GtPollTick";
        ServerPlayer player = questPlayerAt(h, "GtPollTickP", "GtPollTickPlayer", 16.5d, new ArrayList<>());
        try {
            QuestObjective o = new QuestObjective(EnumQuestTask.ITEM);
            o.itemTag = itemTag(h, new ItemStack(Items.DIRT));
            o.maxProgress = 3;
            Quest q = quests(h).save(category, newQuest("GtPollTick", EnumQuestCompletion.Instant, o));
            PlayerQuests.start(player, q, false);
            player.getInventory().add(new ItemStack(Items.DIRT, 3));

            player.tickCount = 7;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            h.assertTrue(questData(player).active().containsKey(q.id), "not polled on tick 7");

            player.tickCount = 40;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            h.assertTrue(questData(player).isFinished(q.id), "polled on tick 40");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    /**
     * Final-review F1: every 200th tick every active quest is checked (1.12.2 {@code ServerTickHandler}), so an
     * {@code Instant} quest left complete is turned in: counts set without a check (an import, a reload), a quest
     * already marked completed, and one completed by a quest command inside another turn-in (the turn-in guard drops
     * that nested turn-in). An {@code Npc} quest is told completed once, not at every check.
     */
    private static void recheckTurnsInStrandedInstantQuests(GameTestHelper h) {
        String category = "GtRecheck";
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = questPlayerAt(h, "GtRecheckP", "GtRecheckPlayer", 16.5d, messages);
        try {
            Quest full = quests(h).save(category, newQuest("GtRecheckFull", EnumQuestCompletion.Instant,
                    objective(EnumQuestTask.KILL, "minecraft:zombie", 2)));
            Quest marked = quests(h).save(category, newQuest("GtRecheckMarked", EnumQuestCompletion.Instant,
                    objective(EnumQuestTask.KILL, "minecraft:zombie", 1)));
            Quest nested = quests(h).save(category, newQuest("GtRecheckNested", EnumQuestCompletion.Instant,
                    objective(EnumQuestTask.MANUAL, "GtRecheckNestedTask", 1)));
            Quest outer = newQuest("GtRecheckOuter", EnumQuestCompletion.Instant,
                    objective(EnumQuestTask.MANUAL, "GtRecheckOuterTask", 1));
            outer.setCommand("noppes quest objective @a[tag=GtRecheckP,limit=1] " + nested.id + " 0 1");
            outer = quests(h).save(category, outer);
            Quest npc = quests(h).save(category, newQuest("GtRecheckNpc", EnumQuestCompletion.Npc,
                    objective(EnumQuestTask.KILL, "minecraft:zombie", 1)));
            for (Quest q : List.of(full, marked, nested, outer, npc)) {
                h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start " + q.title());
            }
            questData(player).active().get(full.id).setCount(0, "minecraft:zombie", 2);
            questData(player).active().get(marked.id).setCount(0, "minecraft:zombie", 1);
            questData(player).active().get(marked.id).completed = true;
            questData(player).active().get(npc.id).setCount(0, "minecraft:zombie", 1);
            PlayerQuests.setProgress(player, outer, outer.objectives().get(0), 1);
            h.assertTrue(questData(player).isFinished(outer.id), "outer quest turned in");
            PlayerQuestData.ActiveQuest inner = questData(player).active().get(nested.id);
            h.assertTrue(inner != null && inner.completed, "nested quest completed inside the turn-in, not turned in");

            player.tickCount = 180;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            h.assertTrue(questData(player).active().containsKey(full.id), "tick 180 checks only item and dialog quests");
            h.assertFalse(questData(player).active().get(npc.id).completed, "Npc quest not checked on tick 180");

            messages.clear();
            player.tickCount = 200;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            h.assertTrue(questData(player).isFinished(full.id), "full counts turned in on tick 200");
            h.assertTrue(questData(player).isFinished(marked.id), "quest marked completed turned in on tick 200");
            h.assertTrue(questData(player).isFinished(nested.id), "nested quest turned in on tick 200");
            h.assertTrue(questData(player).active().get(npc.id).completed, "Npc quest completed on tick 200");
            h.assertTrue(sent(messages, "quest.completed"), "Npc quest completed message: " + messages);

            messages.clear();
            player.tickCount = 400;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            h.assertFalse(sent(messages, "quest.completed"), "no second completed message: " + messages);
            h.assertFalse(questData(player).isFinished(npc.id), "Npc quest waits for its turn-in");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    /** Final-review F3: a dead player is not paid; the quest stays completed and the recheck turns it in after. */
    private static void deadPlayerTurnInWaitsForRespawn(GameTestHelper h) {
        String category = "GtDeadTurnIn";
        ServerPlayer player = questPlayerAt(h, "GtDeadTurnInP", "GtDeadTurnInPlayer", 16.5d, new ArrayList<>());
        try {
            Quest q = newQuest("GtDeadTurnIn", EnumQuestCompletion.Instant, objective(EnumQuestTask.KILL, "minecraft:zombie", 1));
            q.rewardTags().add(reward(h, new ItemStack(Items.BREAD), 100.0d));
            q = quests(h).save(category, q);
            PlayerQuests.start(player, q, false);
            player.setHealth(0.0f);
            h.assertTrue(player.isDeadOrDying(), "player dead");

            PlayerQuests.setProgress(player, q, q.objectives().get(0), 1);

            PlayerQuestData.ActiveQuest active = questData(player).active().get(q.id);
            h.assertTrue(active != null && active.completed, "completed, not turned in while dead");
            h.assertValueEqual(0, count(player, Items.BREAD), "no reward while dead");

            player.setHealth(20.0f);
            player.tickCount = 200;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            h.assertTrue(questData(player).isFinished(q.id), "turned in by the recheck once alive");
            h.assertValueEqual(1, count(player, Items.BREAD), "reward once alive");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    // ---- /noppes dialog (Task 8) ----

    private static final Vec3 COMMAND_SOURCE = new Vec3(8.5d, 1.0d, 8.5d);

    private static Dialog saveDialog(DialogRegistry dialogs, String category, String title) {
        CompoundTag file = new CompoundTag();
        file.putString("DialogTitle", title);
        return dialogs.save(category, Dialog.load(-1, category, file));
    }

    private static void dialogReadAndUnread(GameTestHelper h) {
        String category = "GtDialogA";
        DialogRegistry dialogs = DialogRegistry.get(h.getLevel().getServer());
        ServerPlayer player = questPlayerAt(h, "GtDialogAP", "GtDialogAPlayer", 16.5d, new ArrayList<>());
        try {
            Dialog dialog = saveDialog(dialogs, category, "Hello");
            var read = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes dialog read @a[tag=GtDialogAP] " + dialog.id);
            h.assertValueEqual(1, read.result(), "read result: " + read.error());
            h.assertTrue(player.getData(NpcAttachments.DIALOG_DATA).has(dialog.id), "read");
            h.assertTrue(read.messages().contains("Player \"GtDialogAPlayer\" read dialog " + dialog.id), "" + read.messages());
            var unread = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes dialog unread @a[tag=GtDialogAP] " + dialog.id);
            h.assertValueEqual(1, unread.result(), "unread result: " + unread.error());
            h.assertFalse(player.getData(NpcAttachments.DIALOG_DATA).has(dialog.id), "unread");
            h.assertTrue(unread.messages().contains("Player \"GtDialogAPlayer\" unread dialog " + dialog.id),
                    "" + unread.messages());
            h.succeed();
        } finally {
            removePlayer(h, player);
            dialogs.deleteCategory(category);
        }
    }

    private static void dialogReadCompletesDialogQuest(GameTestHelper h) {
        String category = "GtDialogQ";
        DialogRegistry dialogs = DialogRegistry.get(h.getLevel().getServer());
        ServerPlayer player = questPlayerAt(h, "GtDialogQP", "GtDialogQPlayer", 16.5d, new ArrayList<>());
        try {
            Dialog dialog = saveDialog(dialogs, category, "Talk");
            QuestObjective o = new QuestObjective(EnumQuestTask.DIALOG);
            o.targetId = dialog.id;
            Quest q = quests(h).save(category, newQuest("GtDialogQ", EnumQuestCompletion.Instant, o));
            // start before reading: not complete, so it stays active until the read
            h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start");
            h.assertTrue(questData(player).active().containsKey(q.id), "active");
            var read = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes dialog read @a[tag=GtDialogQP] " + dialog.id);
            h.assertValueEqual(1, read.result(), "read result: " + read.error());
            h.assertTrue(questData(player).isFinished(q.id), "finished by the read");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
            dialogs.deleteCategory(category);
        }
    }

    private static void dialogUnknownIdIsAnError(GameTestHelper h) {
        ServerPlayer player = questPlayerAt(h, "GtDialogUP", "GtDialogUPlayer", 16.5d, new ArrayList<>());
        try {
            int missing = DialogRegistry.get(h.getLevel().getServer()).all().stream().mapToInt(d -> d.id).max().orElse(0) + 5000;
            for (String verb : List.of("read", "unread")) {
                var run = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes dialog " + verb + " @a[tag=GtDialogUP] " + missing);
                h.assertValueEqual("Unknown dialog id: " + missing, run.error(), verb + " error");
            }
            h.assertFalse(player.getData(NpcAttachments.DIALOG_DATA).has(missing), "nothing recorded");
            h.succeed();
        } finally {
            removePlayer(h, player);
        }
    }

    private static void dialogListShowsDialog(GameTestHelper h) {
        String category = "GtDialogB";
        DialogRegistry dialogs = DialogRegistry.get(h.getLevel().getServer());
        try {
            Dialog dialog = saveDialog(dialogs, category, "Listed");
            var all = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes dialog list");
            h.assertTrue(all.error() == null, "list error: " + all.error());
            h.assertValueEqual("--- Dialogs ---", all.messages().get(0), "header");
            h.assertValueEqual("------------------------------------", all.messages().get(all.messages().size() - 1), "footer");
            String line = dialog.id + ": GtDialogB/Listed";
            h.assertTrue(all.messages().contains(line), line + " in " + all.messages());
            var filtered = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes dialog list GtDialogB");
            h.assertTrue(filtered.messages().contains(line), "filtered: " + filtered.messages());
            var unknown = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes dialog list GtNoSuchCategory");
            h.assertValueEqual("Unknown dialog category \"GtNoSuchCategory\"", unknown.error(), "unknown category");
            h.succeed();
        } finally {
            dialogs.deleteCategory(category);
        }
    }

    private static void dialogNeedsGamemaster(GameTestHelper h) {
        String category = "GtDialogG";
        DialogRegistry dialogs = DialogRegistry.get(h.getLevel().getServer());
        ServerPlayer player = questPlayerAt(h, "GtDialogGP", "GtDialogGPlayer", 16.5d, new ArrayList<>());
        try {
            Dialog dialog = saveDialog(dialogs, category, "Denied");
            var all = net.minecraft.server.permissions.LevelBasedPermissionSet.ALL;
            var read = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes dialog read @a[tag=GtDialogGP] " + dialog.id, all);
            h.assertTrue(read.error() != null, "read refused at level 0");
            h.assertFalse(player.getData(NpcAttachments.DIALOG_DATA).has(dialog.id), "nothing read");
            h.assertTrue(NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes dialog list", all).error() != null,
                    "list refused at level 0");
            h.assertTrue(NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes dialog reload", all).error() != null,
                    "reload refused at level 0");
            var help = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes help dialog");
            h.assertValueEqual(1, help.result(), "help result");
            for (String line : List.of("read: force read", "unread: force unread dialog",
                    "reload: reload dialogs from disk", "list: list dialogs")) {
                h.assertTrue(help.messages().contains(line), "help dialog lists '" + line + "': " + help.messages());
            }
            h.succeed();
        } finally {
            removePlayer(h, player);
            dialogs.deleteCategory(category);
        }
    }

    private static void dialogReloadReadsNewFile(GameTestHelper h) {
        String category = "GtReloadD";
        DialogRegistry dialogs = DialogRegistry.get(h.getLevel().getServer());
        try {
            int id = dialogs.all().stream().mapToInt(d -> d.id).max().orElse(0) + 1000;
            CompoundTag file = new CompoundTag();
            file.putString("DialogTitle", "FromDisk");
            try {
                new noppes.npcs.util.CategoryFolder(dialogs.root()).write(category, id, file);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            h.assertTrue(dialogs.get(id) == null, "not known before the reload");
            var run = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes dialog reload");
            h.assertValueEqual(1, run.result(), "reload result: " + run.error());
            h.assertTrue(DialogRegistry.get(h.getLevel().getServer()).get(id) != null, "dialog loaded");
            h.assertValueEqual("FromDisk", DialogRegistry.get(h.getLevel().getServer()).get(id).title(), "title");
            h.assertTrue(run.messages().stream().anyMatch(m -> m.matches("Loaded \\d+ dialogs in \\d+ categories")),
                    "reload reply in " + run.messages());
            h.succeed();
        } finally {
            dialogs.deleteCategory(category);
            dialogs.load(h.getLevel().registryAccess());
        }
    }

    // ---- /noppes quest (Task 9) ----

    private static void questStartByIdAndTitle(GameTestHelper h) {
        String category = "GtQuestA";
        ServerPlayer player = questPlayerAt(h, "GtQuestAP", "GtQuestAPlayer", 16.5d, new ArrayList<>());
        try {
            Quest q = quests(h).save(category, newQuest("GtQuestA Title", EnumQuestCompletion.Npc,
                    objective(EnumQuestTask.MANUAL, "GtQuestATask", 1)));
            var byId = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest start @a[tag=GtQuestAP] " + q.id);
            h.assertValueEqual(1, byId.result(), "start result: " + byId.error());
            h.assertTrue(questData(player).active().containsKey(q.id), "active by id");
            h.assertTrue(byId.messages().contains("Player \"GtQuestAPlayer\" started the quest ID: " + q.id), "" + byId.messages());
            PlayerQuests.stop(player, q.id);
            var byTitle = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest start @a[tag=GtQuestAP] \"gtquesta title\"");
            h.assertValueEqual(1, byTitle.result(), "start by title: " + byTitle.error());
            h.assertTrue(questData(player).active().containsKey(q.id), "active by title");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void questStartUnsetIsAnError(GameTestHelper h) {
        String category = "GtQuestU";
        ServerPlayer player = questPlayerAt(h, "GtQuestUP", "GtQuestUPlayer", 16.5d, new ArrayList<>());
        try {
            Quest q = quests(h).save(category, newQuest("GtQuestU", EnumQuestCompletion.Npc));
            var run = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest start @a[tag=GtQuestUP] " + q.id);
            h.assertValueEqual("Quest " + q.id + " is not set up", run.error(), "error");
            h.assertFalse(questData(player).active().containsKey(q.id), "nothing active");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void questFinishRecordsWithoutRewards(GameTestHelper h) {
        String category = "GtQuestF";
        ServerPlayer player = questPlayerAt(h, "GtQuestFP", "GtQuestFPlayer", 16.5d, new ArrayList<>());
        try {
            Quest q = rewardedKillQuest(h, category, "GtQuestF", EnumQuestCompletion.Npc, "GtQuestFDone", -1);
            PlayerQuests.start(player, q, true);
            var run = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest finish @a[tag=GtQuestFP] " + q.id);
            h.assertValueEqual(1, run.result(), "finish result: " + run.error());
            h.assertTrue(run.messages().contains("Player \"GtQuestFPlayer\" finished the quest ID: " + q.id), "" + run.messages());
            h.assertTrue(questData(player).isFinished(q.id), "finished");
            h.assertFalse(questData(player).active().containsKey(q.id), "no longer active");
            h.assertValueEqual(0, count(player, Items.BREAD), "no bread");
            h.assertFalse(player.getTags().contains("GtQuestFDone"), "quest command did not run");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void questStopAndRemove(GameTestHelper h) {
        String category = "GtQuestS";
        ServerPlayer player = questPlayerAt(h, "GtQuestSP", "GtQuestSPlayer", 16.5d, new ArrayList<>());
        try {
            Quest q = quests(h).save(category, newQuest("GtQuestS", EnumQuestCompletion.Npc,
                    objective(EnumQuestTask.MANUAL, "GtQuestSTask", 1)));
            PlayerQuests.start(player, q, true);
            var stop = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest stop @a[tag=GtQuestSP] " + q.id);
            h.assertValueEqual(1, stop.result(), "stop result: " + stop.error());
            h.assertTrue(stop.messages().contains("Player \"GtQuestSPlayer\" stopped the quest ID: " + q.id), "" + stop.messages());
            h.assertFalse(questData(player).active().containsKey(q.id), "stopped");
            var again = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest stop @a[tag=GtQuestSP] " + q.id);
            h.assertTrue(again.error() == null, "no error: " + again.error());
            h.assertTrue(again.messages().contains("Player \"GtQuestSPlayer\" does not have quest ID: " + q.id + " active"),
                    "" + again.messages());
            PlayerQuests.start(player, q, true);
            PlayerQuests.finish(player, q, false);
            PlayerQuests.start(player, q, true);
            var remove = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest remove @a[tag=GtQuestSP] " + q.id);
            h.assertValueEqual(1, remove.result(), "remove result: " + remove.error());
            h.assertTrue(remove.messages().contains("Player \"GtQuestSPlayer\" has quest ID: " + q.id + " removed"),
                    "" + remove.messages());
            h.assertFalse(questData(player).active().containsKey(q.id), "not active");
            h.assertFalse(questData(player).isFinished(q.id), "not finished");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void questObjectiveListsAndSets(GameTestHelper h) {
        String category = "GtQuestO";
        ServerPlayer player = questPlayerAt(h, "GtQuestOP", "GtQuestOPlayer", 16.5d, new ArrayList<>());
        try {
            Quest q = quests(h).save(category, newQuest("GtQuestO", EnumQuestCompletion.Instant,
                    objective(EnumQuestTask.KILL, "minecraft:zombie", 3)));
            String base = "noppes quest objective @a[tag=GtQuestOP,limit=1] " + q.id;
            var notActive = NpcCommandGameTests.run(h, COMMAND_SOURCE, base);
            h.assertValueEqual("Player doesnt have quest active ID:" + q.id, notActive.error(), "not active");
            PlayerQuests.start(player, q, true);
            var list = NpcCommandGameTests.run(h, COMMAND_SOURCE, base);
            h.assertTrue(list.messages().contains("0: KILL minecraft:zombie 0/3"), "" + list.messages());
            var plus = NpcCommandGameTests.run(h, COMMAND_SOURCE, base + " 0 +2");
            h.assertTrue(plus.error() == null, "+2 error: " + plus.error());
            h.assertValueEqual(2, PlayerQuests.progress(player, q, q.objectives().get(0)), "progress after +2");
            h.assertTrue(plus.messages().contains("0: KILL minecraft:zombie 2/3"), "" + plus.messages());
            var minus = NpcCommandGameTests.run(h, COMMAND_SOURCE, base + " 0 -5");
            h.assertTrue(minus.error() == null, "-5 error: " + minus.error());
            h.assertValueEqual(0, PlayerQuests.progress(player, q, q.objectives().get(0)), "clamped to 0");
            var tooHigh = NpcCommandGameTests.run(h, COMMAND_SOURCE, base + " 0 4");
            h.assertValueEqual("Progress has to be between 0 and 3", tooHigh.error(), "absolute 4");
            var word = NpcCommandGameTests.run(h, COMMAND_SOURCE, base + " 0 abc");
            h.assertValueEqual("Value must be an integer. (abc)", word.error(), "not a number");
            var badIndex = NpcCommandGameTests.run(h, COMMAND_SOURCE, base + " 1");
            h.assertValueEqual("Invalid objective number was given ( 0<>0)", badIndex.error(), "index");
            var one = NpcCommandGameTests.run(h, COMMAND_SOURCE, base + " 0");
            h.assertTrue(one.messages().contains("0: KILL minecraft:zombie 0/3"), "" + one.messages());
            h.assertTrue(questData(player).active().containsKey(q.id), "still active");
            var full = NpcCommandGameTests.run(h, COMMAND_SOURCE, base + " 0 3");
            h.assertTrue(full.error() == null, "3 error: " + full.error());
            h.assertTrue(questData(player).isFinished(q.id), "quest finished");
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void questObjectiveItemIsAnError(GameTestHelper h) {
        String category = "GtQuestI";
        ServerPlayer player = questPlayerAt(h, "GtQuestIP", "GtQuestIPlayer", 16.5d, new ArrayList<>());
        try {
            QuestObjective item = new QuestObjective(EnumQuestTask.ITEM);
            item.itemTag = itemTag(h, new ItemStack(Items.BREAD));
            item.maxProgress = 2;
            Quest q = quests(h).save(category, newQuest("GtQuestI", EnumQuestCompletion.Npc, item));
            PlayerQuests.start(player, q, true);
            var run = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest objective @a[tag=GtQuestIP,limit=1] " + q.id + " 0 1");
            h.assertValueEqual("Cant set the progress of ItemTask", run.error(), "error");
            var list = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest objective @a[tag=GtQuestIP,limit=1] " + q.id);
            h.assertTrue(list.messages().contains("0: ITEM minecraft:bread 0/2"), "" + list.messages());
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void questUnknownIsAnError(GameTestHelper h) {
        ServerPlayer player = questPlayerAt(h, "GtQuestKP", "GtQuestKPlayer", 16.5d, new ArrayList<>());
        try {
            int missing = quests(h).all().stream().mapToInt(q -> q.id).max().orElse(0) + 5000;
            for (String verb : List.of("start", "finish", "stop", "remove")) {
                var run = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest " + verb + " @a[tag=GtQuestKP] " + missing);
                h.assertValueEqual("Unknown Quest ID \"" + missing + "\"", run.error(), verb + " error");
            }
            var obj = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest objective @a[tag=GtQuestKP,limit=1] \"No Such GtQuest\"");
            h.assertValueEqual("Unknown Quest ID \"No Such GtQuest\"", obj.error(), "objective error");
            h.succeed();
        } finally {
            removePlayer(h, player);
        }
    }

    private static void questListShowsQuest(GameTestHelper h) {
        String category = "GtQuestL";
        try {
            Quest q = quests(h).save(category, newQuest("GtQuestL Listed", EnumQuestCompletion.Npc,
                    objective(EnumQuestTask.MANUAL, "GtQuestLTask", 1)));
            var all = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest list");
            h.assertTrue(all.error() == null, "list error: " + all.error());
            h.assertValueEqual("--- Quests ---", all.messages().get(0), "header");
            h.assertValueEqual("------------------------------------", all.messages().get(all.messages().size() - 1), "footer");
            String line = q.id + ": GtQuestL/GtQuestL Listed";
            h.assertTrue(all.messages().contains(line), line + " in " + all.messages());
            var filtered = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest list GtQuestL");
            h.assertTrue(filtered.messages().contains(line), "filtered: " + filtered.messages());
            var unknown = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest list GtNoSuchCategory");
            h.assertValueEqual("Unknown quest category \"GtNoSuchCategory\"", unknown.error(), "unknown category");
            h.succeed();
        } finally {
            quests(h).deleteCategory(category);
        }
    }

    private static void questNeedsGamemaster(GameTestHelper h) {
        String category = "GtQuestG";
        ServerPlayer player = questPlayerAt(h, "GtQuestGP", "GtQuestGPlayer", 16.5d, new ArrayList<>());
        try {
            Quest q = quests(h).save(category, newQuest("GtQuestG", EnumQuestCompletion.Npc,
                    objective(EnumQuestTask.MANUAL, "GtQuestGTask", 1)));
            var all = net.minecraft.server.permissions.LevelBasedPermissionSet.ALL;
            var start = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest start @a[tag=GtQuestGP] " + q.id, all);
            h.assertTrue(start.error() != null, "start refused at level 0");
            h.assertFalse(questData(player).active().containsKey(q.id), "nothing started");
            h.assertTrue(NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest list", all).error() != null,
                    "list refused at level 0");
            h.assertTrue(NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest reload", all).error() != null,
                    "reload refused at level 0");
            h.assertTrue(NpcCommandGameTests.run(h, COMMAND_SOURCE,
                    "noppes quest objective @a[tag=GtQuestGP,limit=1] " + q.id, all).error() != null, "objective refused at level 0");
            var help = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes help quest");
            h.assertValueEqual(1, help.result(), "help result");
            for (String line : List.of("start: Start a quest", "finish: Finish a quest", "stop: Stop a started quest",
                    "remove: Removes a quest from finished and active quests",
                    "objective: get/set objectives for quests progress", "reload: reload quests from disk",
                    "list: list quests")) {
                h.assertTrue(help.messages().contains(line), "help quest lists '" + line + "': " + help.messages());
            }
            h.succeed();
        } finally {
            removePlayer(h, player);
            quests(h).deleteCategory(category);
        }
    }

    private static void questReloadReadsNewFile(GameTestHelper h) {
        String category = "GtReloadQ";
        QuestRegistry registry = quests(h);
        try {
            int id = registry.all().stream().mapToInt(q -> q.id).max().orElse(0) + 1000;
            CompoundTag file = new CompoundTag();
            file.putString("Title", "FromDisk");
            try {
                new noppes.npcs.util.CategoryFolder(registry.root()).write(category, id, file);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            h.assertTrue(registry.get(id) == null, "not known before the reload");
            var run = NpcCommandGameTests.run(h, COMMAND_SOURCE, "noppes quest reload");
            h.assertValueEqual(1, run.result(), "reload result: " + run.error());
            h.assertTrue(QuestRegistry.get(h.getLevel().getServer()).get(id) != null, "quest loaded");
            h.assertValueEqual("FromDisk", QuestRegistry.get(h.getLevel().getServer()).get(id).title(), "title");
            h.assertTrue(run.messages().stream().anyMatch(m -> m.matches("Loaded \\d+ quests in \\d+ categories")),
                    "reload reply in " + run.messages());
            h.succeed();
        } finally {
            registry.deleteCategory(category);
            registry.load(h.getLevel().registryAccess());
        }
    }

    // ---- 1.12.2 player import (Task 10) ----

    private static final int FIXTURE_FACTION = 1;

    private static int factionPoints(GameTestHelper h, ServerPlayer player) {
        Faction faction = FactionRegistry.get(h.getLevel().getServer()).get(FIXTURE_FACTION);
        h.assertTrue(faction != null, "faction 1 exists");
        return player.getData(NpcAttachments.FACTION_POINTS).get(faction);
    }

    private static void importFillsAttachments(GameTestHelper h) {
        Path root = privateRoot(h, "import_fills_attachments");
        ServerPlayer player = questPlayer(h, "GtImportFillP", "GtImportFillPlayer");
        try {
            Path file = installPlayerFile(root.resolve("playerdata"), player.getUUID());
            byte[] before = Files.readAllBytes(file);

            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "imported");

            var dialogs = player.getData(NpcAttachments.DIALOG_DATA);
            h.assertTrue(dialogs.has(9001) && dialogs.has(9002), "dialogs 9001 and 9002 read: " + dialogs.readIds());
            PlayerQuestData quests = questData(player);
            PlayerQuestData.ActiveQuest shift = quests.active().get(9001);
            h.assertTrue(shift != null, "quest 9001 active: " + quests.active().keySet());
            h.assertValueEqual(1, shift.count(0), "quest 9001 kill count");
            h.assertValueEqual(OptionalLong.of(1234L), quests.finishedAt(9003), "quest 9003 finished at");
            PlayerQuestData.ActiveQuest missing = quests.active().get(9090);
            h.assertTrue(missing != null, "an active quest without its quest file is kept (ruling 9)");
            CompoundTag crafted = missing.extra.getListOrEmpty("Crafts").getCompoundOrEmpty(0).getCompoundOrEmpty("Item");
            h.assertValueEqual(Items.SPRUCE_PLANKS, decode(h, crafted).getItem(), "crafted item upgraded (planks:1)");
            h.assertValueEqual(1500, factionPoints(h, player), "faction 1 points");
            h.assertTrue(java.util.Arrays.equals(before, Files.readAllBytes(file)), "the 1.12.2 file is unchanged");
            h.succeed();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            removePlayer(h, player);
            deleteTree(root);
        }
    }

    /** Review Focus 5: a second import changes nothing, so progress made since the first one stays. */
    private static void importRunsOnce(GameTestHelper h) {
        Path root = privateRoot(h, "import_runs_once");
        ServerPlayer player = questPlayer(h, "GtImportOnceP", "GtImportOncePlayer");
        try {
            installPlayerFile(root.resolve("playerdata"), player.getUUID());
            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "first import");
            questData(player).active().get(9001).setCount(0, "zombie", 2);

            h.assertFalse(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "second import");
            h.assertValueEqual(2, questData(player).active().get(9001).count(0), "progress since the first import kept");

            questData(player).clear();
            h.assertFalse(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "import after the quests emptied");
            h.assertTrue(questData(player).isEmpty(), "quests stopped since the import do not come back");
            h.succeed();
        } finally {
            removePlayer(h, player);
            deleteTree(root);
        }
    }

    private static void importSkipsExistingFactionPoints(GameTestHelper h) {
        Path root = privateRoot(h, "import_skips_existing_faction_points");
        ServerPlayer player = questPlayer(h, "GtImportFacP", "GtImportFacPlayer");
        try {
            installPlayerFile(root.resolve("playerdata"), player.getUUID());
            player.getData(NpcAttachments.FACTION_POINTS).set(FIXTURE_FACTION, 42);

            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "dialogs and quests imported");
            h.assertValueEqual(42, factionPoints(h, player), "faction points set before the import kept");
            h.assertTrue(questData(player).active().containsKey(9001), "quests imported");
            h.succeed();
        } finally {
            removePlayer(h, player);
            deleteTree(root);
        }
    }

    /** The login hook reads {@code <world>/customnpcs/playerdata}; the player's own random UUID keeps it private. */
    private static void loginImportsLegacyPlayer(GameTestHelper h) {
        Path playerdata = h.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("customnpcs/playerdata");
        UUID uuid = UUID.randomUUID();
        installPlayerFile(playerdata, uuid);
        ServerPlayer player = null;
        try {
            player = NpcCommandGameTests.survivalServerPlayer(h, "GtImportLoginPlayer", uuid, m -> {});
            PlayerQuestData.ActiveQuest shift = questData(player).active().get(9001);
            h.assertTrue(shift != null, "quest 9001 imported at login");
            h.assertValueEqual(1, shift.count(0), "kill count imported at login");
            h.succeed();
        } finally {
            if (player != null) {
                removePlayer(h, player);
            }
            deleteTree(playerdata.resolve(uuid.toString()));
            try {
                Files.deleteIfExists(playerdata);
            } catch (java.nio.file.DirectoryNotEmptyException e) {
                // another test's player folder is still there; that test deletes it
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /**
     * Fix round 1 ruling: a returning player who played before {@code playerdata/} was copied in has attachments that
     * game code created empty (the item poll, a kill, a {@code getData}); the file appearing later still imports
     * fully, and only once.
     */
    private static void importFillsAttachmentsCreatedEmpty(GameTestHelper h) {
        Path root = privateRoot(h, "import_fills_attachments_created_empty");
        ServerPlayer player = questPlayerAt(h, "GtImportEmptyP", "GtImportEmptyPlayer", 16.5d, new ArrayList<>());
        try {
            player.tickCount = 0;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            playerKills(h, player, h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 0)));
            player.getData(NpcAttachments.DIALOG_DATA);
            player.getData(NpcAttachments.FACTION_POINTS);
            h.assertTrue(player.hasData(NpcAttachments.QUEST_DATA) && player.hasData(NpcAttachments.DIALOG_DATA)
                    && player.hasData(NpcAttachments.FACTION_POINTS), "attachments created empty before the file");
            h.assertFalse(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "no file yet");

            installPlayerFile(root.resolve("playerdata"), player.getUUID());
            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "imported once the file is there");
            var dialogs = player.getData(NpcAttachments.DIALOG_DATA);
            h.assertTrue(dialogs.has(9001) && dialogs.has(9002), "dialogs imported: " + dialogs.readIds());
            h.assertValueEqual(1, questData(player).active().get(9001).count(0), "quest 9001 imported with its count");
            h.assertValueEqual(OptionalLong.of(1234L), questData(player).finishedAt(9003), "quest 9003 imported");
            h.assertValueEqual(1500, factionPoints(h, player), "faction points imported");

            questData(player).active().get(9001).setCount(0, "zombie", 2);
            h.assertFalse(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "second import");
            h.assertValueEqual(2, questData(player).active().get(9001).count(0), "nothing imported twice");
            h.succeed();
        } finally {
            removePlayer(h, player);
            deleteTree(root);
        }
    }

    /**
     * Exit test (ruling P3): the fixture's dialogs and quests are installed into the server roots under categories of
     * this test and reloaded, the 1.12.2 player file is imported from a private root, and the imported kill quest
     * completes with one more kill: rewards (the poppy needs the {@code Rewards[].Item} upgrade), then the next quest, an {@code Npc} quest that stays completed.
     */
    private static void exitLegacyWorldQuestCompletes(GameTestHelper h) {
        String questCategory = "GtExitLegacyQ";
        String dialogCategory = "GtExitLegacyD";
        Path root = privateRoot(h, "exit_legacy_world_quest_completes");
        QuestRegistry quests = quests(h);
        DialogRegistry dialogs = DialogRegistry.get(h.getLevel().getServer());
        ServerPlayer player = questPlayerAt(h, "GtExitLegacyP", "GtExitLegacyPlayer", 16.5d, new ArrayList<>());
        try {
            for (String name : FIXTURE_FILES) {
                String file = name.substring(name.lastIndexOf('/') + 1);
                copyFixture(name, name.startsWith("dialogs/")
                        ? dialogs.root().resolve(dialogCategory).resolve(file)
                        : quests.root().resolve(questCategory).resolve(file));
            }
            dialogs.load(h.getLevel().registryAccess());
            quests.load(h.getLevel().registryAccess());
            Quest shift = quests.get(9001);
            h.assertTrue(shift != null && shift.title().equals("Night Shift"), "fixture quest 9001 installed");
            installPlayerFile(root.resolve("playerdata"), player.getUUID());
            h.assertTrue(LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "imported");
            h.assertValueEqual(1, kills(player, shift, 0), "1 of 2 zombies before the kill");

            playerKills(h, player, h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 0)));

            h.assertTrue(questData(player).isFinished(9001), "the second zombie completes and turns in quest 9001");
            h.assertValueEqual(1, count(player, Items.BREAD), "bread reward");
            h.assertValueEqual(1, count(player, Items.POPPY), "poppy reward (1.12.2 red_flower:0, upgraded on load)");
            h.assertValueEqual(10, player.totalExperience, "xp reward");
            h.assertTrue(questData(player).active().containsKey(9002), "next quest 9002 started");

            player.getInventory().add(new ItemStack(Items.OAK_LOG, 3));
            player.tickCount = 0;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));

            PlayerQuestData.ActiveQuest firewood = questData(player).active().get(9002);
            h.assertTrue(firewood != null && firewood.completed, "quest 9002 completed by the logs");
            h.assertFalse(questData(player).isFinished(9002), "Npc quest 9002 not turned in");
            h.assertValueEqual(3, count(player, Items.OAK_LOG), "logs kept until a turn-in");
            h.succeed();
        } finally {
            removePlayer(h, player);
            deleteTree(root);
            deleteTree(quests.root().resolve(questCategory));
            deleteTree(dialogs.root().resolve(dialogCategory));
            dialogs.load(h.getLevel().registryAccess());
            quests.load(h.getLevel().registryAccess());
        }
    }
}
