package noppes.npcs.ai.attack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RangedBurstTest {

    /**
     * Drives a burst the way the NPC does: every tick {@code next()} (1.12.2 update(), only while started),
     * then the tactic's {@code countDown()}; every 6 ticks the tactic re-decides {@code started = ready()}.
     * Returns the ticks a shot was fired on.
     */
    private static List<Integer> run(int burst, int fireRate, int delay, int ticks) {
        RangedBurst b = new RangedBurst();
        boolean started = false;
        List<Integer> shots = new ArrayList<>();
        for (int t = 0; t < ticks; t++) {
            if (started && b.next(burst, fireRate, () -> delay, 3)) {
                shots.add(t);
            }
            b.countDown();
            if (t % 6 == 0) {
                started = b.ready();
            }
        }
        return shots;
    }

    @Test
    void defaultBurstFiresOncePerCycle() {
        List<Integer> shots = run(1, 5, 20, 300);
        assertTrue(shots.size() >= 3, "shots " + shots);
        for (int i = 1; i < shots.size(); i++) {
            assertTrue(shots.get(i) - shots.get(i - 1) >= 20, "a full delay between shots " + shots);
        }
    }

    @Test
    void burstThreeFiresThreeShotsFireRateApart() {
        List<Integer> shots = run(3, 5, 30, 400);
        List<Integer> groups = new ArrayList<>();
        int size = 1;
        for (int i = 1; i < shots.size(); i++) {
            int gap = shots.get(i) - shots.get(i - 1);
            if (gap <= 12) {
                // 1.12.2 fires once rangedTick <= step (0..tickRate-1), so up to 2 ticks before FireRate
                assertTrue(gap >= 5 - 2, "fire rate respected " + shots);
                size++;
            } else {
                assertTrue(gap >= 30, "delay between bursts " + shots);
                groups.add(size);
                size = 1;
            }
        }
        assertTrue(groups.size() >= 2, "several bursts " + shots);
        for (int g : groups) {
            assertEquals(3, g, "three shots per burst " + shots);
        }
    }

    @Test
    void cycleDoneMarksTheEndOfABurst() {
        RangedBurst b = new RangedBurst();
        int done = 0;
        int shots = 0;
        for (int t = 0; t < 200; t++) {
            if (b.next(1, 5, () -> 20, 3)) {
                shots++;
            }
            if (b.cycleDone) {
                done++;
            }
            b.countDown();
        }
        assertTrue(shots > 0 && done > 0, "shots " + shots + " cycles " + done);
        assertTrue(Math.abs(shots - done) <= 1, "one cycle per shot at burst 1");
    }

    @Test
    void waitDelaysTheNextShot() {
        RangedBurst b = new RangedBurst();
        assertTrue(b.ready(), "ready at first");
        b.wait(30);
        for (int i = 0; i < 29; i++) {
            assertFalse(b.ready(), "waiting at " + i);
            b.countDown();
        }
        b.countDown();
        assertTrue(b.ready(), "ready after 30");
    }
}
