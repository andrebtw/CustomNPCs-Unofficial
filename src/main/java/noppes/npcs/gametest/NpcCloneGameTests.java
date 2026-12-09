package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.clone.CloneStore;
import noppes.npcs.clone.CloneText;
import noppes.npcs.clone.LegacyCloneUpgrader;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.entity.data.DataInventory;
import noppes.npcs.entity.data.DropSet;
import noppes.npcs.registry.NpcEntities;

/**
 * GameTests for clones (stage 2d-2), run in the combat arena. Tests share one level and one world folder, so every
 * NPC and clone name is unique to its test.
 */
public final class NpcCloneGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** A hand-built 1.12.2 clone file (see the fixture for its contents). */
    static final String LEGACY_FIXTURE = "/data/customnpcs/gametest_fixture/clones/legacy_guard.json";

    static {
        FUNCTIONS.register("legacy_fixture_loads_into_npc", () -> NpcCloneGameTests::legacyFixtureLoadsIntoNpc);
        FUNCTIONS.register("unknown_item_is_dropped_and_logged", () -> NpcCloneGameTests::unknownItemIsDroppedAndLogged);
        FUNCTIONS.register("native_data_is_not_upgraded", () -> NpcCloneGameTests::nativeDataIsNotUpgraded);
        FUNCTIONS.register("add_saves_nearest_npc", () -> NpcCloneGameTests::addSavesNearestNpc);
        FUNCTIONS.register("add_with_clone_name_and_list", () -> NpcCloneGameTests::addWithCloneNameAndList);
        FUNCTIONS.register("list_shows_saved_clone", () -> NpcCloneGameTests::listShowsSavedClone);
        FUNCTIONS.register("del_removes_and_errors_when_missing", () -> NpcCloneGameTests::delRemovesAndErrorsWhenMissing);
        FUNCTIONS.register("add_rejects_escaping_name", () -> NpcCloneGameTests::addRejectsEscapingName);
        FUNCTIONS.register("add_rejects_dead_npc", () -> NpcCloneGameTests::addRejectsDeadNpc);
        FUNCTIONS.register("tab_out_of_range_is_an_error", () -> NpcCloneGameTests::tabOutOfRangeIsAnError);
        FUNCTIONS.register("clone_needs_gamemaster", () -> NpcCloneGameTests::cloneNeedsGamemaster);
        FUNCTIONS.register("clone_name_completions_use_underscores", () -> NpcCloneGameTests::cloneNameCompletionsUseUnderscores);
    }

    private NpcCloneGameTests() {}

    static CompoundTag legacyFixture() {
        try (InputStream in = NpcCloneGameTests.class.getResourceAsStream(LEGACY_FIXTURE)) {
            if (in == null) {
                throw new IllegalStateException("missing " + LEGACY_FIXTURE);
            }
            return CloneText.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | CloneText.ParseException e) {
            throw new IllegalStateException("unreadable " + LEGACY_FIXTURE, e);
        }
    }

    /** Creates (not adds) an NPC from clone data, as a spawn does after {@link CloneStore#cleanTags}. */
    private static EntityCustomNpc create(GameTestHelper h, CompoundTag data) {
        CloneStore.cleanTags(data);
        return (EntityCustomNpc) EntityType.create(NpcEntities.CUSTOM_NPC.get(), NpcGameTests.input(h, data), h.getLevel(),
                EntitySpawnReason.LOAD).orElseThrow();
    }

    private static void legacyFixtureLoadsIntoNpc(GameTestHelper h) {
        CompoundTag legacy = legacyFixture();
        h.assertFalse(legacy.contains("DataVersion"), "fixture is 1.12.2 data");
        var npc = create(h, LegacyCloneUpgrader.upgrade(legacy, "legacy_guard", h.getLevel().registryAccess()));
        h.assertValueEqual("Legacy Guard", npc.display.getName(), "name");
        h.assertValueEqual("customnpcs:textures/entity/humanmale/guardsteve.png", npc.display.getTexture(), "skin");
        h.assertValueEqual(40f, npc.getMaxHealth(), "max health");
        h.assertValueEqual(40f, npc.getHealth(), "health");
        h.assertValueEqual(7, npc.stats.melee.getStrength(), "melee strength");
        h.assertValueEqual(1, npc.ai.getMovingType(), "moving state");
        h.assertValueEqual(7, npc.ai.getWalkingRange(), "walking range");
        h.assertValueEqual(2, npc.advanced.getFactionId(), "faction");
        ItemStack sword = npc.getItemBySlot(EquipmentSlot.MAINHAND);
        h.assertValueEqual(Items.IRON_SWORD, sword.getItem(), "main hand");
        h.assertValueEqual(10, sword.getDamageValue(), "sword damage (1.12.2 Damage)");
        h.assertValueEqual(Items.DIAMOND_HELMET, npc.getItemBySlot(EquipmentSlot.HEAD).getItem(), "head");
        h.assertValueEqual(1, npc.inventory.drops.size(), "drop count");
        DropSet drop = npc.inventory.drops.get(0);
        h.assertValueEqual(Items.RED_WOOL, drop.item.getItem(), "drop item (1.12.2 wool:14)");
        h.assertValueEqual(50.0d, drop.chance, "drop chance");
        h.assertValueEqual(3, drop.amount[1], "drop max amount");
        h.succeed();
    }

    private static void unknownItemIsDroppedAndLogged(GameTestHelper h) {
        var result = LegacyCloneUpgrader.upgrade(legacyFixture(), h.getLevel().registryAccess());
        h.assertTrue(result.dropped().stream().anyMatch(d -> d.contains("othermod:widget")),
                "unknown item reported: " + result.dropped());
        for (String key : new String[] {"Attributes", "HandItems", "ArmorItems", "ActiveEffects", "UUIDMost", "UUIDLeast",
                "ModRev"}) {
            h.assertTrue(result.dropped().stream().anyMatch(d -> d.contains(key)), key + " reported: " + result.dropped());
            h.assertFalse(result.tag().contains(key), key + " removed");
        }
        var npc = create(h, result.tag());
        h.assertTrue(npc.inventory.getWeapon(DataInventory.OFF_HAND).isEmpty(), "unknown item slot empty");
        h.assertTrue(npc.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty(), "off hand empty");
        h.assertValueEqual(Items.IRON_SWORD, npc.inventory.getWeapon(DataInventory.MAIN_HAND).getItem(), "rest still loads");
        h.succeed();
    }

    private static void nativeDataIsNotUpgraded(GameTestHelper h) {
        var npc = h.spawn(NpcEntities.CUSTOM_NPC.get(), CENTER);
        npc.display.setName("GtCloneNative");
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(10);
        npc.inventory.setWeapon(DataInventory.MAIN_HAND, sword);
        npc.inventory.setArmor(DataInventory.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        DropSet drop = new DropSet();
        drop.item = new ItemStack(Items.RED_WOOL, 3);
        npc.inventory.drops.add(drop);
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, h.getLevel().registryAccess());
        npc.saveWithoutId(out);
        CompoundTag data = out.buildResult();
        data.putInt("DataVersion", SharedConstants.getCurrentVersion().dataVersion().version());
        CompoundTag before = data.copy();
        var file = new CloneStore.CloneFile("GtCloneNative", 1, data, false);
        h.assertValueEqual(before, file.entityData(h.getLevel().registryAccess()), "native data as saved");
        h.assertValueEqual(before, data, "file data untouched");
        npc.discard();
        h.succeed();
    }

    // ---- /noppes clone add|del|list ----

    private static final Vec3 SOURCE = new Vec3(CENTER.getX() + 0.5, CENTER.getY(), CENTER.getZ() + 0.5);

    private static CloneStore store(GameTestHelper h) {
        return CloneStore.of(h.getLevel().getServer());
    }

    private static void cleanup(GameTestHelper h, int tab, String... names) {
        for (String name : names) {
            store(h).delete(tab, name);
        }
    }

    private static void addSavesNearestNpc(GameTestHelper h) {
        var near = NpcCombatGameTests.npc(h, 2, 0);
        near.display.setName("GtAddA");
        near.stats.melee.setStrength(5);
        var far = NpcCombatGameTests.npc(h, 9, 0);
        far.display.setName("GtAddA");
        far.stats.melee.setStrength(9);
        try {
            var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone add GtAddA 1");
            h.assertValueEqual(1, run.result(), "result: " + run.error());
            h.assertTrue(run.messages().contains("Saved \"GtAddA\" to tab 1"), "reply: " + run.messages());
            var file = store(h).read(1, "GtAddA");
            h.assertFalse(file.legacy(), "native file");
            h.assertFalse(file.data().contains("Pos"), "no Pos");
            h.assertFalse(file.data().contains("UUID"), "no UUID");
            var npc = create(h, file.entityData(h.getLevel().registryAccess()));
            h.assertValueEqual(5, npc.stats.melee.getStrength(), "the nearest NPC was saved");
        } catch (CloneStore.ReadException e) {
            throw new AssertionError(e);
        } finally {
            cleanup(h, 1, "GtAddA");
            near.discard();
            far.discard();
        }
        h.succeed();
    }

    private static void addWithCloneNameAndList(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 2, 0);
        npc.display.setName("GtAddB");
        try {
            var add = NpcCommandGameTests.run(h, SOURCE, "noppes clone add GtAddB 2 Gt Add Bee");
            h.assertValueEqual(1, add.result(), "add: " + add.error());
            h.assertTrue(add.messages().contains("Saved \"Gt Add Bee\" to tab 2"), "reply: " + add.messages());
            var list = NpcCommandGameTests.run(h, SOURCE, "noppes clone list 2");
            h.assertTrue(list.messages().contains("Gt Add Bee"), "list: " + list.messages());
        } finally {
            cleanup(h, 2, "Gt Add Bee", "GtAddB");
            npc.discard();
        }
        h.succeed();
    }

    private static void listShowsSavedClone(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 2, 0);
        npc.display.setName("GtListA");
        try {
            NpcCommandGameTests.run(h, SOURCE, "noppes clone add GtListA 3");
            var list = NpcCommandGameTests.run(h, SOURCE, "noppes clone list 3");
            h.assertTrue(list.result() >= 1, "result: " + list.error());
            h.assertTrue(list.messages().contains("--- Stored NPCs --- (server side)"), "header: " + list.messages());
            h.assertTrue(list.messages().contains("GtListA"), "name: " + list.messages());
            h.assertTrue(list.messages().contains("------------------------------------"), "footer: " + list.messages());
        } finally {
            cleanup(h, 3, "GtListA");
            npc.discard();
        }
        h.succeed();
    }

    private static void delRemovesAndErrorsWhenMissing(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 2, 0);
        npc.display.setName("GtDelA");
        try {
            NpcCommandGameTests.run(h, SOURCE, "noppes clone add GtDelA 4");
            h.assertTrue(store(h).list(4).contains("GtDelA"), "saved");
            var first = NpcCommandGameTests.run(h, SOURCE, "noppes clone del gtdela 4");
            h.assertValueEqual(1, first.result(), "first: " + first.error());
            h.assertTrue(first.messages().contains("Deleted \"GtDelA\" from tab 4"), "reply: " + first.messages());
            h.assertFalse(store(h).list(4).contains("GtDelA"), "file gone");
            var second = NpcCommandGameTests.run(h, SOURCE, "noppes clone del GtDelA 4");
            h.assertValueEqual("Clone \"GtDelA\" not found in tab 4", second.error(), "second error");
        } finally {
            cleanup(h, 4, "GtDelA");
            npc.discard();
        }
        h.succeed();
    }

    private static void addRejectsEscapingName(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 2, 0);
        npc.display.setName("GtAddC");
        try {
            var root = h.getLevel().getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
            var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone add GtAddC 1 ../../GtAddC");
            h.assertValueEqual("Invalid clone name \"../../GtAddC\"", run.error(), "error");
            h.assertFalse(java.nio.file.Files.exists(root.resolve("customnpcs/GtAddC.json")), "nothing above the tab");
            h.assertFalse(java.nio.file.Files.exists(root.resolve("GtAddC.json")), "nothing above the clones folder");
            h.assertFalse(store(h).list(1).contains("GtAddC"), "nothing in the tab");
        } finally {
            cleanup(h, 1, "GtAddC");
            npc.discard();
        }
        h.succeed();
    }

    private static void addRejectsDeadNpc(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 2, 0);
        npc.display.setName("GtAddD");
        npc.kill(h.getLevel());
        h.runAfterDelay(5, () -> {
            try {
                h.assertTrue(npc.isKilled(), "the NPC counts as dead");
                var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone add GtAddD 1");
                h.assertValueEqual("Cannot save a dead NPC", run.error(), "error");
                h.assertFalse(store(h).list(1).contains("GtAddD"), "nothing saved");
            } finally {
                cleanup(h, 1, "GtAddD");
                npc.discard();
            }
            h.succeed();
        });
    }

    private static void tabOutOfRangeIsAnError(GameTestHelper h) {
        h.assertValueEqual("Integer must not be less than 1: found 0",
                NpcCommandGameTests.run(h, SOURCE, "noppes clone list 0").error(), "list tab 0");
        h.assertValueEqual("Integer must not be more than 9: found 10",
                NpcCommandGameTests.run(h, SOURCE, "noppes clone list 10").error(), "list tab 10");
        h.assertValueEqual("Integer must not be less than 1: found 0",
                NpcCommandGameTests.run(h, SOURCE, "noppes clone del GtNone 0").error(), "del tab 0");
        h.assertValueEqual("Integer must not be more than 9: found 10",
                NpcCommandGameTests.run(h, SOURCE, "noppes clone add GtNone 10").error(), "add tab 10");
        h.succeed();
    }

    private static void cloneNeedsGamemaster(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 2, 0);
        npc.display.setName("GtPermA");
        try {
            var denied = NpcCommandGameTests.run(h, SOURCE, "noppes clone add GtPermA 1",
                    net.minecraft.server.permissions.LevelBasedPermissionSet.ALL);
            h.assertTrue(denied.error() != null, "add is refused at level 0");
            h.assertFalse(store(h).list(1).contains("GtPermA"), "nothing saved");
            var list = NpcCommandGameTests.run(h, SOURCE, "noppes clone list 1",
                    net.minecraft.server.permissions.LevelBasedPermissionSet.ALL);
            h.assertTrue(list.error() != null, "list is refused at level 0");
            var help = NpcCommandGameTests.run(h, SOURCE, "noppes help clone");
            h.assertValueEqual(1, help.result(), "help result");
            for (String line : java.util.List.of("add: Add NPC to clone storage", "del: Remove NPC from clone storage",
                    "list: List NPCs from clone storage", "spawn: Spawn cloned NPC",
                    "grid: Spawn multiple cloned NPCs in a grid")) {
                h.assertTrue(help.messages().contains(line), "help clone lists '" + line + "': " + help.messages());
            }
            var all = NpcCommandGameTests.run(h, SOURCE, "noppes help");
            h.assertTrue(all.messages().contains("clone: Clone operation (server side)"), "clone line: " + all.messages());
        } finally {
            cleanup(h, 1, "GtPermA");
            npc.discard();
        }
        h.succeed();
    }

    private static void cloneNameCompletionsUseUnderscores(GameTestHelper h) {
        try {
            store(h).write(5, "GtSug Bee", new CompoundTag());
            store(h).write(5, "GtSug_Cee Dee", new CompoundTag());
            var gm = net.minecraft.server.permissions.LevelBasedPermissionSet.GAMEMASTER;
            var del = NpcCommandGameTests.complete(h, SOURCE, "noppes clone del GtSug", gm);
            h.assertTrue(del.contains("GtSug_Bee"), "spaces written as underscores: " + del);
            var quoted = NpcCommandGameTests.complete(h, SOURCE, "noppes clone del \"GtSug", gm);
            h.assertTrue(quoted.contains("\"GtSug_Cee Dee\""), "an unspellable name is quoted: " + quoted);
            var tabs = NpcCommandGameTests.complete(h, SOURCE, "noppes clone list ", gm);
            h.assertTrue(tabs.contains("1") && tabs.contains("9"), "tabs offered: " + tabs);
        } catch (CloneStore.InvalidNameException | IOException e) {
            throw new AssertionError(e);
        } finally {
            cleanup(h, 5, "GtSug Bee", "GtSug_Cee Dee");
        }
        h.succeed();
    }
}
