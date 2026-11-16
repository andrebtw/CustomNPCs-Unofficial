package noppes.npcs.ai.control;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class NpcFlyingMoveControlTest {

    @Test
    void farTargetsGetMoveSpeedOverTwoPointFiveCappedAtOneTenth() {
        assertEquals(0.1, NpcFlyingMoveControl.impulse(10, 0.25), 1e-9);
        assertEquals(0.2, NpcFlyingMoveControl.impulse(10, 0.5), 1e-9);
    }

    @Test
    void nearTargetsAreCappedAtOneTenth() {
        assertEquals(0.1, NpcFlyingMoveControl.impulse(2, 0.5), 1e-9);
        assertEquals(0.08, NpcFlyingMoveControl.impulse(2, 0.2), 1e-9);
    }
}
