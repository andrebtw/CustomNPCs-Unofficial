package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;
import static noppes.npcs.gametest.NpcCombatGameTests.aggressive;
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
import net.minecraft.world.InteractionHand;
import noppes.npcs.ai.NpcLook;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import noppes.npcs.ai.target.NpcLookGoal;
import noppes.npcs.ai.movement.NpcMovingPathGoal;
import noppes.npcs.ai.movement.NpcReturnGoal;
import noppes.npcs.ai.movement.NpcWanderGoal;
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
        FUNCTIONS.register("displaced_npc_walks_home", () -> NpcMovementGameTests::displacedNpcWalksHome);
        FUNCTIONS.register("return_to_start_off_stays_displaced", () -> NpcMovementGameTests::returnToStartOffStaysDisplaced);
        FUNCTIONS.register("walled_in_npc_is_teleported_home", () -> NpcMovementGameTests::walledInNpcIsTeleportedHome);
        FUNCTIONS.register("npc_on_slab_settles", () -> NpcMovementGameTests::npcOnSlabSettles);
        FUNCTIONS.register("combat_leash_pulls_npc_back_to_fight_start", () -> NpcMovementGameTests::combatLeashPullsNpcBackToFightStart);
        FUNCTIONS.register("fight_start_is_reached_after_target_dies", () -> NpcMovementGameTests::fightStartIsReachedAfterTargetDies);
        FUNCTIONS.register("panic_npc_does_not_return_while_targeted", () -> NpcMovementGameTests::panicNpcDoesNotReturnWhileTargeted);
        FUNCTIONS.register("riding_npc_does_not_return", () -> NpcMovementGameTests::ridingNpcDoesNotReturn);
        FUNCTIONS.register("npc_in_wrong_dimension_returns_home", () -> NpcMovementGameTests::npcInWrongDimensionReturnsHome);
        FUNCTIONS.register("right_click_makes_npc_interact_and_look", () -> NpcMovementGameTests::rightClickMakesNpcInteractAndLook);
        FUNCTIONS.register("right_click_stops_return_walk", () -> NpcMovementGameTests::rightClickStopsReturnWalk);
        FUNCTIONS.register("interaction_lasts_while_partner_stays_close", () -> NpcMovementGameTests::interactionLastsWhilePartnerStaysClose);
        FUNCTIONS.register("far_partner_is_dropped", () -> NpcMovementGameTests::farPartnerIsDropped);
        FUNCTIONS.register("fresh_npc_is_not_interacting", () -> NpcMovementGameTests::freshNpcIsNotInteracting);
        FUNCTIONS.register("attacking_npc_ignores_right_click", () -> NpcMovementGameTests::attackingNpcIgnoresRightClick);
        FUNCTIONS.register("stop_and_interact_off_ignores_right_click", () -> NpcMovementGameTests::stopAndInteractOffIgnoresRightClick);
        FUNCTIONS.register("aggressive_faction_ignores_right_click", () -> NpcMovementGameTests::aggressiveFactionIgnoresRightClick);
        FUNCTIONS.register("killed_body_click_is_not_interaction", () -> NpcMovementGameTests::killedBodyClickIsNotInteraction);
        FUNCTIONS.register("npc_beside_its_raised_spot_gets_back_up", () -> NpcMovementGameTests::npcBesideItsRaisedSpotGetsBackUp);
        FUNCTIONS.register("exit_default_npc_behaves_like_1122", () -> NpcMovementGameTests::exitDefaultNpcBehavesLike1122);
        FUNCTIONS.register("exit_fighting_npc_is_leashed_and_returns", () -> NpcMovementGameTests::exitFightingNpcIsLeashedAndReturns);
        FUNCTIONS.register("exit_killed_npc_in_other_dimension_respawns_home", () -> NpcMovementGameTests::exitKilledNpcInOtherDimensionRespawnsHome);
    }

    /** Tests that need more than the arena's 400 ticks: the arena with {@link #LONG_TICKS}. */
    static final DeferredRegister<Consumer<GameTestHelper>> LONG =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    static final int LONG_TICKS = 1500;
    /**
     * Exit tests on the real meeting odds (a leg 1 check in 120, then a partner 1 in 6 if one is within the
     * WalkingRange box): the arena with {@link #SLOW_TICKS}. Measured over 240 runs: about 900 ticks on
     * average, about 1 % still apart after 6000 (the two wanderers drift out of each other's box).
     */
    static final DeferredRegister<Consumer<GameTestHelper>> SLOW =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    static final int SLOW_TICKS = 12000;

    static {
        LONG.register("path_loop_visits_points_in_order", () -> NpcMovementGameTests::pathLoopVisitsPointsInOrder);
        LONG.register("path_back_and_forth_reverses", () -> NpcMovementGameTests::pathBackAndForthReverses);
        LONG.register("path_skips_unreachable_point", () -> NpcMovementGameTests::pathSkipsUnreachablePoint);
        LONG.register("path_resumes_after_fight", () -> NpcMovementGameTests::pathResumesAfterFight);
        LONG.register("path_resumes_after_right_click", () -> NpcMovementGameTests::pathResumesAfterRightClick);
        LONG.register("path_resumes_after_goal_rebuild", () -> NpcMovementGameTests::pathResumesAfterGoalRebuild);
        FUNCTIONS.register("path_with_one_point_stays", () -> NpcMovementGameTests::pathWithOnePointStays);
        FUNCTIONS.register("path_on_attack_3_keeps_walking", () -> NpcMovementGameTests::pathOnAttack3KeepsWalking);
        FUNCTIONS.register("riding_npc_does_not_walk_path", () -> NpcMovementGameTests::ridingNpcDoesNotWalkPath);
        FUNCTIONS.register("wanderer_moves_away_from_home", () -> NpcMovementGameTests::wandererMovesAwayFromHome);
        LONG.register("wanderer_stays_within_walking_range", () -> NpcMovementGameTests::wandererStaysWithinWalkingRange);
        FUNCTIONS.register("wanderers_meet", () -> NpcMovementGameTests::wanderersMeet);
        FUNCTIONS.register("hostile_faction_npc_is_not_met", () -> NpcMovementGameTests::hostileFactionNpcIsNotMet);
        FUNCTIONS.register("meeting_partner_killed_mid_approach", () -> NpcMovementGameTests::meetingPartnerKilledMidApproach);
        FUNCTIONS.register("riding_npc_does_not_wander", () -> NpcMovementGameTests::ridingNpcDoesNotWander);
        FUNCTIONS.register("wanderer_outside_range_walks_home", () -> NpcMovementGameTests::wandererOutsideRangeWalksHome);
        FUNCTIONS.register("wanderer_inside_range_is_not_pulled_home", () -> NpcMovementGameTests::wandererInsideRangeIsNotPulledHome);
        LONG.register("path_npc_far_from_its_point_returns", () -> NpcMovementGameTests::pathNpcFarFromItsPointReturns);
        SLOW.register("exit_wanderers_meet_and_stay_in_range", () -> NpcMovementGameTests::exitWanderersMeetAndStayInRange);
        LONG.register("exit_path_npc_patrols_and_resumes_after_fight", () -> NpcMovementGameTests::exitPathNpcPatrolsAndResumesAfterFight);
        FUNCTIONS.register("pausing_wanderer_starts_at_1122_pace", () -> NpcMovementGameTests::pausingWandererStartsAt1122Pace);
        FUNCTIONS.register("pausing_path_npc_starts_at_1122_pace", () -> NpcMovementGameTests::pausingPathNpcStartsAt1122Pace);
        FUNCTIONS.register("natural_spawn_wanderer_idles_without_players", () -> NpcMovementGameTests::naturalSpawnWandererIdlesWithoutPlayers);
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
        h.setBlock(CENTER.below(), Blocks.STONE_SLAB.defaultBlockState()); // on the floor (feet layer)
        var npc = npc(h);
        h.assertValueEqual(h.absolutePos(CENTER), npc.ai.getStartPos(), "start block");
        h.assertTrue(Math.abs(npc.getStartYPos() - (h.absolutePos(CENTER).getY() - 0.5d)) < 1e-6,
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

    /** A "walking" NPC that stays put: MovingState 2 with no path (a wanderer would wander off). */
    static EntityCustomNpc walker(GameTestHelper h, double dx, double dz) {
        var npc = standing(h, dx, dz);
        npc.ai.setMovingType(2);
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

    static boolean running(EntityCustomNpc npc, Goal goal) {
        return goal != null && npc.goalSelector.getAvailableGoals().stream().anyMatch(w -> w.getGoal() == goal && w.isRunning());
    }

    /** Teleports {@code npc} onto the floor at {@code offset(dx, dz)} (feet at y 0, the floor top). */
    static void displace(GameTestHelper h, EntityCustomNpc npc, double dx, double dz) {
        Vec3 to = h.absoluteVec(offset(dx, dz));
        npc.teleportTo(to.x, to.y - 1.0d, to.z);
    }

    static double horizontalTo(EntityCustomNpc npc, Vec3 point) {
        return Math.sqrt(Mth.square(npc.getX() - point.x) + Mth.square(npc.getZ() - point.z));
    }

    /** A NoAI pig that takes no damage, so a fight against it lasts. */
    static Pig dummy(GameTestHelper h, double dx, double dz) {
        var pig = h.spawn(EntityType.PIG, offset(dx, dz));
        pig.setNoAi(true);
        pig.setInvulnerable(true);
        return pig;
    }

    private static void displacedNpcWalksHome(GameTestHelper h) {
        var npc = npc(h);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> displace(h, npc, 4, 0))
                .thenIdle(3)
                .thenExecute(() -> h.assertFalse(npc.isVeryNearAssignedPlace(), "precondition: displaced"))
                .thenWaitUntil(() -> h.assertTrue(npc.isVeryNearAssignedPlace(), "walked back: " + npc.position()))
                .thenExecute(() -> h.assertTrue(horizontalTo(npc, npc.getHomePoint()) <= 0.1, "on its spot"))
                .thenSucceed();
    }

    private static void returnToStartOffStaysDisplaced(GameTestHelper h) {
        var npc = standing(h, 0, 0);
        h.runAfterDelay(10, () -> {
            displace(h, npc, 4, 0);
            h.runAfterDelay(60, () -> {
                h.assertTrue(horizontalTo(npc, npc.getHomePoint()) > 3, "stays where it was put: " + npc.position());
                h.succeed();
            });
        });
    }

    private static void walledInNpcIsTeleportedHome(GameTestHelper h) {
        BlockPos cell = CENTER.below().east(6);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) {
                    h.setBlock(cell.offset(dx, 0, dz), Blocks.GLASS);
                    h.setBlock(cell.offset(dx, 1, dz), Blocks.GLASS);
                }
            }
        }
        var npc = npc(h);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    displace(h, npc, 6, 0);
                    Vec3 home = npc.getHomePoint();
                    Path out = npc.getNavigation().createPath(home.x, home.y, home.z, 0);
                    h.assertTrue(out == null || !out.canReach(), "precondition: no way out of the cell: " + out);
                })
                .thenWaitUntil(() -> h.assertTrue(npc.isVeryNearAssignedPlace(), "teleported home: " + npc.position()))
                .thenSucceed();
    }

    private static void npcOnSlabSettles(GameTestHelper h) {
        h.setBlock(CENTER.below(), Blocks.STONE_SLAB.defaultBlockState());
        var npc = npc(h);
        Vec3[] at = {null};
        boolean[] ran = {false};
        h.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    at[0] = npc.position();
                    h.onEachTick(() -> ran[0] |= running(npc, npc.returnGoal));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertFalse(ran[0], "no return walk while it stands on its slab");
                    h.assertTrue(npc.position().distanceTo(at[0]) < 0.02, "did not move: " + at[0] + " -> " + npc.position());
                })
                .thenSucceed();
    }

    private static void combatLeashPullsNpcBackToFightStart(GameTestHelper h) {
        var npc = aggressive(h, 0, 0);
        npc.stats.setAggroRange(4);
        var pig = dummy(h, 1, -6);
        Vec3 fightStart = h.absoluteVec(offset(0, -6));
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    displace(h, npc, 0, -6);
                    npc.setTarget(pig);
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    h.assertTrue(npc.getTarget() == pig && npc.isAttacking(), "precondition: fighting at the fight start");
                    displace(h, npc, 10, -6);
                    pig.teleportTo(h.absoluteVec(offset(11, -6)).x, pig.getY(), pig.getZ());
                })
                .thenWaitUntil(() -> h.assertTrue(npc.getTarget() == null, "leashed: the target is dropped"))
                .thenExecute(() -> h.assertTrue(pig.isAlive() && npc.distanceTo(pig) < 3, "precondition: dropped by the leash, not the range"))
                .thenWaitUntil(() -> h.assertTrue(horizontalTo(npc, fightStart) < 1.5, "back at the fight start: " + npc.position()))
                .thenWaitUntil(() -> h.assertTrue(npc.isVeryNearAssignedPlace(), "then home: " + npc.position()))
                .thenSucceed();
    }

    private static void fightStartIsReachedAfterTargetDies(GameTestHelper h) {
        var npc = aggressive(h, 0, 0);
        var pig = h.spawn(EntityType.PIG, offset(4, -6));
        pig.setNoAi(true);
        Vec3 fightStart = h.absoluteVec(offset(0, -6));
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    displace(h, npc, 0, -6);
                    npc.setTarget(pig);
                })
                .thenWaitUntil(() -> h.assertTrue(npc.distanceTo(pig) < 2, "walked to the pig"))
                .thenExecute(() -> pig.kill(h.getLevel()))
                .thenWaitUntil(() -> h.assertTrue(horizontalTo(npc, fightStart) < 1.5, "back at the fight start: " + npc.position()))
                .thenWaitUntil(() -> h.assertTrue(npc.isVeryNearAssignedPlace(), "then home: " + npc.position()))
                .thenSucceed();
    }

    private static void panicNpcDoesNotReturnWhileTargeted(GameTestHelper h) {
        var npc = npc(h);
        npc.ai.setOnAttack(1);
        var pig = dummy(h, -6, 0);
        boolean[] ran = {false};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    displace(h, npc, 4, 0);
                    npc.setTarget(pig);
                    h.onEachTick(() -> ran[0] |= running(npc, npc.returnGoal));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertTrue(npc.returnGoal != null, "precondition: it has a return goal");
                    h.assertTrue(npc.getTarget() == pig, "precondition: the target was kept");
                    h.assertFalse(ran[0], "a panicking NPC with a target never returns");
                })
                .thenSucceed();
    }

    private static void ridingNpcDoesNotReturn(GameTestHelper h) {
        var npc = npc(h);
        var cart = h.spawn(EntityType.MINECART, offset(4, 0));
        boolean[] ran = {false};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    h.assertTrue(npc.startRiding(cart, true, false), "precondition: rides the minecart");
                    h.onEachTick(() -> ran[0] |= running(npc, npc.returnGoal));
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(npc.isPassenger(), "still riding");
                    h.assertTrue(npc.returnGoal != null, "precondition: it has a return goal");
                    h.assertFalse(ran[0], "a riding NPC never returns");
                })
                .thenSucceed();
    }

    /**
     * The nether does not reliably tick a GameTest's entities (chunk tickets settle over later server ticks),
     * so this drives the return goal by hand: in the wrong dimension it starts, and starting takes the NPC home.
     */
    private static void npcInWrongDimensionReturnsHome(GameTestHelper h) {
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
        var goal = new NpcReturnGoal(npc);
        h.assertTrue(goal.canUse(), "a standing NPC in the wrong dimension starts its return");
        goal.start();
        h.assertTrue(npc.isRemoved(), "the nether copy is gone");
        h.assertTrue(h.getLevel().getEntity(id) instanceof EntityCustomNpc home && home.isVeryNearAssignedPlace(),
                "came home from the nether");
        h.getLevel().getEntity(id).discard();
        h.succeed();
    }

    static void click(EntityCustomNpc npc, TestPlayer player) {
        npc.interact(player, InteractionHand.MAIN_HAND);
    }

    private static void rightClickMakesNpcInteractAndLook(GameTestHelper h) {
        var npc = npc(h);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(0, -3));
        h.runAfterDelay(10, () -> {
            click(npc, player);
            h.assertTrue(npc.isInteracting(), "interacting after a right-click");
            h.runAfterDelay(25, () -> { // the head turns 10 degrees a tick
                float toPlayer = NpcLook.yawOf(player.getX() - npc.getX(), player.getZ() - npc.getZ());
                h.assertTrue(angleBetween(npc.yHeadRot, toPlayer) < 10, "looks at the player: " + npc.yHeadRot + " vs " + toPlayer);
                player.discard();
                h.succeed();
            });
        });
    }

    private static void rightClickStopsReturnWalk(GameTestHelper h) {
        var npc = npc(h);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(4, -2));
        double[] away = {0};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> displace(h, npc, 5, 0))
                .thenWaitUntil(() -> h.assertFalse(npc.getNavigation().isDone(), "precondition: walking home"))
                .thenExecute(() -> click(npc, player))
                .thenIdle(1)
                .thenExecute(() -> {
                    h.assertTrue(npc.getNavigation().isDone(), "the click stopped its walk");
                    away[0] = horizontalTo(npc, npc.getHomePoint());
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    h.assertTrue(horizontalTo(npc, npc.getHomePoint()) > away[0] - 0.5, "it waits for its partner: " + npc.position());
                    player.discard();
                })
                .thenWaitUntil(() -> h.assertTrue(npc.isVeryNearAssignedPlace(), "then walks home: " + npc.position()))
                .thenSucceed();
    }

    private static void interactionLastsWhilePartnerStaysClose(GameTestHelper h) {
        var npc = npc(h);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(0, -3));
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> click(npc, player))
                .thenIdle(150)
                .thenExecute(() -> h.assertTrue(npc.isInteracting(), "still interacting after 7.5 s with the player close"))
                .thenIdle(50)
                .thenExecute(() -> {
                    h.assertFalse(npc.isInteracting(), "never past 9 s");
                    player.discard();
                })
                .thenSucceed();
    }

    private static void farPartnerIsDropped(GameTestHelper h) {
        var npc = npc(h);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(0, -3));
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> click(npc, player))
                .thenIdle(5)
                .thenExecute(() -> player.teleportTo(player.getX(), player.getY(), player.getZ() - 10))
                .thenIdle(45)
                .thenExecute(() -> {
                    h.assertTrue(player.isAlive() && player.distanceTo(npc) > 12, "precondition: the player is alive, 13 away");
                    h.assertFalse(npc.isInteracting(), "a partner beyond 12 blocks is dropped");
                    player.discard();
                })
                .thenSucceed();
    }

    private static void freshNpcIsNotInteracting(GameTestHelper h) {
        var npc = npc(h);
        h.runAfterDelay(2, () -> {
            h.assertFalse(npc.isInteracting(), "a fresh NPC has not been clicked");
            h.succeed();
        });
    }

    private static void attackingNpcIgnoresRightClick(GameTestHelper h) {
        var npc = npc(h);
        var pig = dummy(h, 1, 0);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(0, -3));
        npc.setTarget(pig);
        h.runAfterDelay(5, () -> {
            h.assertTrue(npc.isAttacking(), "precondition: fighting");
            click(npc, player);
            h.assertFalse(npc.isInteracting(), "a fighting NPC does not stop for a click");
            player.discard();
            h.succeed();
        });
    }

    private static void stopAndInteractOffIgnoresRightClick(GameTestHelper h) {
        var npc = npc(h);
        npc.ai.setStopAndInteract(false);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(0, -3));
        h.runAfterDelay(5, () -> {
            click(npc, player);
            h.assertFalse(npc.isInteracting(), "stopAndInteract off");
            player.discard();
            h.succeed();
        });
    }

    private static void aggressiveFactionIgnoresRightClick(GameTestHelper h) {
        var npc = aggressive(h, 0, 0);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(0, -3));
        // Before the NPC's first tick, so it is not fighting yet (creative players are never aggressed).
        h.assertFalse(npc.isAttacking(), "precondition: not fighting yet");
        click(npc, player);
        h.assertFalse(npc.isInteracting(), "the faction is aggressive to the player");
        player.discard();
        h.succeed();
    }

    private static void killedBodyClickIsNotInteraction(GameTestHelper h) {
        var npc = npc(h);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(0, -2));
        NpcDeathGameTests.kill(h, npc);
        h.runAfterDelay(3, () -> {
            h.assertTrue(npc.isKilled(), "precondition: killed");
            click(npc, player);
            h.assertFalse(npc.isInteracting(), "a body does not interact");
            player.discard();
            h.succeed();
        });
    }

    /** Stage 2c-1 exit: a fresh default NPC stands, walks back, refuses a shove, stops for a click, never fights. */
    private static void exitDefaultNpcBehavesLike1122(GameTestHelper h) {
        var npc = npc(h);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(0, -3));
        h.onEachTick(() -> {
            h.assertTrue(npc.getTarget() == null && !npc.isAttacking(), "never fights");
            h.assertTrue(player.hits.isEmpty(), "never hurts the player");
        });
        EntityCustomNpc[] walker = {null};
        Vec3[] at = {null, null};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> h.assertTrue(npc.isVeryNearAssignedPlace()
                        && horizontalTo(npc, h.absoluteVec(offset(0, 0))) < 0.1, "stands on its block centre"))
                .thenExecute(() -> displace(h, npc, 4, 0))
                .thenWaitUntil(() -> h.assertTrue(npc.isVeryNearAssignedPlace(), "walked back"))
                .thenIdle(20) // settles onto the exact spot
                .thenExecute(() -> {
                    walker[0] = walker(h, 0.3, 0);
                    at[0] = npc.position();
                    at[1] = walker[0].position();
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(moved(walker[0], at[1]) > 0.1, "precondition: the walker bumped into it");
                    h.assertTrue(npc.position().distanceTo(at[0]) < 0.02, "not shoved: " + at[0] + " -> " + npc.position());
                    walker[0].discard();
                    click(npc, player);
                    h.assertTrue(npc.isInteracting(), "stops for a right-click");
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    float toPlayer = NpcLook.yawOf(player.getX() - npc.getX(), player.getZ() - npc.getZ());
                    h.assertTrue(angleBetween(npc.yHeadRot, toPlayer) < 10, "faces the player");
                    player.discard();
                })
                .thenSucceed();
    }

    /** Stage 2c-1 exit: dragged past 2 x AggroRange, a fighting NPC drops its target and walks home. */
    private static void exitFightingNpcIsLeashedAndReturns(GameTestHelper h) {
        var npc = aggressive(h, 0, 0);
        npc.stats.setAggroRange(4);
        var pig = dummy(h, 1, 0);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> npc.setTarget(pig))
                .thenIdle(10)
                .thenExecute(() -> {
                    h.assertTrue(npc.getTarget() == pig, "precondition: fighting at home");
                    displace(h, npc, 10, 0);
                    pig.teleportTo(h.absoluteVec(offset(11, 0)).x, pig.getY(), pig.getZ());
                })
                .thenWaitUntil(() -> h.assertTrue(npc.getTarget() == null, "leashed"))
                .thenWaitUntil(() -> h.assertTrue(npc.isVeryNearAssignedPlace(), "back home"))
                .thenSucceed();
    }

    /** Stage 2c-1 exit: a killed NPC in another dimension respawns at home (closes the 2b-3 "same dimension" ruling). */
    private static void exitKilledNpcInOtherDimensionRespawnsHome(GameTestHelper h) {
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
        npc.setHealth(0.0f); // killed
        npc.reset();         // what the respawn does
        h.assertTrue(h.getLevel().getEntity(id) instanceof EntityCustomNpc home && home.isAlive()
                && home.getHealth() == home.getMaxHealth() && home.position().distanceTo(home.getHomePoint()) < 0.01,
                "respawned alive at its home point");
        h.getLevel().getEntity(id).discard();
        h.succeed();
    }

    /** Review C1: home on a one-block step, the NPC knocked down beside it: the last-1.5-blocks approach must not trap it. */
    private static void npcBesideItsRaisedSpotGetsBackUp(GameTestHelper h) {
        h.setBlock(CENTER.below(), Blocks.STONE); // the spot is on top of this block
        var npc = npc(h);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> h.assertTrue(npc.isVeryNearAssignedPlace(), "precondition: stands on its step"))
                .thenExecute(() -> {
                    displace(h, npc, 1, 0);
                    h.assertTrue(npc.getHomePoint().y - npc.getY() > 0.9, "precondition: on the floor below its spot");
                })
                .thenWaitUntil(() -> h.assertTrue(npc.isVeryNearAssignedPlace(), "back up on its spot: " + npc.position()))
                .thenSucceed();
    }

    // ---- 2c-2: moving paths ----

    /** The feet-layer block at {@code (dx, dz)} from the centre. */
    static BlockPos feet(int dx, int dz) {
        return CENTER.below().offset(dx, 0, dz);
    }

    /** Home (-4, 0), then (0, 4) and (4, 0): no leg passes another point. */
    static final BlockPos[] TRIANGLE = {feet(-4, 0), feet(0, 4), feet(4, 0)};

    /**
     * A MovingState 2 NPC spawned above {@code relFeet[0]}: point 0 is its spawn block, the others are
     * the given feet-layer blocks. MovingPause off. Set at spawn, before the goals are first built.
     */
    static EntityCustomNpc pathNpc(GameTestHelper h, int pattern, BlockPos... relFeet) {
        return pathNpc(h, npc(h, relFeet[0].getX() - CENTER.getX(), relFeet[0].getZ() - CENTER.getZ()), pattern, relFeet);
    }

    static EntityCustomNpc pathNpc(GameTestHelper h, EntityCustomNpc npc, int pattern, BlockPos... relFeet) {
        java.util.List<int[]> path = new java.util.ArrayList<>();
        for (int i = 0; i < relFeet.length; i++) {
            BlockPos abs = h.absolutePos(i == 0 ? relFeet[0].above() : relFeet[i]);
            path.add(new int[] {abs.getX(), abs.getY(), abs.getZ()});
        }
        npc.ai.setMovingPath(path);
        npc.ai.setMovingType(2);
        npc.ai.setMovingPattern(pattern);
        npc.ai.setMovingPause(false);
        return npc;
    }

    /** The absolute block centre of a feet-layer point. */
    static Vec3 centre(GameTestHelper h, BlockPos relFeet) {
        return Vec3.atBottomCenterOf(h.absolutePos(relFeet));
    }

    /**
     * Records the points the NPC comes within 1.2 blocks of (sideways), skipping repeats. Call at the
     * start of the test, never inside a scheduled callback.
     */
    static java.util.List<Integer> visits(GameTestHelper h, EntityCustomNpc npc, BlockPos... relFeet) {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        Vec3[] c = new Vec3[relFeet.length];
        for (int i = 0; i < c.length; i++) { c[i] = centre(h, relFeet[i]); }
        h.onEachTick(() -> {
            for (int i = 0; i < c.length; i++) {
                if (horizontalTo(npc, c[i]) < 1.2 && (out.isEmpty() || out.get(out.size() - 1) != i)) {
                    out.add(i);
                }
            }
        });
        return out;
    }

    static boolean startsWith(java.util.List<Integer> list, int... prefix) {
        if (list.size() < prefix.length) { return false; }
        for (int i = 0; i < prefix.length; i++) {
            if (list.get(i) != prefix[i]) { return false; }
        }
        return true;
    }

    /** True while the NPC is on its way to {@code index}: the path goal runs with that MovingPos. */
    static boolean headingTo(EntityCustomNpc npc, int index) {
        return running(npc, npc.getMovingGoal()) && npc.ai.getMovingPos() == index && !npc.getNavigation().isDone();
    }

    private static void pathLoopVisitsPointsInOrder(GameTestHelper h) {
        var npc = pathNpc(h, 0, TRIANGLE);
        var v = visits(h, npc, TRIANGLE);
        h.succeedWhen(() -> h.assertTrue(startsWith(v, 0, 1, 2, 0, 1), "loop visits: " + v));
    }

    private static void pathBackAndForthReverses(GameTestHelper h) {
        var npc = pathNpc(h, 1, TRIANGLE);
        var v = visits(h, npc, TRIANGLE);
        h.succeedWhen(() -> h.assertTrue(startsWith(v, 0, 1, 2, 1, 0), "back-and-forth visits: " + v));
    }

    private static void pathWithOnePointStays(GameTestHelper h) {
        var npc = npc(h);
        npc.ai.setMovingType(2);
        npc.ai.setMovingPause(false);
        boolean[] ran = {false};
        h.onEachTick(() -> ran[0] |= running(npc, npc.getMovingGoal()));
        h.runAfterDelay(60, () -> {
            h.assertTrue(npc.ai.getMovingPath().size() == 1, "precondition: only the start point");
            h.assertTrue(horizontalTo(npc, npc.getHomePoint()) < 0.5, "stays home: " + npc.position());
            h.assertFalse(ran[0], "the path goal never runs with fewer than 2 points");
            h.succeed();
        });
    }

    /** Point 1 inside a stone ring two blocks high: given up after the retries, the NPC goes on to point 2. */
    private static void pathSkipsUnreachablePoint(GameTestHelper h) {
        BlockPos[] pts = {feet(-6, 0), feet(0, -7), feet(6, 0)};
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
                    h.setBlock(pts[1].offset(dx, 0, dz), Blocks.STONE);
                    h.setBlock(pts[1].offset(dx, 1, dz), Blocks.STONE);
                }
            }
        }
        var npc = pathNpc(h, 0, pts);
        Vec3 walled = centre(h, pts[1]);
        double[] closest = {Double.MAX_VALUE};
        h.onEachTick(() -> closest[0] = Math.min(closest[0], horizontalTo(npc, walled)));
        var v = visits(h, npc, pts);
        h.succeedWhen(() -> {
            h.assertTrue(v.contains(2), "reaches point 2: " + v);
            h.assertTrue(closest[0] > 1.5, "never got inside the ring: " + closest[0]);
        });
    }

    /** A fight on the way to point 1 steps MovingPos back: afterwards the NPC still goes to point 1. */
    private static void pathResumesAfterFight(GameTestHelper h) {
        var npc = pathNpc(h, aggressive(h, -4, 0), 0, TRIANGLE);
        var v = visits(h, npc, TRIANGLE);
        Pig[] pig = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(headingTo(npc, 1) && horizontalTo(npc, centre(h, TRIANGLE[1])) > 3,
                        "precondition: on its way to point 1"))
                .thenExecute(() -> {
                    pig[0] = dummy(h, npc.getX() - h.absoluteVec(offset(0, 0)).x - 1.5, npc.getZ() - h.absoluteVec(offset(0, 0)).z);
                    npc.setTarget(pig[0]);
                })
                .thenWaitUntil(() -> h.assertTrue(npc.isAttacking(), "precondition: fighting"))
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertFalse(running(npc, npc.getMovingGoal()), "the fight stopped the path walk");
                    pig[0].discard();
                })
                .thenWaitUntil(() -> h.assertTrue(v.contains(1), "reached point 1: " + v))
                .thenExecute(() -> h.assertTrue(startsWith(v, 0, 1), "point 1 was not skipped: " + v))
                .thenSucceed();
    }

    /** A right-click on the way to point 1 stops the NPC; once the player leaves it goes on to point 1. */
    private static void pathResumesAfterRightClick(GameTestHelper h) {
        var npc = pathNpc(h, 0, TRIANGLE);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(-6, 3));
        var v = visits(h, npc, TRIANGLE);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(headingTo(npc, 1) && horizontalTo(npc, centre(h, TRIANGLE[1])) > 3,
                        "precondition: on its way to point 1"))
                .thenExecute(() -> click(npc, player))
                .thenIdle(2)
                .thenExecute(() -> {
                    h.assertTrue(npc.isInteracting() && npc.getNavigation().isDone(), "stopped for the click");
                    h.assertFalse(running(npc, npc.getMovingGoal()), "the path walk stopped");
                    player.teleportTo(player.getX() + 20, player.getY(), player.getZ());
                })
                .thenWaitUntil(() -> h.assertTrue(v.contains(1), "reached point 1: " + v))
                .thenExecute(() -> {
                    h.assertTrue(startsWith(v, 0, 1), "point 1 was not skipped: " + v);
                    player.discard();
                })
                .thenSucceed();
    }

    /** OnAttack 3 (do nothing): a target does not stop the path walk. */
    private static void pathOnAttack3KeepsWalking(GameTestHelper h) {
        var npc = pathNpc(h, 0, TRIANGLE);
        npc.ai.setOnAttack(3);
        var pig = dummy(h, -4, -3);
        var v = visits(h, npc, TRIANGLE);
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> npc.setTarget(pig))
                .thenWaitUntil(() -> h.assertTrue(v.contains(1), "reached point 1 while targeting: " + v))
                .thenExecute(() -> h.assertTrue(npc.getTarget() == pig, "still has its target"))
                .thenSucceed();
    }

    /**
     * Ruling 4: a settings change mid-leg rebuilds the goals; the old path goal is stopped before it reached
     * its point, so the new one heads to the same point. The navigation is stopped with the change, so the
     * NPC does not simply finish the old walk.
     */
    private static void pathResumesAfterGoalRebuild(GameTestHelper h) {
        var npc = pathNpc(h, 0, TRIANGLE);
        var v = visits(h, npc, TRIANGLE);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(headingTo(npc, 1) && horizontalTo(npc, centre(h, TRIANGLE[1])) > 3,
                        "precondition: on its way to point 1"))
                .thenExecute(() -> {
                    npc.ai.setCanSprint(true);
                    npc.getNavigation().stop();
                })
                .thenWaitUntil(() -> h.assertTrue(v.size() >= 2, "reached a point: " + v))
                .thenExecute(() -> h.assertTrue(startsWith(v, 0, 1), "resumed point 1: " + v))
                .thenSucceed();
    }

    private static void ridingNpcDoesNotWalkPath(GameTestHelper h) {
        var npc = pathNpc(h, 0, TRIANGLE);
        var pig = h.spawn(EntityType.PIG, offset(-4, 0));
        pig.setNoAi(true);
        boolean[] ran = {false};
        h.assertTrue(npc.startRiding(pig, true, false), "precondition: rides the pig");
        h.onEachTick(() -> ran[0] |= running(npc, npc.getMovingGoal()));
        h.runAfterDelay(60, () -> {
            h.assertTrue(npc.isPassenger(), "still riding");
            h.assertFalse(ran[0], "a riding NPC never walks its path");
            h.succeed();
        });
    }

    // ---- 2c-2: wander and meetings ----

    /** A MovingState 1 NPC with MovingPause off and ReturnToStart off. */
    static EntityCustomNpc wanderer(GameTestHelper h, double dx, double dz, int range) {
        var npc = standing(h, dx, dz);
        npc.ai.setMovingType(1);
        npc.ai.setMovingPause(false);
        npc.ai.setWalkingRange(range);
        return npc;
    }

    /** Replaces the NPC's wander goal with one that always tries to meet an NPC. Call after the first rebuild. */
    static NpcWanderGoal alwaysMeets(EntityCustomNpc npc) {
        npc.goalSelector.removeGoal(npc.getMovingGoal());
        var goal = new NpcWanderGoal(npc, () -> 1);
        npc.goalSelector.addGoal(10, goal);
        return goal;
    }

    /** The farthest the NPC gets from its home point (sideways), sampled every tick. */
    static double[] farthest(GameTestHelper h, EntityCustomNpc npc) {
        double[] max = {0};
        h.onEachTick(() -> max[0] = Math.max(max[0], horizontalTo(npc, npc.getHomePoint())));
        return max;
    }

    private static void wandererMovesAwayFromHome(GameTestHelper h) {
        var npc = wanderer(h, 0, 0, 5);
        var max = farthest(h, npc);
        h.runAfterDelay(200, () -> {
            h.assertTrue(max[0] > 1.5, "wandered off its spot: " + max[0]);
            h.succeed();
        });
    }

    /** Ruling 1: wander targets stay within WalkingRange of home (1.12.2 drew them from a square). */
    private static void wandererStaysWithinWalkingRange(GameTestHelper h) {
        var npc = wanderer(h, 0, 0, 4);
        double[] max = {0};
        boolean[] outside = {false};
        h.onEachTick(() -> {
            double d = horizontalTo(npc, npc.getHomePoint());
            max[0] = Math.max(max[0], d);
            outside[0] |= d > 5.0;
        });
        h.runAfterDelay(1400, () -> {
            h.assertFalse(outside[0], "left its range: " + max[0]);
            h.assertTrue(max[0] > 1.0, "moved: " + max[0]);
            h.succeed();
        });
    }

    private static void wanderersMeet(GameTestHelper h) {
        var a = wanderer(h, 0, 0, 6);
        var b = standing(h, 4, 0);
        NpcWanderGoal[] goal = {null};
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> goal[0] = alwaysMeets(a))
                .thenWaitUntil(() -> h.assertTrue(b.isInteracting() && b.interactingEntities.contains(a), "B stops for A first"))
                .thenWaitUntil(() -> h.assertTrue(!running(a, goal[0]) && a.isInteracting(), "A arrived and stopped"))
                .thenExecute(() -> {
                    h.assertTrue(a.distanceTo(b) <= 3.5, "close enough to talk: " + a.distanceTo(b));
                    h.assertTrue(a.interactingEntities.contains(b), "A interacts with B");
                })
                .thenIdle(25) // the head turns 10 degrees a tick
                .thenExecute(() -> {
                    float toB = NpcLook.yawOf(b.getX() - a.getX(), b.getZ() - a.getZ());
                    h.assertTrue(angleBetween(a.yHeadRot, toB) < 30, "A faces B: " + a.yHeadRot + " vs " + toB);
                })
                .thenSucceed();
    }

    /** Ruling 6: B's faction hates A's, so A never walks up to B (1.12.2 only checked A's side). */
    private static void hostileFactionNpcIsNotMet(GameTestHelper h) {
        var a = wanderer(h, 0, 0, 6);
        var b = aggressive(h, 3, 0);
        b.setNoAi(true);
        NpcWanderGoal[] goal = {null};
        boolean[] met = {false};
        h.onEachTick(() -> met[0] |= goal[0] != null && goal[0].getPartner() == b);
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> goal[0] = alwaysMeets(a))
                .thenIdle(200)
                .thenExecute(() -> {
                    h.assertTrue(goal[0].getPartner() == null || goal[0].getPartner() != b, "no hostile partner");
                    h.assertFalse(met[0], "never chose the hostile NPC");
                    h.assertFalse(a.interactingEntities.contains(b), "never interacted with it");
                })
                .thenSucceed();
    }

    private static void meetingPartnerKilledMidApproach(GameTestHelper h) {
        var a = wanderer(h, 0, 0, 10);
        var b = standing(h, 8, 0);
        NpcWanderGoal[] goal = {null};
        boolean[] metAfter = {false};
        boolean[] watch = {false};
        h.onEachTick(() -> metAfter[0] |= watch[0] && goal[0].getPartner() == b);
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> goal[0] = alwaysMeets(a))
                .thenWaitUntil(() -> h.assertTrue(b.isInteracting() && running(a, goal[0]) && goal[0].getPartner() == b,
                        "precondition: A is on its way to B"))
                .thenExecute(() -> {
                    h.assertTrue(a.distanceTo(b) > 3.5, "precondition: still far: " + a.distanceTo(b));
                    NpcDeathGameTests.kill(h, b);
                })
                .thenIdle(4)
                .thenExecute(() -> {
                    h.assertFalse(goal[0].getPartner() == b, "the walk to B stopped");
                    watch[0] = true;
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertFalse(metAfter[0], "the body is never a partner");
                    h.assertFalse(a.interactingEntities.contains(b), "no interaction with the body");
                })
                .thenSucceed();
    }

    private static void ridingNpcDoesNotWander(GameTestHelper h) {
        var npc = wanderer(h, 0, 0, 5);
        var pig = h.spawn(EntityType.PIG, offset(0, 0));
        pig.setNoAi(true);
        boolean[] ran = {false};
        h.assertTrue(npc.startRiding(pig, true, false), "precondition: rides the pig");
        h.onEachTick(() -> ran[0] |= running(npc, npc.getMovingGoal()));
        h.runAfterDelay(60, () -> {
            h.assertTrue(npc.isPassenger(), "still riding");
            h.assertTrue(npc.getMovingGoal() instanceof NpcWanderGoal, "precondition: it has a wander goal");
            h.assertFalse(ran[0], "a riding NPC never wanders");
            h.succeed();
        });
    }

    /**
     * Ruling 2: vanilla's idle counter. With no player around, a natural-spawn (SpawnCycle 4) wanderer stops
     * starting wander legs after 100 ticks; a placed (persistent) one keeps wandering.
     */
    private static void naturalSpawnWandererIdlesWithoutPlayers(GameTestHelper h) {
        // Not through h.spawn, which makes every mob persistent: a natural spawn is not.
        var natural = NpcGameTests.loadNpc(h, new CompoundTag());
        Vec3 at = h.absoluteVec(offset(-5, 0));
        natural.setPos(at.x, at.y, at.z);
        natural.ai.setReturnToStart(false);
        natural.ai.setMovingType(1);
        natural.ai.setMovingPause(false);
        natural.ai.setWalkingRange(4);
        natural.stats.setSpawnCycle(4);
        h.getLevel().addFreshEntity(natural);
        var placed = wanderer(h, 5, 0, 4);
        // No meetings: a meeting walk would move the idle natural NPC and hold the placed one for up to 9 s.
        natural.ai.setNpcInteracting(false);
        placed.ai.setNpcInteracting(false);
        // A finished leg and the next one start in the same goal tick, so movement is what tells them apart.
        double[] naturalMoved = {0};
        double[] placedMoved = {0};
        Vec3[] last = {null, null};
        int[] tick = {0};
        h.onEachTick(() -> {
            if (++tick[0] > 200) { // the leg running when the natural NPC went idle has ended
                naturalMoved[0] += natural.position().distanceTo(last[0]);
                placedMoved[0] += placed.position().distanceTo(last[1]);
            }
            last[0] = natural.position();
            last[1] = placed.position();
        });
        h.runAfterDelay(360, () -> {
            h.assertTrue(natural.getNoActionTime() >= 100, "precondition: no player around: " + natural.getNoActionTime());
            h.assertTrue(naturalMoved[0] < 0.1, "the natural-spawn NPC idles: moved " + naturalMoved[0]);
            h.assertTrue(placedMoved[0] > 2, "the placed NPC keeps wandering: moved " + placedMoved[0]);
            h.succeed();
        });
    }

    // ---- 2c-2: return branches and exit ----

    /** A MovingState 1 NPC with ReturnToStart and MovingPause on (wander legs are rare). */
    static EntityCustomNpc returningWanderer(GameTestHelper h, double dx, double dz, int range) {
        var npc = npc(h, dx, dz);
        npc.ai.setMovingType(1);
        npc.ai.setWalkingRange(range);
        return npc;
    }

    private static void wandererOutsideRangeWalksHome(GameTestHelper h) {
        var npc = returningWanderer(h, 0, 0, 3);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> displace(h, npc, 9, 0))
                .thenWaitUntil(() -> h.assertTrue(running(npc, npc.returnGoal), "outside its range: the return walk starts"))
                .thenWaitUntil(() -> h.assertTrue(npc.isVeryNearAssignedPlace(), "back home: " + npc.position()))
                .thenSucceed();
    }

    private static void wandererInsideRangeIsNotPulledHome(GameTestHelper h) {
        var npc = returningWanderer(h, 0, 0, 6);
        boolean[] ran = {false};
        boolean[] watch = {false};
        h.onEachTick(() -> ran[0] |= watch[0] && running(npc, npc.returnGoal));
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    displace(h, npc, 3, 0);
                    watch[0] = true;
                })
                .thenIdle(80)
                .thenExecute(() -> h.assertFalse(ran[0], "inside its range: no return walk"))
                .thenSucceed();
    }

    /**
     * MovingState 2: a pausing patrol NPC waiting at its point, moved farther than the navigation reach from
     * it, walks back. (Mid-leg the path goal itself keeps walking towards the point, as in 1.12.2.)
     */
    private static void pathNpcFarFromItsPointReturns(GameTestHelper h) {
        BlockPos[] pts = {feet(-14, -14), feet(-12, -14)};
        var npc = pathNpc(h, 0, pts);
        npc.ai.setMovingPause(true);
        var v = visits(h, npc, pts);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(v.contains(1) && !running(npc, npc.getMovingGoal()) && npc.getNavigation().isDone(),
                        "precondition: waiting at point 1"))
                .thenExecute(() -> displace(h, npc, 14, 14))
                .thenWaitUntil(() -> h.assertTrue(running(npc, npc.returnGoal), "far from its point: the return walk starts"))
                .thenWaitUntil(() -> h.assertTrue(horizontalTo(npc, npc.getHomePoint()) < 2, "back home: " + npc.position()))
                .thenSucceed();
    }

    /**
     * Stage 2c-2 exit: two wanderers on the real odds meet and talk; a plain wander leg never leaves the range.
     * A walk up to a partner may cross the range edge (1.12.2 searches around the NPC, not around home), and
     * the return walk then brings it back, so those are not counted.
     */
    private static void exitWanderersMeetAndStayInRange(GameTestHelper h) {
        var a = returningWanderer(h, -1.5, 0, 6);
        var b = returningWanderer(h, 1.5, 0, 6);
        double[] worst = {0};
        h.onEachTick(() -> {
            for (EntityCustomNpc n : new EntityCustomNpc[] {a, b}) {
                boolean wandering = n.getMovingGoal() instanceof NpcWanderGoal w && running(n, w) && w.getPartner() == null;
                if (wandering) {
                    worst[0] = Math.max(worst[0], horizontalTo(n, n.getHomePoint()) - 6);
                }
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(worst[0] <= 1.0, "a wander leg left the range by " + worst[0]);
            h.assertTrue(a.interactingEntities.contains(b) && b.interactingEntities.contains(a), "they met");
        });
    }

    /** Stage 2c-2 exit: a back-and-forth patrol; a fight on the way to point 2 does not skip it. */
    private static void exitPathNpcPatrolsAndResumesAfterFight(GameTestHelper h) {
        var npc = pathNpc(h, aggressive(h, -4, 0), 1, TRIANGLE);
        var v = visits(h, npc, TRIANGLE);
        Pig[] pig = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(headingTo(npc, 2) && horizontalTo(npc, centre(h, TRIANGLE[2])) > 3,
                        "precondition: on its way to point 2"))
                .thenExecute(() -> {
                    Vec3 c = h.absoluteVec(offset(0, 0));
                    pig[0] = dummy(h, npc.getX() - c.x, npc.getZ() - c.z + 1.5);
                    npc.setTarget(pig[0]);
                })
                .thenWaitUntil(() -> h.assertTrue(npc.isAttacking(), "precondition: fighting"))
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(startsWith(v, 0, 1) && v.size() == 2, "point 2 not reached before the fight: " + v);
                    pig[0].discard();
                })
                .thenWaitUntil(() -> h.assertTrue(startsWith(v, 0, 1, 2, 1, 0), "patrol: " + v))
                .thenSucceed();
    }

    // ---- 2c-2 review fix: MovingPause pace ----

    /** How many of {@code calls} canUse() checks start the goal. canUse never starts the walk itself. */
    static int starts(Goal goal, int calls) {
        int n = 0;
        for (int i = 0; i < calls; i++) {
            if (goal.canUse()) { n++; }
        }
        return n;
    }

    /**
     * 1.12.2 checked idle goals every 3 ticks, 1.21 every 2: a pausing wanderer starts 1 check in 120 (1.12.2's
     * 1 in 80 per 3 ticks), so it rests as long as in 1.12.2. Expected 100 of 12000 (1 in 80 would give 150).
     */
    private static void pausingWandererStartsAt1122Pace(GameTestHelper h) {
        var npc = standing(h, 0, 0); // MovingState 0: its own goals never walk, so the navigation stays done
        npc.ai.setWalkingRange(10);
        npc.ai.setNpcInteracting(false);
        h.runAfterDelay(10, () -> {
            int n = starts(new NpcWanderGoal(npc), 12000);
            h.assertTrue(n > 60 && n < 125, "wander starts in 12000 checks: " + n);
            h.succeed();
        });
    }

    /** As above for paths: 1 check in 60 (1.12.2's 1 in 40 per 3 ticks). Expected 200 of 12000 (1 in 40: 300). */
    private static void pausingPathNpcStartsAt1122Pace(GameTestHelper h) {
        var npc = pathNpc(h, 0, TRIANGLE);
        npc.ai.setMovingPause(true);
        npc.ai.setMovingType(0); // its own goals never walk, so the navigation stays done
        npc.ai.setReturnToStart(false);
        h.runAfterDelay(10, () -> {
            int n = starts(new NpcMovingPathGoal(npc), 12000);
            h.assertTrue(n > 140 && n < 250, "path starts in 12000 checks: " + n);
            h.succeed();
        });
    }
}
