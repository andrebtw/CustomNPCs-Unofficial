package noppes.npcs.util;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;

/** The 1.12.2 vanilla potion ids ({@code Potion.getPotionById}, 1 speed to 27 bad luck) and their 1.21 effects. */
public final class LegacyPotions {

    private static final List<Holder<MobEffect>> BY_ID = List.of(
            MobEffects.SPEED, MobEffects.SLOWNESS, MobEffects.HASTE, MobEffects.MINING_FATIGUE, MobEffects.STRENGTH,
            MobEffects.INSTANT_HEALTH, MobEffects.INSTANT_DAMAGE, MobEffects.JUMP_BOOST, MobEffects.NAUSEA,
            MobEffects.REGENERATION, MobEffects.RESISTANCE, MobEffects.FIRE_RESISTANCE, MobEffects.WATER_BREATHING,
            MobEffects.INVISIBILITY, MobEffects.BLINDNESS, MobEffects.NIGHT_VISION, MobEffects.HUNGER,
            MobEffects.WEAKNESS, MobEffects.POISON, MobEffects.WITHER, MobEffects.HEALTH_BOOST, MobEffects.ABSORPTION,
            MobEffects.SATURATION, MobEffects.GLOWING, MobEffects.LEVITATION, MobEffects.LUCK, MobEffects.UNLUCK);

    private LegacyPotions() {}

    /** The effect for a 1.12.2 potion id from 1 to 27; null otherwise. */
    @Nullable
    public static Holder<MobEffect> byId(int id) {
        return id >= 1 && id <= BY_ID.size() ? BY_ID.get(id - 1) : null;
    }
}
