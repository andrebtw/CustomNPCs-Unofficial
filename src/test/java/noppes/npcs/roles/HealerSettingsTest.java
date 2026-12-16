package noppes.npcs.roles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import noppes.npcs.roles.data.HealerSettings;
import org.junit.jupiter.api.Test;

class HealerSettingsTest {

    private static CompoundTag snbt(String text) throws Exception {
        return TagParser.parseCompoundFully(text);
    }

    @Test
    void currentKeysRoundTrip() throws Exception {
        CompoundTag in = snbt("{PotionID:19, Distance:12, Speed:40, Time:250, Amplifier:2, Type:1b,"
                + " OnHimself:1b, PossibleOnMobs:0b, IsMassive:1b}");
        HealerSettings settings = HealerSettings.load(in);
        assertEquals(19, settings.id);
        assertEquals(12, settings.range);
        assertEquals(40, settings.speed);
        assertEquals(250, settings.time);
        assertEquals(2, settings.amplifier);
        assertEquals(1, settings.type);
        assertTrue(settings.onHimself);
        assertFalse(settings.possibleOnMobs);
        assertTrue(settings.isMassive);
        assertEquals(in, settings.save());
    }

    @Test
    void absentBooleansReadFalse() throws Exception {
        // 1.12.2 getBoolean: an absent flag is false, whatever the field default is.
        HealerSettings settings = HealerSettings.load(snbt("{PotionID:10, Distance:6, Speed:20}"));
        assertFalse(settings.onHimself);
        assertFalse(settings.possibleOnMobs);
        assertFalse(settings.isMassive);
        assertEquals(0, settings.time);
    }

    @Test
    void oldFormBecomesOneEffectPerBeaconSlot() throws Exception {
        CompoundTag root = snbt("{HealerRange:6, HealerSpeed:4, HealerType:1b, BeaconEffects:[{Slot:10, Integer:1}]}");
        var effects = JobHealer.loadEffects(root);
        assertEquals(1, effects.size());
        HealerSettings settings = effects.get(10);
        assertEquals(10, settings.id);
        assertEquals(6, settings.range);
        assertEquals(10, settings.speed); // floor of 10
        assertEquals(1, settings.amplifier);
        assertEquals(1, settings.type);
        // the defaults of the 1.12.2 constructor used for the old form
        assertEquals(100, settings.time);
        assertTrue(settings.possibleOnMobs);
        assertTrue(settings.isMassive);
        assertFalse(settings.onHimself);
    }

    @Test
    void currentFormWinsOverOldKeys() throws Exception {
        CompoundTag root = snbt("{HealerData:[{PotionID:11, Distance:3, Speed:30}], HealerRange:6, BeaconEffects:[{Slot:10, Integer:1}]}");
        var effects = JobHealer.loadEffects(root);
        assertEquals(java.util.Set.of(11), effects.keySet());
    }

    @Test
    void noHealerKeysGiveNoEffects() throws Exception {
        assertTrue(JobHealer.loadEffects(snbt("{}")).isEmpty());
    }
}
