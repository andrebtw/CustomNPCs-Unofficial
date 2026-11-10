package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;
import static noppes.npcs.gametest.NpcCombatGameTests.npc;
import static noppes.npcs.gametest.NpcCombatGameTests.offset;

import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.registry.NpcEntities;

/** Movement GameTests (stage 2c), in the combat arena. */
public final class NpcMovementGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        FUNCTIONS.register("home_point_is_start_block_centre", () -> NpcMovementGameTests::homePointIsStartBlockCentre);
        FUNCTIONS.register("home_point_follows_offsets", () -> NpcMovementGameTests::homePointFollowsOffsets);
        FUNCTIONS.register("home_y_is_top_of_slab", () -> NpcMovementGameTests::homeYIsTopOfSlab);
        FUNCTIONS.register("home_y_scans_down_to_ground", () -> NpcMovementGameTests::homeYScansDownToGround);
        FUNCTIONS.register("home_dimension_round_trip", () -> NpcMovementGameTests::homeDimensionRoundTrip);
        FUNCTIONS.register("unknown_home_dimension_never_teleports", () -> NpcMovementGameTests::unknownHomeDimensionNeverTeleports);
        FUNCTIONS.register("reset_takes_npc_home_across_dimensions", () -> NpcMovementGameTests::resetTakesNpcHomeAcrossDimensions);
        FUNCTIONS.register("reset_uses_home_point_offsets", () -> NpcMovementGameTests::resetUsesHomePointOffsets);
        FUNCTIONS.register("navigation_reaches_nav_range", () -> NpcMovementGameTests::navigationReachesNavRange);
    }

    private NpcMovementGameTests() {}

    /**
     * The absolute home point of an NPC started at {@code rel} (y 1) with offsets (x, z). The arena floor's top
     * is at y 0, so NPCs spawned at y 1 drop one block and their home is on the floor.
     */
    static Vec3 expectedHome(GameTestHelper h, BlockPos rel, double offX, double offZ) {
        BlockPos abs = h.absolutePos(rel);
        return new Vec3(abs.getX() + offX / 10.0d, abs.getY() - 1, abs.getZ() + offZ / 10.0d);
    }

    static void assertNear(GameTestHelper h, Vec3 expected, Vec3 actual, double eps, String what) {
        h.assertTrue(expected.distanceTo(actual) <= eps, what + ": expected " + expected + " got " + actual);
    }

    static CompoundTag startAt(BlockPos absolute) {
        var tag = new CompoundTag();
        tag.putIntArray("StartPosNew", new int[] {absolute.getX(), absolute.getY(), absolute.getZ()});
        return tag;
    }

    private static void homePointIsStartBlockCentre(GameTestHelper h) {
        var npc = npc(h);
        h.runAfterDelay(10, () -> { // landed after the one-block drop
            assertNear(h, expectedHome(h, CENTER, 5, 5), npc.getHomePoint(), 1e-6, "home");
            h.assertTrue(npc.isVeryNearAssignedPlace(), "stands on its home point: " + npc.position());
            h.succeed();
        });
    }

    private static void homePointFollowsOffsets(GameTestHelper h) {
        var npc = npc(h);
        npc.ai.setBodyOffsetX(0f);
        npc.ai.setBodyOffsetZ(9f);
        assertNear(h, expectedHome(h, CENTER, 0, 9), npc.getHomePoint(), 1e-5, "home with offsets");
        h.succeed();
    }

    private static void homeYIsTopOfSlab(GameTestHelper h) {
        h.setBlock(CENTER, Blocks.STONE_SLAB.defaultBlockState());
        var npc = npc(h);
        h.assertValueEqual(h.absolutePos(CENTER), npc.ai.getStartPos(), "start block");
        h.assertTrue(Math.abs(npc.getStartYPos() - (h.absolutePos(CENTER).getY() + 0.5d)) < 1e-6,
                "home Y on the slab top: " + npc.getStartYPos());
        h.succeed();
    }

    private static void homeYScansDownToGround(GameTestHelper h) {
        var npc = NpcGameTests.loadNpc(h, startAt(h.absolutePos(CENTER.above(3))));
        npc.setPos(h.absoluteVec(offset(0, 0)));
        h.getLevel().addFreshEntity(npc);
        h.assertTrue(Math.abs(npc.getStartYPos() - (h.absolutePos(CENTER).getY() - 1)) < 1e-6,
                "home Y on the floor below the start block: " + npc.getStartYPos());
        h.succeed();
    }

    private static void homeDimensionRoundTrip(GameTestHelper h) {
        var npc = npc(h);
        CompoundTag saved = NpcGameTests.saveNpc(h, npc);
        h.assertValueEqual("minecraft:overworld", saved.getStringOr("HomeDimension", ""), "string key");
        h.assertValueEqual(0, saved.getIntOr("HomeDimensionId", 99), "legacy int key");

        var legacy = new CompoundTag();
        legacy.putInt("HomeDimensionId", -1);
        h.assertValueEqual("minecraft:the_nether", NpcGameTests.loadNpc(h, legacy).getHomeDimension(), "legacy int");

        var both = new CompoundTag();
        both.putInt("HomeDimensionId", -1);
        both.putString("HomeDimension", "minecraft:the_end");
        h.assertValueEqual("minecraft:the_end", NpcGameTests.loadNpc(h, both).getHomeDimension(), "string wins");

        var modded = new CompoundTag();
        modded.putString("HomeDimension", "mymod:moon");
        var moon = NpcGameTests.loadNpc(h, modded);
        h.assertValueEqual("mymod:moon", moon.getHomeDimension(), "modded id kept");
        CompoundTag moonSaved = NpcGameTests.saveNpc(h, moon);
        h.assertValueEqual("mymod:moon", moonSaved.getStringOr("HomeDimension", ""), "modded id saved");
        h.assertFalse(moonSaved.contains("HomeDimensionId"), "no legacy int for a modded dimension");

        var unknownInt = new CompoundTag();
        unknownInt.putInt("HomeDimensionId", 7);
        var none = NpcGameTests.loadNpc(h, unknownInt);
        none.setPos(h.absoluteVec(offset(3, 3)));
        h.getLevel().addFreshEntity(none);
        h.assertValueEqual("minecraft:overworld", none.getHomeDimension(), "unknown int takes the current dimension");
        h.succeed();
    }

    private static void unknownHomeDimensionNeverTeleports(GameTestHelper h) {
        var tag = startAt(h.absolutePos(CENTER));
        tag.putString("HomeDimension", "mymod:moon");
        var npc = NpcGameTests.loadNpc(h, tag);
        npc.setPos(h.absoluteVec(offset(3, 0)));
        h.getLevel().addFreshEntity(npc);
        h.assertTrue(npc.isInHomeDimension(), "a missing home level counts as home");
        npc.reset();
        h.assertFalse(npc.isRemoved(), "still the same NPC");
        h.assertTrue(npc.level() == h.getLevel(), "same level");
        assertNear(h, expectedHome(h, CENTER, 5, 5), npc.position(), 1e-6, "reset to the home point");
        h.succeed();
    }

    private static void resetTakesNpcHomeAcrossDimensions(GameTestHelper h) {
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "the GameTest server has a nether");
        var tag = startAt(h.absolutePos(CENTER));
        tag.putString("HomeDimension", "minecraft:overworld");
        var npc = (EntityCustomNpc) EntityType.create(NpcEntities.CUSTOM_NPC.get(), NpcGameTests.input(h, tag), nether,
                EntitySpawnReason.LOAD).orElseThrow();
        BlockPos abs = h.absolutePos(CENTER);
        npc.setPos(abs.getX() + 0.5d, 130.0d, abs.getZ() + 0.5d);
        nether.addFreshEntity(npc);
        UUID id = npc.getUUID();
        h.assertFalse(npc.isInHomeDimension(), "precondition: away from home");
        npc.reset();
        h.assertTrue(npc.isRemoved(), "the nether copy is gone");
        h.assertTrue(nether.getEntity(id) == null, "nothing left in the nether");
        var home = h.getLevel().getEntity(id);
        h.assertTrue(home instanceof EntityCustomNpc, "the NPC is back in its home level");
        assertNear(h, expectedHome(h, CENTER, 5, 5), home.position(), 0.01, "at its home point");
        home.discard();
        h.succeed();
    }

    private static void resetUsesHomePointOffsets(GameTestHelper h) {
        var npc = npc(h);
        npc.ai.setBodyOffsetX(2f);
        npc.setPos(h.absoluteVec(offset(3, 2)));
        npc.reset();
        assertNear(h, expectedHome(h, CENTER, 2, 5), npc.position(), 1e-6, "reset to the offset home point");
        h.succeed();
    }

    private static void navigationReachesNavRange(GameTestHelper h) {
        var npc = npc(h, -14, 0);
        npc.stats.setAggroRange(8);
        h.runAfterDelay(10, () -> { // landed: ground navigation only paths from the ground
            Vec3 goal = h.absoluteVec(offset(14, 0));
            Path path = npc.getNavigation().createPath(goal.x, goal.y, goal.z, 0);
            h.assertTrue(path != null && path.canReach(), "a 28-block path with AggroRange 8: " + path);
            h.succeed();
        });
    }
}
