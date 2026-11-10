package noppes.npcs.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class NpcHomeTest {

    @Test
    void offsetFiveIsBlockCentre() {
        assertEquals(3.5, NpcHome.offset(3, 5f), 1e-6);
        assertEquals(-2.0, NpcHome.offset(-2, 0f), 1e-6);
        assertEquals(0.999, NpcHome.offset(0, 9.99f), 1e-6);
        assertEquals(-1.5, NpcHome.offset(-2, 5f), 1e-6);
    }

    @Test
    void legacyIdsMapBothWays() {
        assertEquals(OptionalInt.of(0), NpcHome.legacyDimensionId("minecraft:overworld"));
        assertEquals(OptionalInt.of(-1), NpcHome.legacyDimensionId("minecraft:the_nether"));
        assertEquals(OptionalInt.of(1), NpcHome.legacyDimensionId("minecraft:the_end"));
        assertTrue(NpcHome.legacyDimensionId("mymod:moon").isEmpty());
        assertEquals(Optional.of("minecraft:overworld"), NpcHome.dimensionForLegacyId(0));
        assertEquals(Optional.of("minecraft:the_nether"), NpcHome.dimensionForLegacyId(-1));
        assertEquals(Optional.of("minecraft:the_end"), NpcHome.dimensionForLegacyId(1));
        assertTrue(NpcHome.dimensionForLegacyId(7).isEmpty());
    }
}
