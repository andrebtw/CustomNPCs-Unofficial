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

    /** The hand-built 1.12.2 {@code customnpcs/} fixture (see the files for their contents). */
    static final String FIXTURE = "/data/customnpcs/gametest_fixture/story/";
    static final List<String> FIXTURE_FILES = List.of("dialogs/Legacy Talk/9001.json", "dialogs/Legacy Talk/9002.json",
            "quests/Legacy Jobs/9001.json", "quests/Legacy Jobs/9002.json", "quests/Legacy Jobs/9003.json");

    static {
        FUNCTIONS.register("legacy_items_upgraded_and_logged", () -> NpcStoryGameTests::legacyItemsUpgradedAndLogged);
        FUNCTIONS.register("legacy_cross_references_intact", () -> NpcStoryGameTests::legacyCrossReferencesIntact);
        FUNCTIONS.register("registry_loads_on_server_start", () -> NpcStoryGameTests::registryLoadsOnServerStart);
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
}
