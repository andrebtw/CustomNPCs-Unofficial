package noppes.npcs.ai.movement;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class NpcWanderGoalTest {

    @Test
    void flyingYRollsUpToThreeQuartersOfTheRange() {
        assertEquals(64.0, NpcWanderGoal.flyingY(64, 0f, 8), 1e-9);
        assertEquals(67.0, NpcWanderGoal.flyingY(64, 0.5f, 8), 1e-9);
        assertEquals(64.0, NpcWanderGoal.flyingY(64, 1f, 0), 1e-9);
    }
}
