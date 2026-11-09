package noppes.npcs.entity.projectile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ProjectileMathTest {

    @Test
    void maxBallisticRangeMatches1122() {
        // speed / 0.03 * sqrt(speed^2 + 2 * 0.03 * eye) * 0.75
        assertEquals(26.19, ProjectileMath.maxBallisticRange(1.0, 1.615), 0.01);
        assertEquals(7.36, ProjectileMath.maxBallisticRange(0.5, 1.615), 0.01);
        assertEquals(0.0, ProjectileMath.maxBallisticRange(0.0, 1.6));
    }

    @Test
    void angleIsDirectOrArc() {
        float direct = ProjectileMath.angleForXYZ(1.0f, 0.0, 10.0, false);
        float arc = ProjectileMath.angleForXYZ(1.0f, 0.0, 10.0, true);
        assertTrue(direct > 0.0f && direct < 45.0f, "direct " + direct);
        assertTrue(arc > 45.0f && arc < 90.0f, "arc " + arc);
    }

    @Test
    void noSolutionIs45() {
        assertEquals(45.0f, ProjectileMath.angleForXYZ(0.1f, 0.0, 100.0, false));
    }

    @Test
    void inaccuracy() {
        assertEquals(8.0f, ProjectileMath.inaccuracy(60));
        assertEquals(0.0f, ProjectileMath.inaccuracy(100));
        assertEquals(20.0f, ProjectileMath.inaccuracy(1));
    }
}
