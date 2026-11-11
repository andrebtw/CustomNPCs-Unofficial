package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;
import static noppes.npcs.gametest.NpcCombatGameTests.npc;
import static noppes.npcs.gametest.NpcMovementGameTests.centre;
import static noppes.npcs.gametest.NpcMovementGameTests.feet;
import static noppes.npcs.gametest.NpcMovementGameTests.horizontalTo;
import static noppes.npcs.gametest.NpcMovementGameTests.pathNpc;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.core.Direction;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.ai.movement.NpcShelterGoal;
import net.minecraft.world.entity.ai.goal.DoorInteractGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import static noppes.npcs.gametest.NpcCombatGameTests.offset;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.registry.NpcEntities;

/** Doors, water, shelter and mounts GameTests (stage 2c-3), in the combat arena. */
public final class NpcWorldGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    /** The arena with {@link NpcMovementGameTests#LONG_TICKS}. */
    static final DeferredRegister<Consumer<GameTestHelper>> LONG =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    /** The arena with {@link NpcMovementGameTests#LONG_TICKS} and {@code mob_griefing} off. */
    static final DeferredRegister<Consumer<GameTestHelper>> NO_GRIEFING =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** The arena at noon, at midnight, and at noon in rain (each its own environment). */
    static final DeferredRegister<Consumer<GameTestHelper>> NOON =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    static final DeferredRegister<Consumer<GameTestHelper>> MIDNIGHT =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    static final DeferredRegister<Consumer<GameTestHelper>> RAIN =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        FUNCTIONS.register("can_swim_off_sinks", () -> NpcWorldGameTests::canSwimOffSinks);
        FUNCTIONS.register("can_swim_on_floats", () -> NpcWorldGameTests::canSwimOnFloats);
        FUNCTIONS.register("non_swimmer_floats_against_wall", () -> NpcWorldGameTests::nonSwimmerFloatsAgainstWall);
        FUNCTIONS.register("avoids_water_sets_water_malus", () -> NpcWorldGameTests::avoidsWaterSetsWaterMalus);
        FUNCTIONS.register("door_interact_1_opens_and_closes", () -> NpcWorldGameTests::doorInteract1OpensAndCloses);
        LONG.register("door_interact_0_breaks_wooden_door", () -> NpcWorldGameTests::doorInteract0BreaksWoodenDoor);
        LONG.register("door_interact_2_is_stopped", () -> NpcWorldGameTests::doorInteract2IsStopped);
        NO_GRIEFING.register("door_breaker_respects_mob_griefing", () -> NpcWorldGameTests::doorBreakerRespectsMobGriefing);
        LONG.register("iron_door_is_neither_opened_nor_broken", () -> NpcWorldGameTests::ironDoorIsNeitherOpenedNorBroken);
        FUNCTIONS.register("open_door_is_passed_without_door_interact", () -> NpcWorldGameTests::openDoorIsPassedWithoutDoorInteract);
        FUNCTIONS.register("door_interact_change_updates_navigation", () -> NpcWorldGameTests::doorInteractChangeUpdatesNavigation);
        FUNCTIONS.register("rebuild_in_doorway_does_not_trap_npc", () -> NpcWorldGameTests::rebuildInDoorwayDoesNotTrapNpc);
        MIDNIGHT.register("night_shelter_seeker_walks_under_cover", () -> NpcWorldGameTests::nightShelterSeekerWalksUnderCover);
        RAIN.register("rain_shelter_seeker_walks_under_cover", () -> NpcWorldGameTests::rainShelterSeekerWalksUnderCover);
        NOON.register("day_shelter_seeker_finds_shade", () -> NpcWorldGameTests::dayShelterSeekerFindsShade);
        NOON.register("day_shelter_npc_avoids_sunlit_path", () -> NpcWorldGameTests::dayShelterNpcAvoidsSunlitPath);
        MIDNIGHT.register("night_shelter_npc_does_not_return_to_exposed_home", () -> NpcWorldGameTests::nightShelterNpcDoesNotReturnToExposedHome);
        NOON.register("night_shelter_npc_returns_by_day", () -> NpcWorldGameTests::nightShelterNpcReturnsByDay);
        MIDNIGHT.register("no_shelter_in_reach_stays", () -> NpcWorldGameTests::noShelterInReachStays);
        MIDNIGHT.register("ai_disabled_npc_seeks_no_shelter", () -> NpcWorldGameTests::aiDisabledNpcSeeksNoShelter);
        FUNCTIONS.register("mount_control_rider_steers_npc", () -> NpcWorldGameTests::mountControlRiderSteersNpc);
        FUNCTIONS.register("no_mount_control_rider_does_not_steer", () -> NpcWorldGameTests::noMountControlRiderDoesNotSteer);
        FUNCTIONS.register("player_rider_never_steers", () -> NpcWorldGameTests::playerRiderNeverSteers);
        FUNCTIONS.register("killed_npc_drops_rider_and_leaves_mount", () -> NpcWorldGameTests::killedNpcDropsRiderAndLeavesMount);
        FUNCTIONS.register("killed_rider_releases_controlled_mount", () -> NpcWorldGameTests::killedRiderReleasesControlledMount);
        MIDNIGHT.register("fighting_npc_does_not_leave_for_shelter", () -> NpcWorldGameTests::fightingNpcDoesNotLeaveForShelter);
        FUNCTIONS.register("riders_rebuild_sets_its_own_navigation", () -> NpcWorldGameTests::ridersRebuildSetsItsOwnNavigation);
        MIDNIGHT.register("exit_default_npc_ignores_doors_shelter_and_riders", () -> NpcWorldGameTests::exitDefaultNpcIgnoresDoorsShelterAndRiders);
    }

    private NpcWorldGameTests() {}

    // ---- water ----

    /** A 3x3 pool of water sources on feet layers 0..depth-1 around the centre, walled with stone as high. */
    static void pool(GameTestHelper h, int depth) {
        for (int y = 0; y < depth; y++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                    h.setBlock(feet(dx, dz).above(y), wall ? Blocks.STONE : Blocks.WATER);
                }
            }
        }
    }

    /** An NPC at the centre column with its feet at relative {@code y}. */
    static EntityCustomNpc npcAtY(GameTestHelper h, double y) {
        var npc = h.spawn(NpcEntities.CUSTOM_NPC.get(), new Vec3(CENTER.getX() + 0.5, y, CENTER.getZ() + 0.5));
        npc.stats.setChanceBlockDamage(0f);
        return npc;
    }

    /** Feet height relative to the test structure. */
    static double relY(GameTestHelper h, EntityCustomNpc npc) {
        return npc.getY() - h.absolutePos(BlockPos.ZERO).getY();
    }

    private static void canSwimOffSinks(GameTestHelper h) {
        pool(h, 3);
        var npc = npcAtY(h, 2.5);
        npc.ai.setCanSwim(false);
        npc.ai.setReturnToStart(false);
        // sinking runs at about 0.025 a tick in water: from 2.5 the bottom is reached near tick 105
        for (int t = 130; t <= 170; t += 10) {
            int tick = t;
            h.runAfterDelay(t, () -> h.assertTrue(relY(h, npc) < 0.6, "sunk at tick " + tick + ": y " + relY(h, npc)));
        }
        h.runAfterDelay(171, h::succeed);
    }

    private static void canSwimOnFloats(GameTestHelper h) {
        pool(h, 3);
        var npc = npcAtY(h, 2.5);
        npc.ai.setReturnToStart(false);
        for (int t = 60; t <= 200; t += 10) {
            int tick = t;
            h.runAfterDelay(t, () -> h.assertTrue(relY(h, npc) > 1.4, "floating at tick " + tick + ": y " + relY(h, npc)));
        }
        h.runAfterDelay(201, h::succeed);
    }

    /**
     * A non-swimmer walking into a pool wall at its own height floats up and climbs out (1.12.2 collidedHorizontally). The walk
     * is driven through the move control with no height change, so no path jump lifts it.
     */
    private static void nonSwimmerFloatsAgainstWall(GameTestHelper h) {
        pool(h, 3);
        var npc = npcAtY(h, 2.5);
        npc.ai.setCanSwim(false);
        npc.ai.setReturnToStart(false);
        h.onEachTick(() -> npc.getMoveControl().setWantedPosition(npc.getX() + 4, npc.getY(), npc.getZ(), 1.0));
        // it floats up the wall and climbs out over it (pool walls at |dx| = 2)
        h.succeedWhen(() -> h.assertTrue(npc.getX() - h.absoluteVec(Vec3.ZERO).x > CENTER.getX() + 3,
                "climbed out of the pool: x " + (npc.getX() - h.absoluteVec(Vec3.ZERO).x) + ", y " + relY(h, npc)));
    }

    private static void avoidsWaterSetsWaterMalus(GameTestHelper h) {
        var npc = npc(h, 0, 0);
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertValueEqual(0.0f, npc.getPathfindingMalus(PathType.WATER), "default malus");
                    npc.ai.setAvoidsWater(true);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    h.assertValueEqual(PathType.WATER.getMalus(), npc.getPathfindingMalus(PathType.WATER), "avoiding malus");
                    npc.ai.setAvoidsWater(false);
                })
                .thenIdle(2)
                .thenExecute(() -> h.assertValueEqual(0.0f, npc.getPathfindingMalus(PathType.WATER), "malus back to 0"))
                .thenSucceed();
    }

    // ---- doors ----

    /** Outside the room, beyond its door. */
    static final BlockPos OUTSIDE = feet(7, 0);

    /**
     * A stone ring two blocks high around the 5x5 interior centred on (0, oz), walls at |dx| = 3 or
     * |dz - oz| = 3. Its only gap is a closed door facing east at (3, oz), or no door when {@code door} is null.
     */
    static void room(GameTestHelper h, Block door, int oz) {
        for (int y = 0; y < 2; y++) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (Math.abs(dx) == 3 || Math.abs(dz) == 3) {
                        h.setBlock(feet(dx, dz + oz).above(y), Blocks.STONE);
                    }
                }
            }
        }
        BlockPos at = feet(3, oz);
        h.setBlock(at, Blocks.AIR);
        h.setBlock(at.above(), Blocks.AIR);
        if (door != null) {
            BlockState lower = door.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST)
                    .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
            h.setBlock(at, lower);
            h.setBlock(at.above(), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        }
    }

    static void room(GameTestHelper h, Block door) {
        room(h, door, 0);
    }

    static boolean doorPresent(GameTestHelper h, int oz) {
        return h.getBlockState(feet(3, oz)).getBlock() instanceof DoorBlock;
    }

    static boolean doorClosed(GameTestHelper h, int oz) {
        BlockState state = h.getBlockState(feet(3, oz));
        return state.getBlock() instanceof DoorBlock && !state.getValue(DoorBlock.OPEN);
    }

    /** A path NPC from the room's centre (0, oz) to (7, oz), with no return walk (its give-up would teleport). */
    static EntityCustomNpc doorWalker(GameTestHelper h, int doorInteract, int oz) {
        var npc = pathNpc(h, 0, feet(0, oz), feet(7, oz));
        npc.ai.setReturnToStart(false);
        npc.ai.setDoorInteract(doorInteract);
        return npc;
    }

    /** Relative x of the NPC from the centre column (the room walls are at 3). */
    static double dx(GameTestHelper h, EntityCustomNpc npc) {
        return npc.getX() - h.absoluteVec(Vec3.ZERO).x - CENTER.getX() - 0.5;
    }

    private static void doorInteract1OpensAndCloses(GameTestHelper h) {
        room(h, Blocks.OAK_DOOR);
        var npc = doorWalker(h, 1, 0);
        Vec3 outside = centre(h, OUTSIDE);
        int[] firstVisit = {-1};
        boolean[] closedAfter = {false};
        int[] tick = {0};
        h.onEachTick(() -> {
            tick[0]++;
            if (firstVisit[0] < 0 && horizontalTo(npc, outside) < 1.5) {
                firstVisit[0] = tick[0];
            }
            if (firstVisit[0] >= 0 && tick[0] - firstVisit[0] <= 60 && doorClosed(h, 0)) {
                closedAfter[0] = true;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(firstVisit[0] >= 0, "reached outside");
            h.assertTrue(closedAfter[0], "the door was closed again within 60 ticks of passing");
        });
    }

    private static void doorInteract0BreaksWoodenDoor(GameTestHelper h) {
        room(h, Blocks.OAK_DOOR);
        var npc = doorWalker(h, 0, 0);
        Vec3 outside = centre(h, OUTSIDE);
        boolean[] reached = {false};
        h.onEachTick(() -> reached[0] |= horizontalTo(npc, outside) < 1.5);
        h.runAfterDelay(200, () -> h.assertTrue(doorPresent(h, 0), "breaking takes 240 ticks: the door still stands at tick 200"));
        h.runAfterDelay(1400, () -> {
            h.assertFalse(doorPresent(h, 0), "the door is broken");
            h.assertTrue(reached[0], "the NPC walked out");
            h.succeed();
        });
    }

    /** Records whether the NPC ever reached the room's wall line (|dx| >= 3). */
    static boolean[] leaves(GameTestHelper h, EntityCustomNpc npc) {
        boolean[] left = {false};
        h.onEachTick(() -> left[0] |= Math.abs(dx(h, npc)) >= 3);
        return left;
    }

    private static void doorInteract2IsStopped(GameTestHelper h) {
        room(h, Blocks.OAK_DOOR);
        var npc = doorWalker(h, 2, 0);
        boolean[] left = leaves(h, npc);
        h.runAfterDelay(1400, () -> {
            h.assertFalse(left[0], "the NPC never got out");
            h.assertTrue(doorClosed(h, 0), "the door stays closed");
            h.succeed();
        });
    }

    private static void doorBreakerRespectsMobGriefing(GameTestHelper h) {
        room(h, Blocks.OAK_DOOR);
        var npc = doorWalker(h, 0, 0);
        boolean[] left = leaves(h, npc);
        h.runAfterDelay(1400, () -> {
            h.assertTrue(doorPresent(h, 0), "mob_griefing off: the door stays");
            h.assertFalse(left[0], "the NPC never got out");
            h.succeed();
        });
    }

    private static void ironDoorIsNeitherOpenedNorBroken(GameTestHelper h) {
        room(h, Blocks.IRON_DOOR, -5);
        room(h, Blocks.IRON_DOOR, 5);
        var breaker = doorWalker(h, 0, -5);
        var opener = doorWalker(h, 1, 5);
        boolean[] breakerLeft = leaves(h, breaker);
        boolean[] openerLeft = leaves(h, opener);
        h.runAfterDelay(1400, () -> {
            h.assertFalse(breakerLeft[0], "DoorInteract 0 stays inside");
            h.assertFalse(openerLeft[0], "DoorInteract 1 stays inside");
            h.assertTrue(doorClosed(h, -5) && doorClosed(h, 5), "both iron doors stand closed");
            h.succeed();
        });
    }

    private static void openDoorIsPassedWithoutDoorInteract(GameTestHelper h) {
        room(h, Blocks.OAK_DOOR);
        BlockPos at = feet(3, 0);
        h.setBlock(at, h.getBlockState(at).setValue(DoorBlock.OPEN, true));
        h.setBlock(at.above(), h.getBlockState(at.above()).setValue(DoorBlock.OPEN, true));
        var npc = doorWalker(h, 2, 0);
        Vec3 outside = centre(h, OUTSIDE);
        h.succeedWhen(() -> h.assertTrue(horizontalTo(npc, outside) < 1.5, "walked out through the open door"));
    }

    private static void doorInteractChangeUpdatesNavigation(GameTestHelper h) {
        var npc = npc(h, 0, 0);
        npc.ai.setDoorInteract(1);
        h.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    h.assertTrue(npc.getNavigation().getNodeEvaluator().canOpenDoors(), "DoorInteract 1 paths through doors");
                    npc.ai.setDoorInteract(2);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    h.assertFalse(npc.getNavigation().getNodeEvaluator().canOpenDoors(), "DoorInteract 2 does not");
                    npc.ai.setDoorInteract(0);
                })
                .thenIdle(5)
                .thenExecute(() -> h.assertTrue(npc.getNavigation().getNodeEvaluator().canOpenDoors(), "DoorInteract 0 does"))
                .thenSucceed();
    }

    private static void rebuildInDoorwayDoesNotTrapNpc(GameTestHelper h) {
        room(h, Blocks.OAK_DOOR);
        var npc = doorWalker(h, 1, 0);
        Vec3 door = centre(h, feet(3, 0));
        Vec3 outside = centre(h, OUTSIDE);
        boolean[] toggled = {false};
        h.onEachTick(() -> {
            if (!toggled[0] && doorPresent(h, 0) && !doorClosed(h, 0) && horizontalTo(npc, door) < 1.0) {
                toggled[0] = true;
                npc.ai.setCanSprint(true); // rebuilds the goals next tick: OpenDoorGoal.stop() closes the door
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(toggled[0], "the rebuild happened in the doorway");
            h.assertTrue(horizontalTo(npc, outside) < 1.5, "walked out after the rebuild");
        });
    }

    // ---- shelter ----

    /**
     * A stone tunnel along +x: interior 3 wide (dz -1..1) and 2 high (feet layers 0-1) from dx 3 to dx 10,
     * walls at dz +-2, roof on layer 2, back closed at dx 11, mouth open at dx 3. Interior cells 4 or more
     * blocks deep get sky light 11 or less: dark (1.12.2 getBlockPathWeight below 0) even by day.
     */
    static void tunnel(GameTestHelper h) {
        for (int dx = 3; dx <= 11; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                h.setBlock(feet(dx, dz).above(2), Blocks.STONE);
                for (int y = 0; y < 2; y++) {
                    if (Math.abs(dz) == 2 || dx == 11) {
                        h.setBlock(feet(dx, dz).above(y), Blocks.STONE);
                    }
                }
            }
        }
    }

    static EntityCustomNpc shelterNpc(GameTestHelper h, int findShelter) {
        var npc = npc(h, 0, 0);
        npc.ai.setFindShelter(findShelter);
        return npc;
    }

    static boolean underCover(GameTestHelper h, EntityCustomNpc npc) {
        return !h.getLevel().canSeeSky(npc.blockPosition());
    }

    static boolean shelterRunning(EntityCustomNpc npc) {
        return npc.goalSelector.getAvailableGoals().stream().anyMatch(w -> w.getGoal() instanceof NpcShelterGoal && w.isRunning());
    }

    static boolean hasGoal(EntityCustomNpc npc, Class<? extends Goal> type) {
        return npc.goalSelector.getAvailableGoals().stream().anyMatch(w -> type.isInstance(w.getGoal()));
    }

    private static void nightShelterSeekerWalksUnderCover(GameTestHelper h) {
        tunnel(h);
        var npc = shelterNpc(h, 0);
        h.succeedWhen(() -> h.assertTrue(underCover(h, npc), "under cover at night: " + npc.blockPosition()));
    }

    private static void rainShelterSeekerWalksUnderCover(GameTestHelper h) {
        tunnel(h);
        var npc = shelterNpc(h, 0);
        h.succeedWhen(() -> h.assertTrue(underCover(h, npc), "under cover in rain: " + npc.blockPosition()));
    }

    /**
     * The shelter search may pick the head-height cell of a spot: the NPC then stands on the floor below it with
     * its head in the dark (1.12.2 the same), so either cell may be the dark one.
     */
    static boolean inDarkSpot(EntityCustomNpc npc) {
        BlockPos pos = npc.blockPosition();
        return npc.getWalkTargetValue(pos) < 0 || npc.getWalkTargetValue(pos.above()) < 0;
    }

    private static void dayShelterSeekerFindsShade(GameTestHelper h) {
        tunnel(h);
        var npc = shelterNpc(h, 1);
        h.succeedWhen(() -> h.assertTrue(underCover(h, npc) && inDarkSpot(npc),
                "in a dark covered spot by day: " + npc.blockPosition() + " weight " + npc.getWalkTargetValue(npc.blockPosition())));
    }

    private static void dayShelterNpcAvoidsSunlitPath(GameTestHelper h) {
        tunnel(h);
        var npc = pathNpc(h, 0, feet(8, 0), feet(-4, 0));
        npc.ai.setFindShelter(1);
        npc.ai.setReturnToStart(false);
        boolean[] exposed = {false};
        int[] tick = {0};
        h.onEachTick(() -> {
            if (++tick[0] >= 40) {
                exposed[0] |= !underCover(h, npc);
            }
        });
        h.runAfterDelay(380, () -> {
            h.assertFalse(exposed[0], "never stepped into the sun");
            h.succeed();
        });
    }

    private static void nightShelterNpcDoesNotReturnToExposedHome(GameTestHelper h) {
        var npc = shelterNpc(h, 0);
        boolean[] ran = {false};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    NpcMovementGameTests.displace(h, npc, 4, 0);
                    h.onEachTick(() -> ran[0] |= NpcMovementGameTests.running(npc, npc.returnGoal));
                })
                .thenIdle(100)
                .thenExecute(() -> h.assertFalse(ran[0], "no return to an exposed home at night"))
                .thenSucceed();
    }

    private static void nightShelterNpcReturnsByDay(GameTestHelper h) {
        var npc = shelterNpc(h, 0);
        boolean[] sheltered = {false};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    NpcMovementGameTests.displace(h, npc, 4, 0);
                    h.onEachTick(() -> sheltered[0] |= shelterRunning(npc));
                })
                .thenWaitUntil(() -> h.assertTrue(npc.isVeryNearAssignedPlace(), "walked home by day"))
                .thenExecute(() -> h.assertFalse(sheltered[0], "no shelter by clear day"))
                .thenSucceed();
    }

    private static void noShelterInReachStays(GameTestHelper h) {
        var npc = shelterNpc(h, 0);
        stays(h, npc);
    }

    /** Asserts the NPC stays within 0.5 of its home over ticks 20-200. */
    static void stays(GameTestHelper h, EntityCustomNpc npc) {
        double[] far = {0};
        int[] tick = {0};
        h.onEachTick(() -> {
            if (++tick[0] >= 20) {
                far[0] = Math.max(far[0], npc.position().distanceTo(npc.getHomePoint()));
            }
        });
        h.runAfterDelay(200, () -> {
            h.assertTrue(far[0] <= 0.5, "stayed home: went " + far[0] + " away");
            h.succeed();
        });
    }

    private static void aiDisabledNpcSeeksNoShelter(GameTestHelper h) {
        tunnel(h);
        var npc = shelterNpc(h, 0);
        npc.ai.setAiDisabled(true);
        h.runAfterDelay(5, () -> h.assertFalse(hasGoal(npc, NpcShelterGoal.class), "AIDisabled: no shelter goal"));
        stays(h, npc);
    }

    // ---- mounts ----

    /** A mount NPC at the centre and a default NPC that climbs on at tick 2. */
    static EntityCustomNpc[] mountWithRider(GameTestHelper h, boolean mountControl, boolean returnToStart) {
        var mount = npc(h, 0, 0);
        mount.ai.setMountControl(mountControl);
        mount.ai.setReturnToStart(returnToStart);
        var rider = npc(h, 0, 2);
        h.runAfterDelay(2, () -> h.assertTrue(rider.startRiding(mount, true, false), "the rider climbed on"));
        return new EntityCustomNpc[] {mount, rider};
    }

    /** Sends the rider's navigation to {@code offset(dx, 0)} on the floor. */
    static void steer(GameTestHelper h, EntityCustomNpc rider, double dx) {
        Vec3 to = h.absoluteVec(offset(dx, 0));
        rider.getNavigation().moveTo(to.x, to.y - 1.0d, to.z, 0, 1.0d);
    }

    private static void mountControlRiderSteersNpc(GameTestHelper h) {
        var pair = mountWithRider(h, true, false);
        Vec3 target = h.absoluteVec(offset(6, 0));
        h.runAfterDelay(20, () -> steer(h, pair[1], 6)); // landed: no path in mid-air
        h.succeedWhen(() -> h.assertTrue(horizontalTo(pair[0], target) < 1.5,
                "the mount was steered to the target: " + horizontalTo(pair[0], target) + " away"));
    }

    private static void noMountControlRiderDoesNotSteer(GameTestHelper h) {
        var pair = mountWithRider(h, false, false);
        Vec3[] start = {null};
        double[] far = {0};
        h.runAfterDelay(20, () -> { // landed: no path in mid-air
            start[0] = pair[0].position();
            steer(h, pair[1], 6);
        });
        h.onEachTick(() -> {
            if (start[0] != null) {
                far[0] = Math.max(far[0], pair[0].position().subtract(start[0]).horizontalDistance());
            }
        });
        h.runAfterDelay(220, () -> {
            h.assertTrue(pair[0].getControllingPassenger() == null, "no controlling passenger without MountControl");
            h.assertTrue(far[0] <= 0.5, "the mount stayed: moved " + far[0]);
            h.succeed();
        });
    }

    private static void playerRiderNeverSteers(GameTestHelper h) {
        var mount = npc(h, 0, 0);
        mount.ai.setMountControl(true);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, offset(0, 2));
        h.runAfterDelay(2, () -> {
            h.assertTrue(player.startRiding(mount, true, false), "the player climbed on");
            h.assertTrue(mount.getControllingPassenger() == null, "a player never controls an NPC");
            h.succeed();
        });
    }

    private static void killedNpcDropsRiderAndLeavesMount(GameTestHelper h) {
        var pig = h.spawn(EntityType.PIG, offset(0, 0));
        pig.setNoAi(true);
        var a = npc(h, 0, 2);
        a.stats.setRespawnTime(100);
        var b = npc(h, 0, -2);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    h.assertTrue(a.startRiding(pig, true, false), "A rides the pig");
                    h.assertTrue(b.startRiding(a, true, false), "B rides A");
                })
                .thenIdle(3)
                .thenExecute(() -> NpcDeathGameTests.kill(h, a))
                .thenIdle(2)
                .thenExecute(() -> {
                    h.assertTrue(a.isKilled(), "precondition: A is a body");
                    h.assertFalse(a.isPassenger(), "the body left the pig");
                    h.assertFalse(b.isPassenger(), "B was dropped");
                    h.assertTrue(a.getPassengers().isEmpty(), "the body carries no one");
                })
                .thenSucceed();
    }

    private static void killedRiderReleasesControlledMount(GameTestHelper h) {
        var pair = mountWithRider(h, true, true);
        EntityCustomNpc mount = pair[0];
        boolean[] killed = {false};
        h.runAfterDelay(20, () -> steer(h, pair[1], 8)); // landed: no path in mid-air
        h.onEachTick(() -> {
            if (!killed[0] && mount.position().distanceTo(mount.getHomePoint()) > 4) {
                killed[0] = true;
                NpcDeathGameTests.kill(h, pair[1]);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(killed[0], "the rider was killed away from home");
            h.assertTrue(mount.isVeryNearAssignedPlace(), "the mount walked home on its own");
        });
    }

    // ---- exit ----

    /** A default NPC at night in a room with a closed wooden door, a default NPC riding it: as in 1.12.2. */
    private static void exitDefaultNpcIgnoresDoorsShelterAndRiders(GameTestHelper h) {
        room(h, Blocks.OAK_DOOR);
        var npc = npc(h, 0, 0);
        var rider = npc(h, 0, 2);
        h.runAfterDelay(2, () -> h.assertTrue(rider.startRiding(npc, true, false), "the rider climbed on"));
        double[] far = {0};
        int[] tick = {0};
        h.onEachTick(() -> {
            if (++tick[0] >= 20) {
                far[0] = Math.max(far[0], npc.position().distanceTo(npc.getHomePoint()));
            }
        });
        h.runAfterDelay(300, () -> {
            h.assertFalse(hasGoal(npc, DoorInteractGoal.class), "no door goal");
            h.assertFalse(hasGoal(npc, NpcShelterGoal.class), "no shelter goal");
            h.assertFalse(npc.getNavigation().getNodeEvaluator().canOpenDoors(), "no paths through closed doors");
            h.assertValueEqual(0.0f, npc.getPathfindingMalus(PathType.WATER), "walks through water");
            h.assertTrue(npc.getControllingPassenger() == null, "the rider does not steer it");
            h.assertTrue(far[0] <= 0.5, "stayed home: went " + far[0] + " away");
            h.assertTrue(doorClosed(h, 0), "the door stands closed");
            h.succeed();
        });
    }

    // ---- review fixes ----

    /** 1.12.2 ran the shelter (PASSIVE) beside the attack (PATHING): a fight is never dropped for shelter. */
    private static void fightingNpcDoesNotLeaveForShelter(GameTestHelper h) {
        tunnel(h);
        var npc = shelterNpc(h, 0);
        var pig = NpcMovementGameTests.dummy(h, -4, 0);
        boolean[] sheltered = {false};
        int[] tick = {0};
        h.onEachTick(() -> {
            if (++tick[0] == 3) {
                npc.setTarget(pig);
            }
            if (tick[0] >= 10 && npc.isAttacking()) { // past the switch-over: a walk begun before the fight stops
                sheltered[0] |= shelterRunning(npc);
            }
        });
        h.runAfterDelay(300, () -> {
            h.assertTrue(npc.isAttacking(), "precondition: still fighting");
            h.assertFalse(sheltered[0], "the shelter goal never ran during the fight");
            h.succeed();
        });
    }

    /**
     * A steering rider's rebuild (e.g. the first one after a world load, still mounted) sets its own
     * navigation, not the mount's (Mob.getNavigation() returns the mount's while steering).
     */
    private static void ridersRebuildSetsItsOwnNavigation(GameTestHelper h) {
        var mount = npc(h, 0, 0);
        mount.ai.setMountControl(true);
        var rider = npc(h, 0, 2);
        rider.ai.setDoorInteract(1);
        h.assertTrue(rider.startRiding(mount, true, false), "mounted before the first goal build");
        h.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    h.assertTrue(rider.getControlledVehicle() == mount, "precondition: the rider steers");
                    rider.stopRiding();
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    h.assertTrue(rider.getNavigation().getNodeEvaluator().canOpenDoors(), "the rider (DoorInteract 1) paths through doors");
                    h.assertFalse(mount.getNavigation().getNodeEvaluator().canOpenDoors(), "the mount (DoorInteract 2) does not");
                })
                .thenSucceed();
    }
}
