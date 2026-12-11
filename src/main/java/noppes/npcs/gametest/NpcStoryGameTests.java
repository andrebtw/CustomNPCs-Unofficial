package noppes.npcs.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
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

    /** Exit tests that need more than the arena's usual tick budget. */
    static final DeferredRegister<Consumer<GameTestHelper>> LONG =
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
        try {
            for (String name : FIXTURE_FILES) {
                Path target = root.resolve(name);
                Files.createDirectories(target.getParent());
                try (InputStream in = NpcStoryGameTests.class.getResourceAsStream(FIXTURE + name)) {
                    if (in == null) {
                        throw new IllegalStateException("missing fixture " + FIXTURE + name);
                    }
                    Files.copy(in, target);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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
}
