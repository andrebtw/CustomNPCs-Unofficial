package noppes.npcs.entity.combat;

import java.util.List;
import noppes.npcs.entity.data.DataStats;

/** Drop maths from 1.12.2 {@code EntityNPCInterface.onDeath}, {@code DataInventory.createDrops} and {@code DropSet.createMCLoot}. */
public final class NpcLoot {

    private NpcLoot() {}

    /**
     * The drop chance multiplier from the aggressors' average luck and looting level. As in 1.12.2 only
     * positive sums count (its negative-luck branch could not be reached).
     */
    public static double baseChance(double luckSum, int luckCount, double lootingSum, int lootingCount) {
        double base = 1.0d;
        if (luckCount > 0 && luckSum > 0.0d) {
            double l = luckSum / luckCount;
            base += l * l * -0.005555d + l * 0.255555d; // level 1 +25 %, level 10 +200 %
        }
        if (lootingCount > 0 && lootingSum > 0.0d) {
            double e = lootingSum / lootingCount;
            base += e * e * 0.000555d + e * 0.019444d; // level 1 +2 %, level 10 +25 %
        }
        return base;
    }

    /** Whether a drop with {@code chance} percent drops, for a uniform {@code roll} in [0, 1). */
    public static boolean passes(double chance, double baseChance, double roll) {
        double c = chance * baseChance / 100.0d;
        return c >= 1.0d || c >= roll;
    }

    /** Stack size between amount[0] and amount[1]: by NPC level when tied to it, else random. */
    public static int amount(int[] amount, boolean tiedToLevel, int level, double roll) {
        if (amount[0] == amount[1]) {
            return amount[0];
        }
        double t = tiedToLevel ? (double) level / DataStats.MAX_LEVEL : roll;
        return (int) Math.round(amount[0] + (amount[1] - amount[0]) * t);
    }

    /** Damage value for a damageable item: up to {@code (1 - damage) * maxDamage}, by level or random. */
    public static int itemDamage(float damage, int maxDamage, boolean tiedToLevel, int level, double roll) {
        if (maxDamage <= 0 || damage >= 1.0f) {
            return 0;
        }
        double t = tiedToLevel ? (double) level / DataStats.MAX_LEVEL : roll;
        return (int) Math.round((1.0f - damage) * maxDamage * t);
    }

    /**
     * Items per aggressor (user ruling, replaces the 1.12.2 split): {@code floor(items * own / total)}
     * each, the remainder to the first (highest) one. Values must be sorted highest first.
     */
    public static int[] split(List<Double> valuesDescending, int items) {
        int[] out = new int[valuesDescending.size()];
        if (out.length == 0) {
            return out;
        }
        double total = valuesDescending.stream().mapToDouble(Double::doubleValue).sum();
        int given = 0;
        if (total > 0.0d) {
            for (int i = 0; i < out.length; i++) {
                out[i] = (int) Math.floor(items * valuesDescending.get(i) / total);
                given += out[i];
            }
        }
        out[0] += items - given;
        return out;
    }
}
