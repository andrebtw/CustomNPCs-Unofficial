package noppes.npcs.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import noppes.npcs.CustomNpcs;

/** Damage types of the mod (data-driven, see {@code data/customnpcs/damage_type}). */
public final class NpcDamageTypes {

    /** 1.12.2 {@code NpcDamageSource("npc")}: NPC melee, not scaled by difficulty. */
    public static final ResourceKey<DamageType> NPC =
            ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath(CustomNpcs.MODID, "npc"));

    private NpcDamageTypes() {}

    public static DamageSource npc(Entity attacker) {
        return new DamageSource(attacker.level().registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(NPC), attacker);
    }
}
