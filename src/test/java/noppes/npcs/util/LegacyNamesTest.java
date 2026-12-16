package noppes.npcs.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffects;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LegacyNamesTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void entityNamesMapToTheirIds() {
        assertEquals("minecraft:zombie", LegacyEntityNames.idFor("Zombie").orElseThrow().toString());
        assertEquals("minecraft:zombified_piglin", LegacyEntityNames.idFor("PigZombie").orElseThrow().toString());
        assertEquals("minecraft:horse", LegacyEntityNames.idFor("EntityHorse").orElseThrow().toString());
        assertEquals("minecraft:magma_cube", LegacyEntityNames.idFor("LavaSlime").orElseThrow().toString());
        assertEquals("minecraft:iron_golem", LegacyEntityNames.idFor("VillagerGolem").orElseThrow().toString());
    }

    @Test
    void unknownNameIsEmpty() {
        assertTrue(LegacyEntityNames.idFor("NoSuchMob").isEmpty());
        assertTrue(LegacyEntityNames.idFor("").isEmpty());
    }

    @Test
    void potionIdsMapToEffects() {
        assertEquals(MobEffects.SPEED, LegacyPotions.byId(1));
        assertEquals(MobEffects.REGENERATION, LegacyPotions.byId(10));
        assertEquals(MobEffects.POISON, LegacyPotions.byId(19));
        assertEquals(MobEffects.UNLUCK, LegacyPotions.byId(27));
        for (int id = 1; id <= 27; id++) {
            assertNotNull(LegacyPotions.byId(id), "potion " + id);
        }
    }

    @Test
    void potionIdsOutsideTheTableAreNull() {
        assertNull(LegacyPotions.byId(0));
        assertNull(LegacyPotions.byId(28));
        assertNull(LegacyPotions.byId(-1));
    }
}
