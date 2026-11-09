package noppes.npcs.entity.combat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class NpcRespawnTest {

    @Test
    void alwaysRespawnsOnlyAfterKilledTime() {
        assertFalse(NpcRespawn.shouldRespawn(0, 1000L, 999L, true));
        assertFalse(NpcRespawn.shouldRespawn(0, 1000L, 1000L, true), "strict: not at killedTime itself");
        assertTrue(NpcRespawn.shouldRespawn(0, 1000L, 1001L, true));
        assertTrue(NpcRespawn.shouldRespawn(0, 1000L, 1001L, false));
    }

    @Test
    void dayCycleOnlyByDay() {
        assertTrue(NpcRespawn.shouldRespawn(1, 0L, 1L, true));
        assertFalse(NpcRespawn.shouldRespawn(1, 0L, 1L, false));
    }

    @Test
    void nightCycleOnlyByNight() {
        assertTrue(NpcRespawn.shouldRespawn(2, 0L, 1L, false));
        assertFalse(NpcRespawn.shouldRespawn(2, 0L, 1L, true));
    }

    @Test
    void neverAndNaturalNeverRespawn() {
        assertFalse(NpcRespawn.shouldRespawn(3, 0L, 1L, true));
        assertFalse(NpcRespawn.shouldRespawn(4, 0L, 1L, false));
    }
}
