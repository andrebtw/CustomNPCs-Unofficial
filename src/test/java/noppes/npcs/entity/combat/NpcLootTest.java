package noppes.npcs.entity.combat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class NpcLootTest {

    @Test
    void baseChanceWithoutAggressorsIsOne() {
        assertEquals(1.0d, NpcLoot.baseChance(0, 0, 0, 0), 1e-9);
    }

    @Test
    void luckOneAddsAQuarter() {
        assertEquals(1.0d - 0.005555d + 0.255555d, NpcLoot.baseChance(2.0d, 2, 0, 0), 1e-9, "average luck 1");
    }

    @Test
    void lootingTenAddsAQuarter() {
        assertEquals(1.0d + 100 * 0.000555d + 10 * 0.019444d, NpcLoot.baseChance(0, 0, 10.0d, 1), 1e-9);
    }

    @Test
    void negativeLuckIgnored() {
        assertEquals(1.0d, NpcLoot.baseChance(-3.0d, 1, 0, 0), 1e-9, "1.12.2 only adds when the luck sum is > 0");
    }

    @Test
    void passesUsesBaseChance() {
        assertTrue(NpcLoot.passes(50.0d, 2.0d, 0.99d), "50 % x 2 always passes");
        assertFalse(NpcLoot.passes(50.0d, 1.0d, 0.6d));
        assertTrue(NpcLoot.passes(50.0d, 1.0d, 0.4d));
        assertTrue(NpcLoot.passes(100.0d, 1.0d, 0.999d));
        assertFalse(NpcLoot.passes(0.0001d, 1.0d, 0.5d), "smallest chance");
    }

    @Test
    void amountTiedToLevel() {
        assertEquals(9, NpcLoot.amount(new int[] {1, 9}, true, 45, 0.0d));
        assertEquals(1, NpcLoot.amount(new int[] {1, 9}, true, 0, 0.99d));
        assertEquals(5, NpcLoot.amount(new int[] {1, 9}, false, 1, 0.5d), "random: 1 + 8 * 0.5");
        assertEquals(3, NpcLoot.amount(new int[] {3, 3}, false, 1, 0.9d));
    }

    @Test
    void itemDamageFollows1122() {
        assertEquals(0, NpcLoot.itemDamage(1.0f, 100, false, 1, 0.9d), "DamageToItem 1: undamaged");
        assertEquals(0, NpcLoot.itemDamage(0.5f, 0, false, 1, 0.9d), "not damageable");
        assertEquals(25, NpcLoot.itemDamage(0.5f, 100, false, 1, 0.5d), "(1 - 0.5) * 100 * 0.5");
        assertEquals(50, NpcLoot.itemDamage(0.5f, 100, true, 45, 0.0d), "tied to max level");
    }

    @Test
    void splitSolePlayerGetsAll() {
        assertArrayEquals(new int[] {5}, NpcLoot.split(List.of(12.0d), 5));
    }

    @Test
    void splitIsProportional() {
        assertArrayEquals(new int[] {3, 1}, NpcLoot.split(List.of(30.0d, 10.0d), 4));
    }

    @Test
    void splitRemainderToTop() {
        assertArrayEquals(new int[] {2, 1, 1}, NpcLoot.split(List.of(10.0d, 10.0d, 10.0d), 4));
    }
}
