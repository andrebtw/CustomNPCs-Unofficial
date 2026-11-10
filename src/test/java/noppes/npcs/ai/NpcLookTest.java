package noppes.npcs.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class NpcLookTest {

    @Test
    void headArcStaysWithin54Degrees() {
        for (double r : new double[] {0, 0.25, 0.5, 0.75, 1}) {
            double a = NpcLook.randomAngle(3, 90, r);
            float yaw = NpcLook.yawOf(Math.cos(a), Math.sin(a));
            assertTrue(yaw >= 36 - 1e-3 && yaw <= 144 + 1e-3, "r=" + r + " yaw=" + yaw);
        }
        assertEquals(36, NpcLook.yawOf(Math.cos(NpcLook.randomAngle(3, 90, 0)), Math.sin(NpcLook.randomAngle(3, 90, 0))), 1e-3);
        assertEquals(144, NpcLook.yawOf(Math.cos(NpcLook.randomAngle(3, 90, 1)), Math.sin(NpcLook.randomAngle(3, 90, 1))), 1e-3);
    }

    @Test
    void otherTypesLookAllAround() {
        assertEquals(0, NpcLook.randomAngle(0, 90, 0), 1e-9);
        assertEquals(Math.PI, NpcLook.randomAngle(0, 90, 0.5), 1e-9);
    }

    @Test
    void yawOfMatchesMinecraft() {
        assertEquals(0, NpcLook.yawOf(0, 1), 1e-4);
        assertEquals(90, NpcLook.yawOf(-1, 0), 1e-4);
        assertEquals(-90, NpcLook.yawOf(1, 0), 1e-4);
    }
}
