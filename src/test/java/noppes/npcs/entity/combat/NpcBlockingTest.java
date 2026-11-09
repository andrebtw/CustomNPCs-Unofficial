package noppes.npcs.entity.combat;

import static noppes.npcs.entity.combat.NpcBlocking.NONE;
import static noppes.npcs.entity.combat.NpcBlocking.SHIELD;
import static noppes.npcs.entity.combat.NpcBlocking.SWORD;
import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class NpcBlockingTest {

    private static final Vec3 LOOK_SOUTH = new Vec3(0, 0, 1);

    @Test
    void behindIsSideZero() {
        assertEquals(0, NpcBlocking.side(Vec3.ZERO, 0f, LOOK_SOUTH, new Vec3(0, 0, -5)));
        assertEquals(0, NpcBlocking.side(Vec3.ZERO, 0f, LOOK_SOUTH, new Vec3(3, 0, -1)));
    }

    @Test
    void frontIsRightOrLeft() {
        // Facing +z (yaw 0): -x is on the right, +x on the left (yaw 90 faces -x).
        assertEquals(1, NpcBlocking.side(Vec3.ZERO, 0f, LOOK_SOUTH, new Vec3(-5, 0, 5)));
        assertEquals(2, NpcBlocking.side(Vec3.ZERO, 0f, LOOK_SOUTH, new Vec3(5, 0, 5)));
    }

    @Test
    void chanceTable() {
        assertEquals(0.02f, NpcBlocking.chance(2f, 1, false, NONE, NONE), 1e-6);
        assertEquals(0.25f, NpcBlocking.chance(2f, 1, false, SWORD, NONE), 1e-6);
        assertEquals(0.75f, NpcBlocking.chance(2f, 1, false, SHIELD, NONE), 1e-6);
        assertEquals(0.1f, NpcBlocking.chance(2f, 2, false, NONE, SWORD), 1e-6);
        assertEquals(0.5f, NpcBlocking.chance(2f, 2, false, NONE, SHIELD), 1e-6);
        assertEquals(0.02f, NpcBlocking.chance(2f, 2, false, SWORD, NONE), 1e-6, "left side ignores the right hand");
        assertEquals(0.6f * 1.3333f, NpcBlocking.chance(60f, 1, false, SWORD, NONE), 1e-6);
        assertEquals(0.02f / 3f, NpcBlocking.chance(2f, 1, true, SHIELD, NONE), 1e-6, "projectile slot divides by 3");
        assertEquals(0f, NpcBlocking.chance(100f, 0, false, SHIELD, SHIELD), "never from behind");
        assertEquals(0f, NpcBlocking.chance(0f, 1, false, SHIELD, NONE), "0 % never blocks");
    }
}
