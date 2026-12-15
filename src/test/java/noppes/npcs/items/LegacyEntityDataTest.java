package noppes.npcs.items;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.SharedConstants;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LegacyEntityDataTest {

    @BeforeAll
    static void detectVersion() {
        SharedConstants.tryDetectVersion();
    }

    @Test
    void currentAndLaterVersionsAreCurrent() {
        int current = LegacyEntityData.currentVersion();
        assertTrue(LegacyEntityData.isCurrent(current));
        assertTrue(LegacyEntityData.isCurrent(current + 5), "a later Minecraft version must not make a stone unusable");
    }

    @Test
    void earlierVersionsAreUpgraded() {
        assertFalse(LegacyEntityData.isCurrent(1343), "1.12.2 data");
        assertFalse(LegacyEntityData.isCurrent(LegacyEntityData.currentVersion() - 1));
        assertFalse(LegacyEntityData.isCurrent(0));
    }
}
