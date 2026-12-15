package noppes.npcs.items;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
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

    /**
     * An NPC written by this port at an older (not 1.12.2) data version goes through the DataFixer from its own
     * version, not through the 1.12.2 clone upgrader, which would clean its identity and role tags.
     */
    @Test
    void npcOfANewerButOldVersionSkipsTheLegacyCloneUpgrader() {
        CompoundTag npc = new CompoundTag();
        npc.putString("id", "customnpcs:customnpc");
        npc.putInt("ItemGiverId", 7);
        CompoundTag upgraded = LegacyEntityData.upgrade(npc, LegacyEntityData.currentVersion() - 1, "n", null);
        assertNotNull(upgraded);
        assertEquals(7, upgraded.getIntOr("ItemGiverId", -1), "the 1.12.2 clone upgrader's cleaning did not run");
    }
}
