package noppes.npcs.ai.attack;

import java.util.function.IntSupplier;

/**
 * The shooting counters of 1.12.2 {@code EntityAICustom} ({@code rangedTick}, {@code burstCount},
 * {@code step}) and its {@code update()} step. A cycle is a wind-up of {@code FireRate} ticks, then
 * {@code BurstCount} shots {@code FireRate} apart, then the random delay; the NPC only steps it while the
 * tactic has started the attack, which quantises the gaps to the tactic's 6-tick step (1.12.2).
 */
public final class RangedBurst {

    public int rangedTick;
    public int burstCount;
    public int step;
    /** True right after the step that ended a burst (1.12.2 sets {@code hasAttack} then). */
    public boolean cycleDone;

    /** One tick of the tactic's countdown (1.12.2 {@code rangedTick--} in {@code updateTask}). */
    public void countDown() {
        rangedTick--;
    }

    /** The delay is over (1.12.2 {@code tryToCauseDamage}'s {@code rangedTick > 0} test, negated). */
    public boolean ready() {
        return rangedTick <= 0;
    }

    /** Waits {@code ticks} before the next step may fire. */
    public void wait(int ticks) {
        rangedTick = ticks;
    }

    /** 1.12.2 {@code update()}: true when this step fires a shot. */
    public boolean next(int burst, int fireRate, IntSupplier delay, int tickRate) {
        cycleDone = false;
        step++;
        if (step >= tickRate) {
            step = 0;
        }
        if (rangedTick > step) {
            return false;
        }
        if (burstCount++ <= burst) {
            rangedTick = fireRate;
        } else {
            burstCount = 0;
            cycleDone = true;
            rangedTick = delay.getAsInt();
        }
        if (burstCount > 1) {
            step = 0;
            return true;
        }
        return false;
    }
}
