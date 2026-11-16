package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;
import static noppes.npcs.gametest.NpcMovementGameTests.feet;
import static noppes.npcs.gametest.NpcWorldGameTests.npcAtY;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RestrictSunGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.PathType;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.ai.control.NpcFlyingMoveControl;
import noppes.npcs.ai.control.NpcFlyingNavigation;
import noppes.npcs.ai.movement.NpcShelterGoal;
import noppes.npcs.ai.movement.NpcWaterNavGoal;
import noppes.npcs.entity.EntityCustomNpc;

/** Flying and swimming GameTests (stage 2c-4), in the combat arena. */
public final class NpcFlightGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    static final DeferredRegister<Consumer<GameTestHelper>> LONG =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        FUNCTIONS.register("movement_type_swaps_navigation", () -> NpcFlightGameTests::movementTypeSwapsNavigation);
        FUNCTIONS.register("navigation_survives_unrelated_rebuild", () -> NpcFlightGameTests::navigationSurvivesUnrelatedRebuild);
        FUNCTIONS.register("flyer_and_swimmer_get_no_ground_goals", () -> NpcFlightGameTests::flyerAndSwimmerGetNoGroundGoals);
        FUNCTIONS.register("swimmer_breathes_and_ignores_currents", () -> NpcFlightGameTests::swimmerBreathesAndIgnoresCurrents);
        FUNCTIONS.register("flyer_hovers", () -> NpcFlightGameTests::flyerHovers);
        FUNCTIONS.register("swimmer_sinks_slowly_out_of_water", () -> NpcFlightGameTests::swimmerSinksSlowlyOutOfWater);
        FUNCTIONS.register("flyer_takes_no_fall_damage", () -> NpcFlightGameTests::flyerTakesNoFallDamage);
        FUNCTIONS.register("flying_npc_loaded_keeps_hovering", () -> NpcFlightGameTests::flyingNpcLoadedKeepsHovering);
        FUNCTIONS.register("npc_does_not_climb_ladder", () -> NpcFlightGameTests::npcDoesNotClimbLadder);
        LONG.register("swimmer_breathes_underwater", () -> NpcFlightGameTests::swimmerBreathesUnderwater);
        LONG.register("swimmer_swims_to_point_in_water", () -> NpcFlightGameTests::swimmerSwimsToPointInWater);
        LONG.register("swimmer_wanderer_stays_in_water", () -> NpcFlightGameTests::swimmerWandererStaysInWater);
        FUNCTIONS.register("swimmer_on_land_stays_put", () -> NpcFlightGameTests::swimmerOnLandStaysPut);
        LONG.register("flyer_flies_to_mid_air_point", () -> NpcFlightGameTests::flyerFliesToMidAirPoint);
        LONG.register("flying_wanderer_stays_aloft_within_range", () -> NpcFlightGameTests::flyingWandererStaysAloftWithinRange);
        FUNCTIONS.register("flying_wander_height_below_roof_for_target_on_top", () -> NpcFlightGameTests::flyingWanderHeightBelowRoofForTargetOnTop);
        FUNCTIONS.register("flying_wander_height_below_roof_for_target_inside", () -> NpcFlightGameTests::flyingWanderHeightBelowRoofForTargetInside);
        FUNCTIONS.register("flying_wander_height_kept_in_open_sky", () -> NpcFlightGameTests::flyingWanderHeightKeptInOpenSky);
        FUNCTIONS.register("flying_wander_target_on_wall_top_is_refused", () -> NpcFlightGameTests::flyingWanderTargetOnWallTopIsRefused);
        FUNCTIONS.register("flying_wander_height_floor_above_wanted_wins", () -> NpcFlightGameTests::flyingWanderHeightFloorAboveWantedWins);
        FUNCTIONS.register("flying_wander_height_clears_hill", () -> NpcFlightGameTests::flyingWanderHeightClearsHill);
        LONG.register("flying_wanderer_stays_inside_low_room", () -> NpcFlightGameTests::flyingWandererStaysInsideLowRoom);
        FUNCTIONS.register("killed_flyer_falls_and_respawn_flies_again", () -> NpcFlightGameTests::killedFlyerFallsAndRespawnFliesAgain);
        LONG.register("flying_wanderer_under_low_ceiling_is_unharmed", () -> NpcFlightGameTests::flyingWandererUnderLowCeilingIsUnharmed);
        FUNCTIONS.register("flying_npc_returns_home", () -> NpcFlightGameTests::flyingNpcReturnsHome);
        FUNCTIONS.register("flying_npc_hits_ground_target", () -> NpcFlightGameTests::flyingNpcHitsGroundTarget);
        FUNCTIONS.register("switching_flyer_to_ground_lands", () -> NpcFlightGameTests::switchingFlyerToGroundLands);
        LONG.register("type_switch_mid_walk_keeps_walking", () -> NpcFlightGameTests::typeSwitchMidWalkKeepsWalking);
        FUNCTIONS.register("exit_default_npc_stays_grounded", () -> NpcFlightGameTests::exitDefaultNpcStaysGrounded);
    }

    /** An NPC with MovementType 1 (ReturnToStart off) with its feet at relative {@code relY}. */
    static EntityCustomNpc flyer(GameTestHelper h, double relY) {
        var npc = npcAtY(h, relY);
        npc.ai.setMovementType(1);
        npc.ai.setReturnToStart(false);
        return npc;
    }

    /** Water source blocks at feet layers 0-2 for |dx|, |dz| up to 4, stone walls at 5. */
    static void lake(GameTestHelper h) {
        for (int y = 0; y < 3; y++) {
            for (int dx = -5; dx <= 5; dx++) {
                for (int dz = -5; dz <= 5; dz++) {
                    boolean wall = Math.abs(dx) == 5 || Math.abs(dz) == 5;
                    h.setBlock(feet(dx, dz).above(y), wall ? Blocks.STONE : Blocks.WATER);
                }
            }
        }
    }

    private static void movementTypeSwapsNavigation(GameTestHelper h) {
        var npc = npcAtY(h, 0);
        npc.ai.setReturnToStart(false);
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(npc.getNavigation() instanceof GroundPathNavigation, "ground navigation");
                    h.assertTrue(npc.getMoveControl().getClass() == MoveControl.class, "plain move control");
                    npc.setPos(h.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 0, 16.5)));
                    var path = npc.getNavigation().createPath(h.absolutePos(feet(0, 0)).offset(20, 0, 0).west(15), 0);
                    h.assertTrue(path != null && path.canReach(), "ground path 20 blocks away");
                    npc.ai.setMovementType(1);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(npc.getNavigation() instanceof NpcFlyingNavigation, "flying navigation");
                    h.assertTrue(npc.getMoveControl().getClass() == NpcFlyingMoveControl.class, "flying move control");
                    npc.setPos(h.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 3, 16.5)));
                    var path = npc.getNavigation().createPath(h.absolutePos(feet(0, 0)).offset(20, 3, 0).west(15), 0);
                    h.assertTrue(path != null && path.canReach(), "flying path 20 blocks away");
                    npc.ai.setMovementType(2);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(npc.getNavigation() instanceof WaterBoundPathNavigation, "water navigation");
                    h.assertTrue(npc.getMoveControl().getClass() == NpcFlyingMoveControl.class, "swimmer move control");
                    npc.ai.setMovementType(0);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(npc.getNavigation() instanceof GroundPathNavigation, "ground navigation again");
                    h.assertTrue(npc.getMoveControl().getClass() == MoveControl.class, "plain move control again");
                })
                .thenSucceed();
    }

    private static void navigationSurvivesUnrelatedRebuild(GameTestHelper h) {
        var npc = flyer(h, 3);
        var nav = new net.minecraft.world.entity.ai.navigation.PathNavigation[1];
        h.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    nav[0] = npc.getNavigation();
                    h.assertTrue(nav[0] instanceof NpcFlyingNavigation, "flying navigation");
                    npc.ai.setWalkingRange(7);
                })
                .thenIdle(4)
                .thenExecute(() -> h.assertTrue(npc.getNavigation() == nav[0], "same navigation instance"))
                .thenSucceed();
    }

    private static void flyerAndSwimmerGetNoGroundGoals(GameTestHelper h) {
        var flying = flyer(h, 3);
        var swimming = npcAtY(h, 3);
        swimming.ai.setReturnToStart(false);
        swimming.ai.setMovementType(2);
        for (var npc : new EntityCustomNpc[] {flying, swimming}) {
            npc.ai.setDoorInteract(1);
            npc.ai.setFindShelter(1);
        }
        h.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    for (var npc : new EntityCustomNpc[] {flying, swimming}) {
                        var goals = npc.goalSelector.getAvailableGoals();
                        h.assertFalse(goals.stream().anyMatch(g -> g.getGoal() instanceof NpcWaterNavGoal), "no water goal");
                        h.assertFalse(goals.stream().anyMatch(g -> g.getGoal() instanceof OpenDoorGoal), "no door goal");
                        h.assertFalse(goals.stream().anyMatch(g -> g.getGoal() instanceof RestrictSunGoal), "no restrict-sun goal");
                        h.assertValueEqual(1L, goals.stream().filter(g -> g.getGoal() instanceof NpcShelterGoal).count(),
                                "one shelter goal");
                    }
                })
                .thenSucceed();
    }

    private static void swimmerBreathesAndIgnoresCurrents(GameTestHelper h) {
        var swimmer = npcAtY(h, 3);
        swimmer.ai.setMovementType(2);
        swimmer.ai.setAvoidsWater(true);
        swimmer.stats.setCanDrown(true);
        var walker = npcAtY(h, 0);
        walker.ai.setAvoidsWater(true);
        walker.stats.setCanDrown(true);
        h.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    h.assertTrue(swimmer.canBreatheUnderwater(), "swimmer breathes");
                    h.assertValueEqual(0.0f, swimmer.getPathfindingMalus(PathType.WATER), "swimmer water malus");
                    h.assertFalse(walker.canBreatheUnderwater(), "walker drowns");
                    h.assertTrue(walker.isPushedByFluid(), "walker is pushed");
                    h.assertTrue(swimmer.isPushedByFluid(net.neoforged.neoforge.common.NeoForgeMod.LAVA_TYPE.value()), "swimmer is pushed by lava");
                    h.assertFalse(swimmer.isPushedByFluid(net.neoforged.neoforge.common.NeoForgeMod.WATER_TYPE.value()), "swimmer ignores water currents");
                    h.assertValueEqual(PathType.WATER.getMalus(), walker.getPathfindingMalus(PathType.WATER), "walker water malus");
                })
                .thenSucceed();
    }

    private static void flyerHovers(GameTestHelper h) {
        var npc = flyer(h, 4);
        for (int t = 20; t <= 200; t += 5) {
            int tick = t;
            h.runAfterDelay(t, () -> h.assertTrue(NpcWorldGameTests.relY(h, npc) >= 3.5,
                    "hovering at tick " + tick + ": y " + NpcWorldGameTests.relY(h, npc)));
        }
        h.runAfterDelay(201, h::succeed);
    }

    private static void swimmerSinksSlowlyOutOfWater(GameTestHelper h) {
        var npc = npcAtY(h, 4);
        npc.ai.setMovementType(2);
        npc.ai.setReturnToStart(false);
        double[] y5 = new double[1];
        h.runAfterDelay(5, () -> y5[0] = NpcWorldGameTests.relY(h, npc));
        h.runAfterDelay(10, () -> {
            double drop = y5[0] - NpcWorldGameTests.relY(h, npc);
            h.assertTrue(Math.abs(drop - 0.75) <= 0.05, "drop over 5 ticks " + drop);
        });
        h.runAfterDelay(40, () -> {
            h.assertTrue(NpcWorldGameTests.relY(h, npc) <= 0.1, "on the floor: y " + NpcWorldGameTests.relY(h, npc));
            h.succeed();
        });
    }

    private static void flyerTakesNoFallDamage(GameTestHelper h) {
        var flying = flyer(h, 12);
        var control = npcAtY(h, 12);
        control.setPos(control.getX() + 4, control.getY(), control.getZ());
        control.ai.setReturnToStart(false);
        // health regenerates, so the lowest value seen is what counts
        float[] lowest = {Float.MAX_VALUE, Float.MAX_VALUE};
        double[] farthest = {0};
        h.onEachTick(() -> {
            var npcs = new EntityCustomNpc[] {flying, control};
            for (int i = 0; i < 2; i++) {
                var npc = npcs[i];
                lowest[i] = Math.min(lowest[i], npc.getHealth());
                if (!npc.onGround()) {
                    npc.setDeltaMovement(npc.getDeltaMovement().x, -1.5, npc.getDeltaMovement().z);
                }
            }
            farthest[0] = Math.max(farthest[0], flying.fallDistance);
        });
        h.runAfterDelay(60, () -> {
            h.assertTrue(lowest[0] >= flying.getMaxHealth(), "flyer never hurt: " + lowest[0]);
            h.assertValueEqual(0.0, farthest[0], "flyer fall distance");
            h.assertTrue(lowest[1] < control.getMaxHealth(), "control hurt: " + lowest[1]);
            h.succeed();
        });
    }

    private static void flyingNpcLoadedKeepsHovering(GameTestHelper h) {
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putInt("MovementType", 1);
        tag.putBoolean("ReturnToStart", false);
        var npc = NpcGameTests.loadNpc(h, tag);
        npc.setPos(h.absoluteVec(new net.minecraft.world.phys.Vec3(CENTER.getX() + 0.5, 4, CENTER.getZ() + 0.5)));
        h.getLevel().addFreshEntity(npc);
        npc.setPersistenceRequired();
        for (int t = 1; t <= 60; t++) {
            int tick = t;
            h.runAfterDelay(t, () -> {
                h.assertTrue(NpcWorldGameTests.relY(h, npc) >= 3.5,
                        "hovering at tick " + tick + ": y " + NpcWorldGameTests.relY(h, npc));
                if (tick >= 3) {
                    h.assertTrue(npc.getNavigation() instanceof NpcFlyingNavigation, "flying navigation at tick " + tick);
                }
            });
        }
        h.runAfterDelay(61, h::succeed);
    }

    private static void flyerFliesToMidAirPoint(GameTestHelper h) {
        var target = feet(4, 0).above(3);
        var npc = NpcMovementGameTests.pathNpc(h, 0, feet(-4, 0), target);
        npc.ai.setMovementType(1);
        npc.ai.setReturnToStart(false);
        var goal = NpcMovementGameTests.centre(h, target);
        h.onEachTick(() -> {
            if (npc.position().distanceTo(goal) <= 1.5) {
                h.succeed();
            }
        });
    }

    private static void npcDoesNotClimbLadder(GameTestHelper h) {
        for (int y = 0; y < 4; y++) {
            h.setBlock(feet(3, 0).above(y), Blocks.STONE);
            h.setBlock(feet(2, 0).above(y), Blocks.LADDER.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LadderBlock.FACING, net.minecraft.core.Direction.WEST));
        }
        var npc = NpcMovementGameTests.pathNpc(h, 0, feet(0, 0), feet(3, 0).above(4));
        npc.ai.setReturnToStart(false);
        for (int t = 5; t <= 300; t += 5) {
            int tick = t;
            h.runAfterDelay(t, () -> h.assertTrue(NpcWorldGameTests.relY(h, npc) < 1.5,
                    "stayed low at tick " + tick + ": y " + NpcWorldGameTests.relY(h, npc)));
        }
        h.runAfterDelay(301, h::succeed);
    }

    private static void swimmerBreathesUnderwater(GameTestHelper h) {
        lake(h);
        var swimmer = npcAtY(h, 0);
        swimmer.ai.setMovementType(2);
        swimmer.ai.setReturnToStart(false);
        var ground = npcAtY(h, 0);
        ground.setPos(ground.getX() + 3, ground.getY(), ground.getZ());
        ground.ai.setCanSwim(false);
        ground.ai.setReturnToStart(false);
        // health regenerates, so the lowest value seen is what counts
        float[] lowest = {Float.MAX_VALUE};
        h.onEachTick(() -> lowest[0] = Math.min(lowest[0], swimmer.getHealth()));
        h.runAfterDelay(400, () -> {
            h.assertTrue(swimmer.isUnderWater(), "swimmer is under water");
            h.assertValueEqual(swimmer.getMaxAirSupply(), swimmer.getAirSupply(), "swimmer air supply");
            h.assertTrue(lowest[0] >= swimmer.getMaxHealth(), "swimmer never hurt: " + lowest[0]);
            h.assertTrue(ground.getAirSupply() < ground.getMaxAirSupply(), "ground NPC air supply " + ground.getAirSupply());
            h.succeed();
        });
    }

    private static void swimmerSwimsToPointInWater(GameTestHelper h) {
        lake(h);
        var target = feet(3, 3).above(1);
        var swimmer = h.spawn(noppes.npcs.registry.NpcEntities.CUSTOM_NPC.get(),
                new net.minecraft.world.phys.Vec3(CENTER.getX() + 0.5 - 3, 1, CENTER.getZ() + 0.5 - 3));
        swimmer.stats.setChanceBlockDamage(0f);
        swimmer.ai.setMovementType(2);
        swimmer.ai.setReturnToStart(false);
        // two points: NpcMovingPathGoal ignores a one-point path
        NpcMovementGameTests.pathNpc(h, swimmer, 0, feet(-3, -3).above(1), target);
        var goal = NpcMovementGameTests.centre(h, target);
        h.onEachTick(() -> {
            if (swimmer.position().distanceTo(goal) <= 1.5) {
                h.succeed();
            } else if (h.getTick() >= 400) {
                h.fail("swimmer not at the point by tick 400: " + h.relativeVec(swimmer.position()));
            }
        });
    }

    private static void swimmerWandererStaysInWater(GameTestHelper h) {
        lake(h);
        var swimmer = npcAtY(h, 1);
        swimmer.ai.setMovementType(2);
        swimmer.ai.setMovingType(1);
        swimmer.ai.setWalkingRange(4);
        var start = swimmer.position();
        boolean[] moved = {false};
        for (int t = 40; t <= 1400; t += 20) {
            int tick = t;
            h.runAfterDelay(t, () -> {
                h.assertTrue(swimmer.isInWater(), "in water at tick " + tick + ": " + swimmer.position());
                double dx = swimmer.getX() - start.x;
                double dz = swimmer.getZ() - start.z;
                if (Math.sqrt(dx * dx + dz * dz) > 1) {
                    moved[0] = true;
                }
            });
        }
        h.runAfterDelay(1401, () -> {
            h.assertTrue(moved[0], "wandered more than 1 block from spawn");
            h.succeed();
        });
    }

    private static void swimmerOnLandStaysPut(GameTestHelper h) {
        var swimmer = npcAtY(h, 0);
        swimmer.ai.setMovementType(2);
        var start = swimmer.position();
        float[] lowest = {Float.MAX_VALUE};
        h.onEachTick(() -> lowest[0] = Math.min(lowest[0], swimmer.getHealth()));
        for (int t = 20; t <= 300; t += 20) {
            int tick = t;
            h.runAfterDelay(t, () -> {
                double dx = swimmer.getX() - start.x;
                double dz = swimmer.getZ() - start.z;
                h.assertTrue(Math.sqrt(dx * dx + dz * dz) <= 0.5, "stayed put at tick " + tick);
                h.assertTrue(NpcWorldGameTests.relY(h, swimmer) <= 0.1, "on the floor at tick " + tick);
                h.assertTrue(lowest[0] >= swimmer.getMaxHealth(), "health full at tick " + tick + ": " + lowest[0]);
            });
        }
        h.runAfterDelay(301, h::succeed);
    }

    private static void flyingWandererStaysAloftWithinRange(GameTestHelper h) {
        var npc = npcAtY(h, 0);
        npc.ai.setMovementType(1);
        npc.ai.setMovingType(1);
        npc.ai.setWalkingRange(6);
        npc.ai.setMovingPause(false); // with pauses it wanders only 2-3 times in 1400 ticks: too few rolls to rely on
        var start = npc.position();
        double homeY = NpcWorldGameTests.relY(h, npc);
        double[] highest = {-Double.MAX_VALUE};
        float[] lowest = {Float.MAX_VALUE};
        h.onEachTick(() -> {
            lowest[0] = Math.min(lowest[0], npc.getHealth());
            highest[0] = Math.max(highest[0], NpcWorldGameTests.relY(h, npc));
        });
        for (int t = 40; t <= 1400; t += 10) {
            int tick = t;
            h.runAfterDelay(t, () -> {
                double dx = npc.getX() - start.x;
                double dz = npc.getZ() - start.z;
                // flyers carry momentum past their target (impulse + 0.91 air friction)
                h.assertTrue(Math.sqrt(dx * dx + dz * dz) <= 6 + 2, "within range at tick " + tick + ": rel " + h.relativeVec(npc.position()) + " start " + h.relativeVec(start) + " horiz " + Math.sqrt(dx * dx + dz * dz));
                h.assertTrue(NpcWorldGameTests.relY(h, npc) <= homeY + 4.5 + 1.5,
                        "not too high at tick " + tick + ": y " + NpcWorldGameTests.relY(h, npc));
                h.assertTrue(lowest[0] >= npc.getMaxHealth(), "full health at tick " + tick + ": " + lowest[0]);
            });
        }
        h.runAfterDelay(1401, () -> {
            h.assertTrue(highest[0] >= homeY + 1.5, "rose to at least 1.5 above home: " + highest[0]);
            h.succeed();
        });
    }

    private static void flyingWandererUnderLowCeilingIsUnharmed(GameTestHelper h) {
        // wider than WalkingRange 8 plus overshoot, so the NPC cannot fly out from under it
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                h.setBlock(feet(dx, dz).above(3), Blocks.STONE);
            }
        }
        var npc = npcAtY(h, 0);
        npc.ai.setMovementType(1);
        npc.ai.setMovingType(1);
        npc.ai.setWalkingRange(8);
        float[] lowest = {Float.MAX_VALUE};
        var start = npc.position();
        boolean[] moved = {false};
        h.onEachTick(() -> {
            lowest[0] = Math.min(lowest[0], npc.getHealth());
            moved[0] |= npc.position().distanceTo(start) > 1;
        });
        for (int t = 40; t <= 1400; t += 10) {
            int tick = t;
            h.runAfterDelay(t, () -> {
                double dx = npc.getX() - start.x;
                double dz = npc.getZ() - start.z;
                h.assertTrue(Math.sqrt(dx * dx + dz * dz) <= 8 + 2, "within range at tick " + tick + ": rel " + h.relativeVec(npc.position()));
                h.assertTrue(lowest[0] >= npc.getMaxHealth(), "full health at tick " + tick + ": " + lowest[0]);
                h.assertFalse(npc.isInWall(), "not in a wall at tick " + tick);
                h.assertTrue(NpcWorldGameTests.relY(h, npc) < 3, "below the ceiling at tick " + tick + ": rel " + h.relativeVec(npc.position()));
            });
        }
        h.runAfterDelay(1401, () -> {
            h.assertTrue(moved[0], "moved more than 1 block from spawn");
            h.succeed();
        });
    }

    /**
     * Guard only (the barrier lid and a +-11 roof already bound it; the deterministic wander-height tests
     * above are the ones that catch the roof scan). A 3-high room (ceiling at feet layer 3, |dx|, |dz| up to 11,
     * open sides) around a WalkingRange 8 wanderer (targets and overshoot stay inside it): it must not path out and over the roof for a height above it.
     */
    private static void flyingWandererStaysInsideLowRoom(GameTestHelper h) {
        for (int dx = -11; dx <= 11; dx++) {
            for (int dz = -11; dz <= 11; dz++) {
                h.setBlock(feet(dx, dz).above(3), Blocks.STONE);
            }
        }
        var npc = npcAtY(h, 0);
        npc.ai.setMovementType(1);
        npc.ai.setMovingType(1);
        npc.ai.setMovingPause(false);
        npc.ai.setWalkingRange(8);
        var start = npc.position();
        float[] lowest = {Float.MAX_VALUE};
        h.onEachTick(() -> {
            lowest[0] = Math.min(lowest[0], npc.getHealth());
            if (h.getTick() < 40) {
                return;
            }
            double dx = npc.getX() - start.x;
            double dz = npc.getZ() - start.z;
            if (Math.abs(dx) <= 11 && Math.abs(dz) <= 11) {
                h.assertTrue(NpcWorldGameTests.relY(h, npc) < 3,
                        "under the roof at tick " + h.getTick() + ": rel " + h.relativeVec(npc.position()));
            }
            h.assertTrue(Math.sqrt(dx * dx + dz * dz) <= 13, "near home at tick " + h.getTick() + ": rel " + h.relativeVec(npc.position()));
            h.assertTrue(lowest[0] >= npc.getMaxHealth(), "full health at tick " + h.getTick() + ": " + lowest[0]);
        });
        h.runAfterDelay(1401, h::succeed);
    }

    /** The flying wander height (NaN: refused) of a target in the column at (dx, 0), home at the centre, bbHeight 1.8. */
    private static double wanderY(GameTestHelper h, int dx, double targetRelY, float roll, int range) {
        var base = h.absolutePos(feet(dx, 0));
        var home = h.absolutePos(feet(0, 0));
        var target = new net.minecraft.world.phys.Vec3(base.getX() + 0.5, base.getY() + targetRelY, base.getZ() + 0.5);
        return noppes.npcs.ai.movement.NpcWanderGoal.flyingWanderY(h.getLevel(), target, home.getX() + 0.5,
                home.getY(), home.getZ() + 0.5, 1.8f, roll, range) - base.getY();
    }

    /** Round 2: a target ON TOP of a roof still gets a height below it (the scan starts at home, not the target). */
    private static void flyingWanderHeightBelowRoofForTargetOnTop(GameTestHelper h) {
        h.setBlock(feet(0, 0).above(3), Blocks.STONE);
        double y = wanderY(h, 0, 4, 1f, 10);
        h.assertTrue(y <= 3 - 1.8 + 1.0e-4 && y >= 0, "capped below the roof: rel " + y);
        h.succeed();
    }

    /** Guard: a target inside the room is capped below the roof (the pre-round-2 behaviour). */
    private static void flyingWanderHeightBelowRoofForTargetInside(GameTestHelper h) {
        h.setBlock(feet(0, 0).above(3), Blocks.STONE);
        double y = wanderY(h, 0, 1, 1f, 10);
        h.assertTrue(y <= 3 - 1.8 + 1.0e-4 && y >= 0, "capped below the roof: rel " + y);
        h.succeed();
    }

    /**
     * Open sky is kept as rolled. The arena's barrier lid (rel y 6) would cap a height of 6 (top = floor(6 + 1.8)),
     * so the roll is 0.5 x range 8 = rel 3, whose scan top (rel 4) stays under it.
     */
    private static void flyingWanderHeightKeptInOpenSky(GameTestHelper h) {
        h.assertValueEqual(3.0, wanderY(h, 0, 0, 0.5f, 8), "open sky: home + 3");
        h.succeed();
    }

    /** A room (stone roof at layer 3 over |d| <= 3, walls at |d| = 3, layers 0-2) around the centre home. */
    private static void room(GameTestHelper h) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                h.setBlock(feet(dx, dz).above(3), Blocks.STONE);
                if (Math.abs(dx) == 3 || Math.abs(dz) == 3) {
                    for (int y = 0; y < 3; y++) {
                        h.setBlock(feet(dx, dz).above(y), Blocks.STONE);
                    }
                }
            }
        }
    }

    /** Round 3: a target on top of a wall column (solid to the roof) is refused, never on or above the roof. */
    private static void flyingWanderTargetOnWallTopIsRefused(GameTestHelper h) {
        room(h);
        for (float roll : new float[] {0f, 1f}) {
            double y = wanderY(h, 3, 4, roll, 10);
            h.assertTrue(Double.isNaN(y) || y + 1.8 <= 3 + 1.0e-4, "refused or under the roof (roll " + roll + "): " + y);
        }
        h.assertTrue(Double.isNaN(wanderY(h, 3, 4, 0f, 10)), "refused at roll 0");
        h.assertTrue(Double.isNaN(wanderY(h, 3, 4, 1f, 10)), "refused at roll 1");
        // guard: a target inside the room is still capped under the roof, not refused
        double inside = wanderY(h, 1, 1, 1f, 10);
        h.assertTrue(inside <= 3 - 1.8 + 1.0e-4 && inside >= 0, "inside the room: rel " + inside);
        h.succeed();
    }

    /** A hill taller than the rolled height and no roof: the floor wins (max(floor, wanted)). */
    private static void flyingWanderHeightFloorAboveWantedWins(GameTestHelper h) {
        h.setBlock(feet(2, 0), Blocks.STONE);
        h.assertValueEqual(1.0, wanderY(h, 2, 1, 0f, 10), "on top of the 1-high hill");
        h.succeed();
    }

    /** A 2-high hill in the target column: the height is on top of it, and a roof above it still caps. */
    private static void flyingWanderHeightClearsHill(GameTestHelper h) {
        for (int y = 0; y < 2; y++) {
            h.setBlock(feet(2, 0).above(y), Blocks.STONE);
        }
        double low = wanderY(h, 2, 2, 0f, 10);
        h.assertTrue(low >= 2, "on top of the hill, not inside it: rel " + low);
        h.setBlock(feet(2, 0).above(5), Blocks.STONE);
        double high = wanderY(h, 2, 2, 1f, 10);
        h.assertTrue(high <= 5 - 1.8 + 1.0e-4 && high >= 2, "between the hill and the roof: rel " + high);
        h.succeed();
    }

    private static void killedFlyerFallsAndRespawnFliesAgain(GameTestHelper h) {
        var npc = flyer(h, 4);
        npc.stats.setRespawnTime(1000); // the body must not respawn on its own; reset() below does it
        h.runAfterDelay(2, () -> NpcDeathGameTests.kill(h, npc));
        h.runAfterDelay(62, () -> {
            h.assertTrue(npc.isKilled(), "still a body");
            h.assertTrue(NpcWorldGameTests.relY(h, npc) <= 0.1, "body on the floor: rel y " + NpcWorldGameTests.relY(h, npc));
            h.assertFalse(npc.canFly(), "a body cannot fly");
        });
        h.runAfterDelay(63, () -> {
            npc.reset();
            h.assertFalse(npc.isKilled(), "respawned");
            h.assertTrue(npc.canFly(), "flies again after respawn");
            h.succeed();
        });
    }

    private static void flyingNpcReturnsHome(GameTestHelper h) {
        var npc = npcAtY(h, 0);
        npc.ai.setMovementType(1);
        h.runAfterDelay(10, () -> npc.setPos(h.absoluteVec(
                new net.minecraft.world.phys.Vec3(CENTER.getX() + 0.5 + 6, 3, CENTER.getZ() + 0.5))));
        int[] home = {-1};
        h.onEachTick(() -> {
            if (home[0] < 0 && h.getTick() > 10 && npc.isVeryNearAssignedPlace()) {
                home[0] = (int) h.getTick();
            }
            if (home[0] >= 0 && h.getTick() >= home[0] + 40) {
                h.assertTrue(npc.isVeryNearAssignedPlace(), "still home: " + npc.position());
                h.succeed();
            }
            if (h.getTick() > 310) {
                h.fail("never got home: " + npc.position());
            }
        });
    }

    private static void flyingNpcHitsGroundTarget(GameTestHelper h) {
        var npc = NpcCombatGameTests.aggressive(h, 0, 0);
        npc.ai.setMovementType(1);
        npc.setPos(npc.getX(), npc.getY() + 3, npc.getZ()); // rel y 4, before its first tick
        var pig = NpcRangedGameTests.pig(h, 4, 0);
        h.onEachTick(() -> {
            if (npc.getTarget() == null && npc.isAlive()) {
                npc.setTarget(pig);
            }
            if (pig.getHealth() < pig.getMaxHealth() || !pig.isAlive()) {
                h.succeed();
            }
        });
        h.runAfterDelay(300, () -> h.fail("pig never hurt; npc at " + npc.position() + ", target " + npc.getTarget()));
    }

    private static void switchingFlyerToGroundLands(GameTestHelper h) {
        var npc = flyer(h, 4);
        h.runAfterDelay(40, () -> {
            h.assertTrue(NpcWorldGameTests.relY(h, npc) >= 3.5, "still hovering before the switch");
            npc.ai.setMovementType(0);
        });
        h.runAfterDelay(80, () -> {
            h.assertTrue(NpcWorldGameTests.relY(h, npc) <= 0.1, "landed: y " + NpcWorldGameTests.relY(h, npc));
            h.assertTrue(npc.getNavigation() instanceof GroundPathNavigation, "ground navigation");
            h.succeed();
        });
    }

    private static void typeSwitchMidWalkKeepsWalking(GameTestHelper h) {
        var npc = NpcMovementGameTests.pathNpc(h, 0, NpcMovementGameTests.TRIANGLE);
        npc.ai.setReturnToStart(false);
        int[] atSwitch = new int[1];
        int[] advances = new int[1];
        int[] last = new int[1];
        h.onEachTick(() -> {
            int pos = npc.ai.getMovingPos();
            if (h.getTick() >= 100 && pos != last[0]) {
                advances[0]++;
            }
            last[0] = pos;
        });
        h.runAfterDelay(100, () -> {
            atSwitch[0] = npc.ai.getMovingPos();
            advances[0] = 0;
            npc.ai.setMovementType(1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 100 && advances[0] >= 2,
                    "moving pos advanced " + advances[0] + " times since " + atSwitch[0]);
            h.assertTrue(npc.getNavigation() instanceof NpcFlyingNavigation, "flying navigation");
        });
    }

    private static void exitDefaultNpcStaysGrounded(GameTestHelper h) {
        var npc = npcAtY(h, 4);
        npc.ai.setReturnToStart(false);
        // health regenerates, so the lowest value seen after the dive is what counts
        float[] lowest = {Float.MAX_VALUE};
        h.onEachTick(() -> {
            if (h.getTick() > 20) {
                lowest[0] = Math.min(lowest[0], npc.getHealth());
                if (!npc.onGround()) {
                    npc.setDeltaMovement(npc.getDeltaMovement().x, -1.5, npc.getDeltaMovement().z);
                }
            }
        });
        h.runAfterDelay(20, () -> {
            h.assertTrue(NpcWorldGameTests.relY(h, npc) <= 0.1, "on the floor: y " + NpcWorldGameTests.relY(h, npc));
            h.assertTrue(npc.getNavigation() instanceof GroundPathNavigation, "ground navigation");
            h.assertTrue(npc.getMoveControl().getClass() == MoveControl.class, "plain move control");
            h.assertFalse(npc.canBreatheUnderwater(), "cannot breathe underwater");
            h.assertFalse(npc.canFly(), "cannot fly");
            npc.setPos(npc.getX(), h.absolutePos(BlockPos.ZERO).getY() + 12, npc.getZ());
            npc.setDeltaMovement(0, 0, 0);
        });
        h.runAfterDelay(80, () -> {
            h.assertTrue(lowest[0] < npc.getMaxHealth(), "fall hurt the ground NPC: " + lowest[0]);
            h.succeed();
        });
    }
}
