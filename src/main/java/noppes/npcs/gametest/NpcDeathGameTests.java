package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;
import static noppes.npcs.gametest.NpcCombatGameTests.npc;

import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.registry.NpcDamageTypes;

/**
 * Damage, death and respawn GameTests (stage 2b-3), in the combat arena. {@link #NOON} and
 * {@link #MIDNIGHT} run in their own time-of-day environments.
 */
public final class NpcDeathGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    static final DeferredRegister<Consumer<GameTestHelper>> NOON =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    static final DeferredRegister<Consumer<GameTestHelper>> MIDNIGHT =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        FUNCTIONS.register("npc_melee_uses_npc_damage_type", () -> NpcDeathGameTests::npcMeleeUsesNpcDamageType);
        FUNCTIONS.register("arrow_resistance_negates_projectile_damage", () -> NpcDeathGameTests::arrowResistanceNegatesProjectileDamage);
        FUNCTIONS.register("knockback_resistance_two_cancels_knockback", () -> NpcDeathGameTests::knockbackResistanceTwoCancelsKnockback);
    }

    private NpcDeathGameTests() {}

    /** A neutral NPC that never blocks or regenerates, so health assertions are exact. */
    static EntityCustomNpc target(GameTestHelper h, double dx, double dz) {
        var npc = npc(h, dx, dz);
        npc.advanced.setFactionId(1);
        npc.stats.setChanceBlockDamage(0f);
        npc.stats.setHealthRegen(0);
        return npc;
    }

    private static void npcMeleeUsesNpcDamageType(GameTestHelper h) {
        var npc = npc(h, -1, 0);
        var pig = h.spawnWithNoFreeWill(EntityType.PIG, CENTER.east(0));
        h.runAfterDelay(2, () -> {
            h.assertTrue(npc.doHurtTarget(h.getLevel(), pig), "hit");
            h.assertTrue(pig.getLastDamageSource() != null && pig.getLastDamageSource().is(NpcDamageTypes.NPC),
                    "customnpcs:npc damage type");
            h.succeed();
        });
    }

    private static void arrowResistanceNegatesProjectileDamage(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.resistances.set("arrow", 2.0f);
        var pig = h.spawnWithNoFreeWill(EntityType.PIG, CENTER.east(4));
        h.runAfterDelay(2, () -> {
            npc.hurtServer(h.getLevel(), npc.damageSources().source(DamageTypes.ARROW, pig), 5f);
            h.assertValueEqual(20f, npc.getHealth(), "arrow resistance 2 negates projectile damage");
            h.succeed();
        });
    }

    private static void knockbackResistanceTwoCancelsKnockback(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.resistances.set("knockback", 2.0f);
        h.runAfterDelay(2, () -> {
            npc.setDeltaMovement(Vec3.ZERO);
            npc.knockback(0.4d, 1.0d, 0.0d);
            h.assertValueEqual(0.0d, npc.getDeltaMovement().x, "no knockback");
            h.succeed();
        });
    }
}
