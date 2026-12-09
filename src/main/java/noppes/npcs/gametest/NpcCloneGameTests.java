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

    /** Exit tests that need more than the arena's usual tick budget. */
    static final DeferredRegister<Consumer<GameTestHelper>> LONG =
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
        FUNCTIONS.register("spawn_reproduces_clone", () -> NpcCloneGameTests::spawnReproducesClone);
        FUNCTIONS.register("spawn_with_new_name", () -> NpcCloneGameTests::spawnWithNewName);
        FUNCTIONS.register("spawn_legacy_fixture", () -> NpcCloneGameTests::spawnLegacyFixture);
        FUNCTIONS.register("spawn_malformed_clone_fails_cleanly", () -> NpcCloneGameTests::spawnMalformedCloneFailsCleanly);
        FUNCTIONS.register("grid_spawns_length_by_width", () -> NpcCloneGameTests::gridSpawnsLengthByWidth);
        FUNCTIONS.register("grid_finds_ground_on_steps", () -> NpcCloneGameTests::gridFindsGroundOnSteps);
        FUNCTIONS.register("grid_rejects_33", () -> NpcCloneGameTests::gridRejects33);
        FUNCTIONS.register("spawn_refuses_non_npc_clone", () -> NpcCloneGameTests::spawnRefusesNonNpcClone);
        FUNCTIONS.register("spawn_legacy_model_clone_as_npc", () -> NpcCloneGameTests::spawnLegacyModelCloneAsNpc);
        FUNCTIONS.register("malformed_drop_entry_is_reported", () -> NpcCloneGameTests::malformedDropEntryIsReported);
        LONG.register("exit_clone_round_trip_keeps_npc", () -> NpcCloneGameTests::exitCloneRoundTripKeepsNpc);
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

    // ---- /noppes clone spawn|grid ----

    private static java.util.List<EntityCustomNpc> npcsNamed(GameTestHelper h, String name, double range) {
        return h.getLevel().getEntitiesOfClass(EntityCustomNpc.class,
                net.minecraft.world.phys.AABB.ofSize(h.absoluteVec(SOURCE), range * 2, range * 2, range * 2),
                npc -> npc.display.getName().equals(name));
    }

    private static String absolute(GameTestHelper h, net.minecraft.core.BlockPos rel) {
        var abs = h.absolutePos(rel);
        return abs.getX() + " " + abs.getY() + " " + abs.getZ();
    }

    /** The y an NPC stands at on the arena floor (the arena floor is a barrier layer; CENTER is one block above where NPCs stand). */
    private static int floorY(GameTestHelper h) {
        return h.absolutePos(NpcCombatGameTests.CENTER.below()).getY();
    }

    private static void discardAll(java.util.List<EntityCustomNpc> npcs) {
        npcs.forEach(EntityCustomNpc::discard);
    }

    private static void spawnReproducesClone(GameTestHelper h) {
        var original = NpcCombatGameTests.npc(h, 2, 0);
        original.display.setName("GtSpawnA");
        original.stats.melee.setStrength(6);
        original.advanced.setFactionId(2);
        original.inventory.setWeapon(DataInventory.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        java.util.List<EntityCustomNpc> spawned = java.util.List.of();
        try {
            var add = NpcCommandGameTests.run(h, SOURCE, "noppes clone add GtSpawnA 1");
            h.assertValueEqual(1, add.result(), "add: " + add.error());
            CompoundTag before = comparable(h, original);
            var uuid = original.getUUID();
            original.discard();
            var target = NpcCombatGameTests.CENTER.east(4);
            var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone spawn GtSpawnA 1 " + absolute(h, target));
            h.assertValueEqual(1, run.result(), "spawn: " + run.error());
            h.assertTrue(run.messages().contains("Spawned \"GtSpawnA\""), "reply: " + run.messages());
            spawned = npcsNamed(h, "GtSpawnA", 8);
            h.assertValueEqual(1, spawned.size(), "one NPC");
            var npc = spawned.get(0);
            var abs = h.absolutePos(target);
            h.assertValueEqual(abs.getX() + 0.5, npc.getX(), "x");
            h.assertValueEqual((double) abs.getY(), npc.getY(), "y");
            h.assertValueEqual(abs.getZ() + 0.5, npc.getZ(), "z");
            h.assertValueEqual(0f, npc.getYRot(), "yaw");
            h.assertValueEqual(6, npc.stats.melee.getStrength(), "strength");
            h.assertValueEqual(2, npc.advanced.getFactionId(), "faction");
            h.assertValueEqual(Items.IRON_SWORD, npc.inventory.getWeapon(DataInventory.MAIN_HAND).getItem(), "sword");
            h.assertFalse(uuid.equals(npc.getUUID()), "fresh UUID");
            h.assertValueEqual(abs, npc.ai.getStartPos(), "start pos");
            h.assertValueEqual(h.getLevel().dimension().identifier().toString(), npc.getHomeDimension(), "home dimension");
            CompoundTag after = comparable(h, npc);
            h.assertTrue(before.equals(after), "the copy saves as the original did; differing keys: " + diff(before, after));
        } finally {
            cleanup(h, 1, "GtSpawnA");
            original.discard();
            discardAll(spawned);
        }
        h.succeed();
    }

    /**
     * Keys of a saved NPC that may differ between an NPC and its fresh copy without the clone losing anything: they
     * depend on the tick or the moment of saving, not on what the clone holds.
     */
    private static final java.util.List<String> MAY_DIFFER = java.util.List.of(
            "OnGround",       // the copy is saved the tick it is added, before it touches the floor
            "HurtByTimestamp" // tick-based
    );

    /** The NPC as {@code clone add} saves it, cleaned, without the keys in {@link #MAY_DIFFER}. */
    private static CompoundTag comparable(GameTestHelper h, EntityCustomNpc npc) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, h.getLevel().registryAccess());
        npc.saveWithoutId(out);
        CompoundTag tag = out.buildResult();
        CloneStore.cleanTags(tag);
        MAY_DIFFER.forEach(tag::remove);
        return tag;
    }

    /** The top-level keys whose values differ between {@code a} and {@code b}, with both values. */
    private static String diff(CompoundTag a, CompoundTag b) {
        var keys = new java.util.TreeSet<>(a.keySet());
        keys.addAll(b.keySet());
        StringBuilder out = new StringBuilder();
        for (String key : keys) {
            if (!java.util.Objects.equals(a.get(key), b.get(key))) {
                out.append(key).append(": ").append(a.get(key)).append(" -> ").append(b.get(key)).append("; ");
            }
        }
        return out.toString();
    }

    private static void spawnWithNewName(GameTestHelper h) {
        var original = NpcCombatGameTests.npc(h, 2, 0);
        original.display.setName("GtSpawnB");
        java.util.List<EntityCustomNpc> spawned = java.util.List.of();
        try {
            NpcCommandGameTests.run(h, SOURCE, "noppes clone add GtSpawnB 1");
            original.discard();
            var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone spawn GtSpawnB 1 ~ ~ ~ GtSpawnB%New");
            h.assertValueEqual(1, run.result(), "spawn: " + run.error());
            h.assertTrue(run.messages().contains("Spawned \"GtSpawnB New\""), "reply: " + run.messages());
            spawned = npcsNamed(h, "GtSpawnB New", 8);
            h.assertValueEqual(1, spawned.size(), "renamed NPC");
        } finally {
            cleanup(h, 1, "GtSpawnB");
            original.discard();
            discardAll(spawned);
        }
        h.succeed();
    }

    private static void spawnLegacyFixture(GameTestHelper h) {
        java.util.List<EntityCustomNpc> spawned = java.util.List.of();
        try {
            byte[] bytes;
            try (InputStream in = NpcCloneGameTests.class.getResourceAsStream(LEGACY_FIXTURE)) {
                bytes = in.readAllBytes();
            }
            var root = h.getLevel().getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                    .resolve("customnpcs/clones/9");
            java.nio.file.Files.createDirectories(root);
            java.nio.file.Files.write(root.resolve("GtLegacy.json"), bytes);
            var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone spawn GtLegacy 9");
            h.assertValueEqual(1, run.result(), "spawn: " + run.error());
            spawned = npcsNamed(h, "Legacy Guard", 8);
            h.assertValueEqual(1, spawned.size(), "legacy NPC");
            h.assertValueEqual(2, spawned.get(0).advanced.getFactionId(), "faction");
            h.assertValueEqual(Items.IRON_SWORD, spawned.get(0).inventory.getWeapon(DataInventory.MAIN_HAND).getItem(), "sword");
            h.assertTrue(java.util.Arrays.equals(bytes, java.nio.file.Files.readAllBytes(root.resolve("GtLegacy.json"))),
                    "fixture file unchanged");
        } catch (IOException e) {
            throw new AssertionError(e);
        } finally {
            cleanup(h, 9, "GtLegacy");
            discardAll(spawned);
        }
        h.succeed();
    }

    private static void spawnMalformedCloneFailsCleanly(GameTestHelper h) {
        try {
            var dir = h.getLevel().getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                    .resolve("customnpcs/clones/8");
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Files.writeString(dir.resolve("GtBad.json"), "{ \"id\": \"customnpcs:customnpc\", ");
            var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone spawn GtBad 8");
            h.assertValueEqual("Clone \"GtBad\" could not be read", run.error(), "error");
            h.assertTrue(h.getLevel().getEntitiesOfClass(EntityCustomNpc.class,
                    net.minecraft.world.phys.AABB.ofSize(h.absoluteVec(SOURCE), 16, 16, 16)).isEmpty(), "no NPC spawned");
            var grid = NpcCommandGameTests.run(h, SOURCE, "noppes clone grid GtBad 8 2 2");
            h.assertValueEqual("Clone \"GtBad\" could not be read", grid.error(), "grid error");
        } catch (IOException e) {
            throw new AssertionError(e);
        } finally {
            cleanup(h, 8, "GtBad");
        }
        h.succeed();
    }

    private static EntityCustomNpc savedNpc(GameTestHelper h, String name, int tab) {
        var npc = NpcCombatGameTests.npc(h, 2, 0);
        npc.display.setName(name);
        var add = NpcCommandGameTests.run(h, SOURCE, "noppes clone add " + name + " " + tab);
        h.assertValueEqual(1, add.result(), "add: " + add.error());
        npc.discard();
        return npc;
    }

    private static void gridSpawnsLengthByWidth(GameTestHelper h) {
        var original = savedNpc(h, "GtGridA", 1);
        java.util.List<EntityCustomNpc> spawned = java.util.List.of();
        try {
            var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone grid GtGridA 1 3 2");
            h.assertValueEqual(6, run.result(), "grid: " + run.error());
            h.assertTrue(run.messages().contains("Spawned 6 copies of \"GtGridA\""), "reply: " + run.messages());
            spawned = npcsNamed(h, "GtGridA", 6);
            h.assertValueEqual(6, spawned.size(), "six copies");
            var blocks = new java.util.HashSet<net.minecraft.core.BlockPos>();
            for (var npc : spawned) {
                blocks.add(npc.blockPosition());
                h.assertValueEqual((double) floorY(h), npc.getY(), "feet on the floor");
            }
            h.assertValueEqual(6, blocks.size(), "distinct blocks");
        } finally {
            cleanup(h, 1, "GtGridA");
            original.discard();
            discardAll(spawned);
        }
        h.succeed();
    }

    private static void gridFindsGroundOnSteps(GameTestHelper h) {
        var original = savedNpc(h, "GtGridS", 1);
        java.util.List<EntityCustomNpc> spawned = java.util.List.of();
        try {
            h.setBlock(NpcCombatGameTests.CENTER.east(1).below(), net.minecraft.world.level.block.Blocks.STONE);
            var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone grid GtGridS 1 3 1");
            h.assertValueEqual(3, run.result(), "grid: " + run.error());
            spawned = npcsNamed(h, "GtGridS", 6);
            h.assertValueEqual(3, spawned.size(), "three copies");
            int floor = floorY(h);
            for (var npc : spawned) {
                boolean onStep = npc.blockPosition().getX() == h.absolutePos(NpcCombatGameTests.CENTER.east(1)).getX();
                h.assertValueEqual((double) (onStep ? floor + 1 : floor), npc.getY(), "feet height at x " + npc.getX());
            }
        } finally {
            cleanup(h, 1, "GtGridS");
            original.discard();
            discardAll(spawned);
        }
        h.succeed();
    }

    private static void gridRejects33(GameTestHelper h) {
        var original = savedNpc(h, "GtGrid33", 1);
        try {
            var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone grid GtGrid33 1 33 1");
            h.assertValueEqual("Integer must not be more than 32: found 33", run.error(), "error");
            h.assertTrue(npcsNamed(h, "GtGrid33", 40).isEmpty(), "nothing spawned");
            var zero = NpcCommandGameTests.run(h, SOURCE, "noppes clone grid GtGrid33 1 1 0");
            h.assertValueEqual("Integer must not be less than 1: found 0", zero.error(), "zero width");
        } finally {
            cleanup(h, 1, "GtGrid33");
            original.discard();
        }
        h.succeed();
    }

    private static java.nio.file.Path writeLegacyClone(GameTestHelper h, int tab, String name, String text)
            throws IOException {
        var dir = h.getLevel().getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("customnpcs/clones/" + tab);
        java.nio.file.Files.createDirectories(dir);
        var file = dir.resolve(name + ".json");
        java.nio.file.Files.writeString(file, text);
        return file;
    }

    /** A 1.12.2 clone of a vanilla zombie (1.12.2 {@code storeAsClone} took any entity) is refused, not spawned. */
    private static void spawnRefusesNonNpcClone(GameTestHelper h) {
        try {
            writeLegacyClone(h, 7, "GtZombie", "{\n\t\"id\": \"minecraft:zombie\",\n\t\"Health\": 20.0f\n}");
            var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone spawn GtZombie 7");
            h.assertValueEqual("Clone \"GtZombie\" is not a CustomNPCs NPC (minecraft:zombie)", run.error(), "spawn error");
            var grid = NpcCommandGameTests.run(h, SOURCE, "noppes clone grid GtZombie 7 2 2");
            h.assertValueEqual("Clone \"GtZombie\" is not a CustomNPCs NPC (minecraft:zombie)", grid.error(), "grid error");
            var near = h.getLevel().getEntities((net.minecraft.world.entity.Entity) null,
                    net.minecraft.world.phys.AABB.ofSize(h.absoluteVec(SOURCE), 16, 16, 16),
                    e -> !(e instanceof net.minecraft.world.entity.player.Player));
            h.assertTrue(near.isEmpty(), "nothing spawned within 8 blocks: " + near);
        } catch (IOException e) {
            throw new AssertionError(e);
        } finally {
            cleanup(h, 7, "GtZombie");
        }
        h.succeed();
    }

    /** A 1.12.2 clone of a CustomNPCs model entity ({@code npcvillager}) spawns as the custom NPC. */
    private static void spawnLegacyModelCloneAsNpc(GameTestHelper h) {
        java.util.List<EntityCustomNpc> spawned = java.util.List.of();
        try {
            writeLegacyClone(h, 7, "GtModelV", "{\n\t\"id\": \"customnpcs.npcvillager\",\n\t\"Name\": \"GtModelV\"\n}");
            var run = NpcCommandGameTests.run(h, SOURCE, "noppes clone spawn GtModelV 7");
            h.assertValueEqual(1, run.result(), "spawn: " + run.error());
            spawned = npcsNamed(h, "GtModelV", 8);
            h.assertValueEqual(1, spawned.size(), "one NPC");
        } catch (IOException e) {
            throw new AssertionError(e);
        } finally {
            cleanup(h, 7, "GtModelV");
            discardAll(spawned);
        }
        h.succeed();
    }

    /** NpcInv entries whose Item is not an item compound are removed and reported, not removed silently. */
    private static void malformedDropEntryIsReported(GameTestHelper h) {
        CompoundTag legacy = new CompoundTag();
        net.minecraft.nbt.ListTag drops = new net.minecraft.nbt.ListTag();
        CompoundTag notCompound = new CompoundTag();
        notCompound.putString("Item", "minecraft:stone");
        drops.add(notCompound);
        CompoundTag noId = new CompoundTag();
        CompoundTag idless = new CompoundTag();
        idless.putByte("Count", (byte) 1);
        noId.put("Item", idless);
        drops.add(noId);
        CompoundTag air = new CompoundTag();
        CompoundTag airItem = new CompoundTag();
        airItem.putString("id", "minecraft:air");
        airItem.putByte("Count", (byte) 0);
        air.put("Item", airItem);
        drops.add(air);
        legacy.put("NpcInv", drops);
        var result = LegacyCloneUpgrader.upgrade(legacy, h.getLevel().registryAccess());
        h.assertTrue(result.dropped().contains("malformed NpcInv entry 0"), "entry 0 reported: " + result.dropped());
        h.assertTrue(result.dropped().contains("malformed NpcInv entry 1"), "entry 1 reported: " + result.dropped());
        h.assertValueEqual(2, result.dropped().size(), "the empty 1.12.2 stack is not reported: " + result.dropped());
        h.assertValueEqual(0, result.tag().getListOrEmpty("NpcInv").size(), "all three removed");
        h.succeed();
    }

    // ---- exit test ----

    /**
     * An NPC set up by 2d-1 commands and /data merge, saved with clone add and spawned elsewhere with clone spawn:
     * the copy keeps its home at the spawn block, fights a survival player, then wanders off its spot.
     */
    private static void exitCloneRoundTripKeepsNpc(GameTestHelper h) {
        var original = noppes.npcs.entity.NpcSpawner.spawnAt(h.getLevel(), h.absolutePos(CENTER).below(), 0f);
        Vec3 at = h.relativeVec(original.position());
        h.assertValueEqual(1, NpcCommandGameTests.run(h, at, "noppes npc " + original.display.getName().replace(' ', '_')
                + " name GtExit").result(), "rename");
        h.assertValueEqual(1, NpcCommandGameTests.run(h, at, "noppes npc GtExit home ~ ~ ~").result(), "home");
        var merge = NpcCommandGameTests.run(h, at, "data merge entity " + original.getStringUUID()
                + " {MovingState:1,WalkingRange:5,MovingPause:0b,FactionID:2,ChanceBlockDamage:0f}");
        h.assertTrue(merge.error() == null, "data merge: " + merge.error());
        original.inventory.setWeapon(DataInventory.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        java.util.List<EntityCustomNpc> spawned = java.util.List.of();
        TestPlayer player = null;
        try {
            var add = NpcCommandGameTests.run(h, at, "noppes clone add GtExit 1");
            h.assertValueEqual(1, add.result(), "add: " + add.error());
            original.discard();
            var target = NpcCombatGameTests.CENTER.east(8);
            var spawn = NpcCommandGameTests.run(h, at, "noppes clone spawn GtExit 1 " + absolute(h, target));
            h.assertValueEqual(1, spawn.result(), "spawn: " + spawn.error());
            cleanup(h, 1, "GtExit");
            spawned = npcsNamed(h, "GtExit", 12);
            h.assertValueEqual(1, spawned.size(), "one copy");
            var copy = spawned.get(0);
            var home = h.absolutePos(target);
            h.assertValueEqual(home, copy.ai.getStartPos(), "the copy's home is the spawn block");
            h.assertValueEqual(1, copy.ai.getMovingType(), "MovingState");
            h.assertValueEqual(2, copy.advanced.getFactionId(), "faction");
            h.assertValueEqual(Items.IRON_SWORD, copy.inventory.getWeapon(DataInventory.MAIN_HAND).getItem(), "sword");
            player = TestPlayer.spawn(h, net.minecraft.world.level.GameType.SURVIVAL,
                    h.relativeVec(copy.position()).add(4, 0, 0));
            final var fighter = player;
            final var wanderer = copy;
            long[] fought = {-1};
            Vec3[] from = new Vec3[1];
            h.onEachTick(() -> {
                long tick = h.getTick();
                if (fought[0] < 0) {
                    if (tick > 200 && fighter.hits.isEmpty()) {
                        fighter.discard();
                        wanderer.discard();
                        h.fail("the copy did not hurt the survival player within 200 ticks");
                    }
                    if (!fighter.hits.isEmpty()) {
                        fought[0] = tick;
                        fighter.discard();
                        wanderer.setTarget(null);
                        from[0] = wanderer.position();
                    }
                    return;
                }
                if (tick > fought[0] && wanderer.position().distanceTo(from[0]) > 1.5) {
                    wanderer.discard();
                    h.succeed();
                } else if (tick > fought[0] + 600) {
                    fighter.discard();
                    wanderer.discard();
                    h.fail("the copy did not wander within 600 ticks");
                }
            });
        } catch (RuntimeException | Error e) {
            cleanup(h, 1, "GtExit");
            original.discard();
            discardAll(spawned);
            if (player != null) {
                player.discard();
            }
            throw e;
        }
    }
}
