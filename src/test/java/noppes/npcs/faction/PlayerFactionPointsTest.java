package noppes.npcs.faction;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PlayerFactionPointsTest {

    private final Faction faction = new Faction(1, "F", 0, 1000);

    @Test
    void addStartsFromTheDefault() {
        PlayerFactionPoints p = new PlayerFactionPoints();
        p.add(faction, 50);
        assertEquals(1050, p.get(faction));
    }

    @Test
    void negativeAddClampsAtZero() {
        PlayerFactionPoints p = new PlayerFactionPoints();
        p.add(faction, -2000);
        assertEquals(0, p.get(faction));
    }

    @Test
    void addSaturatesInsteadOfWrapping() {
        PlayerFactionPoints p = new PlayerFactionPoints();
        p.add(faction, Integer.MAX_VALUE);
        p.add(faction, Integer.MAX_VALUE);
        assertEquals(Integer.MAX_VALUE, p.get(faction));
    }

    @Test
    void removeReturnsToTheDefault() {
        PlayerFactionPoints p = new PlayerFactionPoints();
        p.set(1, 10);
        p.remove(1);
        assertEquals(1000, p.get(faction));
    }
}
