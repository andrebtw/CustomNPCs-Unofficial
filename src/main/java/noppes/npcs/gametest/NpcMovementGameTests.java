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
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import noppes.npcs.ai.target.NpcLookGoal;
import noppes.npcs.ai.target.NpcWatchClosestGoal;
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
        FUNCTIONS.register("idle_npc_is_not_shoved", () -> NpcMovementGameTests::idleNpcIsNotShoved);
        FUNCTIONS.register("walking_npcs_shove_each_other", () -> NpcMovementGameTests::walkingNpcsShoveEachOther);
        FUNCTIONS.register("can_be_collide_false_neither_pushes_nor_is_pushed", () -> NpcMovementGameTests::canBeCollideFalseNeitherPushesNorIsPushed);
        FUNCTIONS.register("idle_npc_refuses_jumps", () -> NpcMovementGameTests::idleNpcRefusesJumps);
        FUNCTIONS.register("walking_npc_jumps", () -> NpcMovementGameTests::walkingNpcJumps);
        FUNCTIONS.register("idle_npc_is_still_knocked_back", () -> NpcMovementGameTests::idleNpcIsStillKnockedBack);
        FUNCTIONS.register("standing_manual_holds_orientation", () -> NpcMovementGameTests::standingManualHoldsOrientation);
        FUNCTIONS.register("standing_stalking_faces_closest_player", () -> NpcMovementGameTests::standingStalkingFacesClosestPlayer);
        FUNCTIONS.register("standing_head_turns_within_arc", () -> NpcMovementGameTests::standingHeadTurnsWithinArc);
        FUNCTIONS.register("standing_eye_tracks_player_body_held", () -> NpcMovementGameTests::standingEyeTracksPlayerBodyHeld);
        FUNCTIONS.register("standing_body_random_look_turns_head", () -> NpcMovementGameTests::standingBodyRandomLookTurnsHead);
        FUNCTIONS.register("watch_closest_picks_nearby_entity", () -> NpcMovementGameTests::watchClosestPicksNearbyEntity);
        FUNCTIONS.register("orientation_applied_on_load", () -> NpcMovementGameTests::orientationAppliedOnLoad);
        FUNCTIONS.register("default_npc_has_no_vanilla_look_goals", () -> NpcMovementGameTests::defaultNpcHasNoVanillaLookGoals);
        FUNCTIONS.register("switching_standing_state_releases_body", () -> NpcMovementGameTests::switchingStandingStateReleasesBody);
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

    /** An NPC at {@code offset(dx, dz)} that stays where it is put: no return home. */
    static EntityCustomNpc standing(GameTestHelper h, double dx, double dz) {
        var npc = npc(h, dx, dz);
        npc.ai.setReturnToStart(false);
        return npc;
    }

    static EntityCustomNpc walker(GameTestHelper h, double dx, double dz) {
        var npc = standing(h, dx, dz);
        npc.ai.setMovingType(1);
        return npc;
    }

    /** Horizontal distance moved since {@code from}. */
    static double moved(EntityCustomNpc npc, Vec3 from) {
        return npc.position().subtract(from).horizontalDistance();
    }

    private static void idleNpcIsNotShoved(GameTestHelper h) {
        var idle = standing(h, 0, 0);
        var walker = walker(h, 0.3, 0);
        Vec3 idleStart = idle.position();
        Vec3 walkerStart = walker.position();
        h.runAfterDelay(20, () -> {
            h.assertTrue(moved(walker, walkerStart) > 0.1, "precondition: they collided and the walker moved");
            h.assertTrue(moved(idle, idleStart) < 0.02, "the idle NPC was not shoved: " + moved(idle, idleStart));
            h.succeed();
        });
    }

    private static void walkingNpcsShoveEachOther(GameTestHelper h) {
        var a = walker(h, 0, 0);
        var b = walker(h, 0.3, 0);
        Vec3 aStart = a.position();
        Vec3 bStart = b.position();
        h.runAfterDelay(20, () -> {
            h.assertTrue(moved(a, aStart) > 0.1 && moved(b, bStart) > 0.1,
                    "both walkers were pushed: " + moved(a, aStart) + ", " + moved(b, bStart));
            h.succeed();
        });
    }

    private static void canBeCollideFalseNeitherPushesNorIsPushed(GameTestHelper h) {
        var ghost = walker(h, 0, 0);
        ghost.ai.setCanBeCollide(false);
        var other = walker(h, 0.3, 0);
        Vec3 ghostStart = ghost.position();
        Vec3 otherStart = other.position();
        h.runAfterDelay(20, () -> {
            h.assertTrue(moved(ghost, ghostStart) < 0.02, "CanBeCollide false is not pushed: " + moved(ghost, ghostStart));
            h.assertTrue(moved(other, otherStart) < 0.02, "and pushes nobody: " + moved(other, otherStart));
            h.succeed();
        });
    }

    /** Asks {@code npc} to jump every tick; returns the highest feet Y above the floor seen after tick 10. */
    static double[] jumpEveryTick(GameTestHelper h, EntityCustomNpc npc) {
        double floor = h.absolutePos(CENTER).getY() - 1;
        double[] highest = {0};
        int[] tick = {0};
        h.onEachTick(() -> {
            npc.getJumpControl().jump();
            if (++tick[0] > 10) {
                highest[0] = Math.max(highest[0], npc.getY() - floor);
            }
        });
        return highest;
    }

    private static void idleNpcRefusesJumps(GameTestHelper h) {
        var npc = standing(h, 0, 0);
        double[] highest = jumpEveryTick(h, npc);
        h.runAfterDelay(40, () -> {
            h.assertTrue(highest[0] < 0.05, "an idle NPC on land never jumps: " + highest[0]);
            h.succeed();
        });
    }

    private static void walkingNpcJumps(GameTestHelper h) {
        var npc = walker(h, 0, 0);
        double[] highest = jumpEveryTick(h, npc);
        h.runAfterDelay(40, () -> {
            h.assertTrue(highest[0] > 0.3, "a walking NPC jumps: " + highest[0]);
            h.succeed();
        });
    }

    private static void idleNpcIsStillKnockedBack(GameTestHelper h) {
        var npc = standing(h, 0, 0);
        h.runAfterDelay(10, () -> {
            Vec3 start = npc.position();
            npc.knockback(1.0d, 1.0d, 0.0d);
            h.runAfterDelay(5, () -> {
                h.assertTrue(moved(npc, start) > 0.3, "knockback still moves an idle NPC: " + moved(npc, start));
                h.succeed();
            });
        });
    }

    static float angleBetween(float a, float b) {
        return Math.abs(Mth.wrapDegrees(a - b));
    }

    static EntityCustomNpc standingType(GameTestHelper h, int type, int orientation) {
        var npc = standing(h, 0, 0);
        npc.ai.setStandingType(type);
        npc.ai.setOrientation(orientation);
        return npc;
    }

    private static void standingManualHoldsOrientation(GameTestHelper h) {
        var npc = standingType(h, 1, 90);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(0, -3));
        h.runAfterDelay(20, () -> {
            h.assertTrue(angleBetween(npc.yHeadRot, 90) < 1 && angleBetween(npc.getYRot(), 90) < 1
                    && angleBetween(npc.yBodyRot, 90) < 1,
                    "head/yaw/body at 90: " + npc.yHeadRot + "/" + npc.getYRot() + "/" + npc.yBodyRot);
            h.assertValueEqual(90f, npc.getFixedBodyYaw(), "fixed body yaw synced");
            player.discard();
            h.succeed();
        });
    }

    private static void standingStalkingFacesClosestPlayer(GameTestHelper h) {
        var npc = standingType(h, 2, 0);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(5, 0));
        h.runAfterDelay(20, () -> {
            h.assertTrue(angleBetween(npc.yHeadRot, -90) < 10, "faces the player (east): " + npc.yHeadRot);
            player.discard();
            h.succeed();
        });
    }

    private static void standingHeadTurnsWithinArc(GameTestHelper h) {
        var npc = standingType(h, 3, 0);
        int[] tick = {0};
        float[] worst = {0};
        float[] worstBody = {0};
        h.onEachTick(() -> {
            if (++tick[0] > 40) {
                worst[0] = Math.max(worst[0], angleBetween(npc.yHeadRot, 0));
                worstBody[0] = Math.max(worstBody[0], angleBetween(npc.yBodyRot, 0));
            }
        });
        h.runAfterDelay(240, () -> {
            h.assertTrue(worst[0] <= 55, "head stays within 54 degrees of the orientation: " + worst[0]);
            h.assertTrue(worstBody[0] < 1, "body held at the orientation: " + worstBody[0]);
            h.succeed();
        });
    }

    private static void standingEyeTracksPlayerBodyHeld(GameTestHelper h) {
        var npc = standingType(h, 4, 180);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(5, 0));
        h.runAfterDelay(30, () -> {
            h.assertTrue(angleBetween(npc.yHeadRot, -90) < 10, "head follows the player (east): " + npc.yHeadRot);
            h.assertTrue(angleBetween(npc.yBodyRot, 180) < 1, "body held at 180: " + npc.yBodyRot);
            player.discard();
            h.succeed();
        });
    }

    private static void standingBodyRandomLookTurnsHead(GameTestHelper h) {
        var npc = standingType(h, 0, 0);
        h.runAfterDelay(10, () -> {
            h.assertTrue(npc.lookGoal != null, "precondition: the NPC has its look goal");
            npc.goalSelector.removeGoal(npc.lookGoal);
            npc.getRandom().setSeed(1L);
            npc.goalSelector.addGoal(4, new NpcLookGoal(npc, 1.0f)); // always starts
            float start = npc.yHeadRot;
            h.runAfterDelay(10, () -> {
                h.assertTrue(angleBetween(npc.yHeadRot, start) > 5, "the head turned: " + start + " -> " + npc.yHeadRot);
                h.succeed();
            });
        });
    }

    private static void watchClosestPicksNearbyEntity(GameTestHelper h) {
        var npc = standingType(h, 0, 0);
        var manual = standing(h, 0, 6);
        manual.ai.setStandingType(1);
        var pig = h.spawn(EntityType.PIG, CENTER.east(3));
        pig.setNoAi(true);
        h.runAfterDelay(10, () -> {
            h.assertTrue(new NpcWatchClosestGoal(npc, 5f, 1f).canUse(), "watches the pig 3 blocks away");
            h.assertFalse(new NpcWatchClosestGoal(manual, 5f, 1f).canUse(), "StandingState 1 never watches");
            pig.teleportTo(pig.getX() + 4, pig.getY(), pig.getZ());
            h.assertFalse(new NpcWatchClosestGoal(npc, 5f, 1f).canUse(), "not at 7 blocks");
            h.succeed();
        });
    }

    private static void orientationAppliedOnLoad(GameTestHelper h) {
        var tag = new CompoundTag();
        tag.putInt("StandingState", 1);
        tag.putInt("Orientation", 45);
        var npc = NpcGameTests.loadNpc(h, tag);
        h.assertTrue(angleBetween(npc.yHeadRot, 45) < 0.01f && angleBetween(npc.yBodyRot, 45) < 0.01f
                && angleBetween(npc.getYRot(), 45) < 0.01f, "head/body/yaw 45 on load");
        h.succeed();
    }

    private static void defaultNpcHasNoVanillaLookGoals(GameTestHelper h) {
        var npc = npc(h);
        h.runAfterDelay(2, () -> {
            h.assertFalse(npc.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof LookAtPlayerGoal
                    || g.getGoal() instanceof RandomLookAroundGoal), "no vanilla look goals");
            h.assertTrue(npc.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof NpcLookGoal),
                    "the 1.12.2 look goal");
            h.assertTrue(npc.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof NpcWatchClosestGoal),
                    "and watch-closest for StandingState 0");
            h.succeed();
        });
    }

    private static void switchingStandingStateReleasesBody(GameTestHelper h) {
        var npc = standingType(h, 1, 30);
        h.runAfterDelay(5, () -> {
            h.assertValueEqual(30f, npc.getFixedBodyYaw(), "precondition: held");
            npc.ai.setStandingType(0);
            h.runAfterDelay(3, () -> {
                h.assertTrue(Float.isNaN(npc.getFixedBodyYaw()), "released: " + npc.getFixedBodyYaw());
                h.succeed();
            });
        });
    }
}
