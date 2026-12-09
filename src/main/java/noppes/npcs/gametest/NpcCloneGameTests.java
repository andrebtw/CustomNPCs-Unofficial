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
}
