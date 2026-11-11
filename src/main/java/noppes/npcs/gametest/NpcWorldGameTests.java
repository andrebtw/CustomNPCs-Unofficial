package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;
import static noppes.npcs.gametest.NpcCombatGameTests.npc;
import static noppes.npcs.gametest.NpcMovementGameTests.feet;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.registry.NpcEntities;

/** Doors, water, shelter and mounts GameTests (stage 2c-3), in the combat arena. */
public final class NpcWorldGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    /** The arena with {@link NpcMovementGameTests#LONG_TICKS}. */
    static final DeferredRegister<Consumer<GameTestHelper>> LONG =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        FUNCTIONS.register("can_swim_off_sinks", () -> NpcWorldGameTests::canSwimOffSinks);
        FUNCTIONS.register("can_swim_on_floats", () -> NpcWorldGameTests::canSwimOnFloats);
        FUNCTIONS.register("non_swimmer_floats_against_wall", () -> NpcWorldGameTests::nonSwimmerFloatsAgainstWall);
        FUNCTIONS.register("avoids_water_sets_water_malus", () -> NpcWorldGameTests::avoidsWaterSetsWaterMalus);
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
}
