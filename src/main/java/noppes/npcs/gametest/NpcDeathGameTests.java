package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;
import static noppes.npcs.gametest.NpcCombatGameTests.npc;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameType;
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
        FUNCTIONS.register("blocked_hit_provokes_but_deals_no_damage", () -> NpcDeathGameTests::blockedHitProvokesButDealsNoDamage);
        FUNCTIONS.register("hit_from_behind_is_never_blocked", () -> NpcDeathGameTests::hitFromBehindIsNeverBlocked);
        FUNCTIONS.register("potion_immune_refuses_effects", () -> NpcDeathGameTests::potionImmuneRefusesEffects);
        FUNCTIONS.register("arthropod_is_poison_immune", () -> NpcDeathGameTests::arthropodIsPoisonImmune);
        FUNCTIONS.register("ignore_cobweb_walks_through", () -> NpcDeathGameTests::ignoreCobwebWalksThrough);
        FUNCTIONS.register("max_hurt_resistant_time_zero_allows_every_hit", () -> NpcDeathGameTests::maxHurtResistantTimeZeroAllowsEveryHit);
        FUNCTIONS.register("default_hurt_resistant_time_refuses_second_hit", () -> NpcDeathGameTests::defaultHurtResistantTimeRefusesSecondHit);
        FUNCTIONS.register("health_regen_heals_out_of_combat", () -> NpcDeathGameTests::healthRegenHealsOutOfCombat);
        FUNCTIONS.register("combat_regen_heals_in_combat", () -> NpcDeathGameTests::combatRegenHealsInCombat);
        FUNCTIONS.register("no_regen_when_ai_disabled", () -> NpcDeathGameTests::noRegenWhenAiDisabled);
        NOON.register("burn_in_sun_ignites_at_noon", () -> NpcDeathGameTests::burnInSunIgnitesAtNoon);
        NOON.register("no_burn_without_flag", () -> NpcDeathGameTests::noBurnWithoutFlag);
        NOON.register("no_burn_under_roof", () -> NpcDeathGameTests::noBurnUnderRoof);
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

    /** Faces the NPC south (+z), body and head, so the block side is known. */
    static void faceSouth(EntityCustomNpc npc) {
        npc.setYRot(0f);
        npc.setYHeadRot(0f);
        npc.setYBodyRot(0f);
        npc.setXRot(0f);
    }

    private static void blockedHitProvokesButDealsNoDamage(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setChanceBlockDamage(100f);
        h.runAfterDelay(2, () -> {
            faceSouth(npc);
            var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(0, 3));
            h.assertFalse(npc.hurtServer(h.getLevel(), npc.damageSources().playerAttack(player), 4f), "blocked: hurtServer false");
            h.assertValueEqual(20f, npc.getHealth(), "no damage");
            h.assertTrue(npc.getTarget() == player, "still provoked (1.12.2 sets the target before blocking)");
            h.assertTrue(npc.combat.aggressors.containsKey(player), "aggressor recorded");
            player.discard();
            h.succeed();
        });
    }

    private static void hitFromBehindIsNeverBlocked(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setChanceBlockDamage(100f);
        h.runAfterDelay(2, () -> {
            faceSouth(npc);
            var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(0, -3));
            h.assertTrue(npc.hurtServer(h.getLevel(), npc.damageSources().playerAttack(player), 4f), "hurt");
            h.assertValueEqual(16f, npc.getHealth(), "full damage from behind");
            player.discard();
            h.succeed();
        });
    }

    private static void potionImmuneRefusesEffects(GameTestHelper h) {
        var immune = target(h, -2, 0);
        immune.stats.setPotionImmune(true);
        var normal = target(h, 2, 0);
        h.assertFalse(immune.addEffect(new MobEffectInstance(MobEffects.POISON, 100)), "immune refuses poison");
        h.assertFalse(immune.addEffect(new MobEffectInstance(MobEffects.SPEED, 100)), "immune refuses speed");
        h.assertTrue(normal.addEffect(new MobEffectInstance(MobEffects.POISON, 100)), "normal takes poison");
        h.succeed();
    }

    private static void arthropodIsPoisonImmune(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setCreatureType(2);
        h.assertFalse(npc.addEffect(new MobEffectInstance(MobEffects.POISON, 100)), "arthropod refuses poison");
        h.assertTrue(npc.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 100)), "arthropod takes slowness");
        h.succeed();
    }

    private static void ignoreCobwebWalksThrough(GameTestHelper h) {
        var ignoring = target(h, -6, -3);
        ignoring.stats.setIgnoreCobweb(true);
        var stuck = target(h, -6, 3);
        ignoring.ai.setMoveSpeed(0);
        stuck.ai.setMoveSpeed(0);
        for (int x = CENTER.getX() - 6; x <= CENTER.getX() + 8; x++) {
            h.setBlock(new BlockPos(x, CENTER.getY(), CENTER.getZ() - 3), Blocks.COBWEB);
            h.setBlock(new BlockPos(x, CENTER.getY(), CENTER.getZ() + 3), Blocks.COBWEB);
        }
        double startIgnoring = ignoring.getX();
        double startStuck = stuck.getX();
        h.onEachTick(() -> {
            ignoring.setDeltaMovement(0.2d, ignoring.getDeltaMovement().y, 0d);
            stuck.setDeltaMovement(0.2d, stuck.getDeltaMovement().y, 0d);
        });
        h.runAfterDelay(20, () -> {
            double a = ignoring.getX() - startIgnoring;
            double b = stuck.getX() - startStuck;
            h.assertTrue(a > 2.0d && b < a / 2.0d, "IgnoreCobweb moves freely: " + a + " vs " + b);
            h.succeed();
        });
    }

    private static void maxHurtResistantTimeZeroAllowsEveryHit(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.ai.setMaxHurtResistantTime(0);
        h.runAfterDelay(2, () -> {
            npc.hurtServer(h.getLevel(), npc.damageSources().generic(), 2f);
            npc.hurtServer(h.getLevel(), npc.damageSources().generic(), 2f);
            h.assertValueEqual(16f, npc.getHealth(), "both hits land");
            h.succeed();
        });
    }

    private static void defaultHurtResistantTimeRefusesSecondHit(GameTestHelper h) {
        var npc = target(h, 0, 0);
        h.runAfterDelay(2, () -> {
            npc.hurtServer(h.getLevel(), npc.damageSources().generic(), 2f);
            npc.hurtServer(h.getLevel(), npc.damageSources().generic(), 2f);
            h.assertValueEqual(18f, npc.getHealth(), "second equal hit refused");
            h.succeed();
        });
    }

    private static void healthRegenHealsOutOfCombat(GameTestHelper h) {
        var npc = target(h, -3, 0);
        npc.stats.setHealthRegen(2);
        npc.setHealth(10f);
        var full = target(h, 3, 0);
        full.stats.setHealthRegen(5);
        full.setHealth(19f);
        h.runAfterDelay(45, () -> {
            h.assertTrue(npc.getHealth() >= 14f, "healed 2 per 20 ticks: " + npc.getHealth());
            h.assertValueEqual(20f, full.getHealth(), "capped at max");
            h.succeed();
        });
    }

    private static void combatRegenHealsInCombat(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.advanced.setFactionId(2);
        npc.ai.setMoveSpeed(0);
        npc.stats.setCombatRegen(3);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(8, 0));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(npc.isAttacking(), "fighting"))
                .thenExecute(() -> npc.setHealth(10f))
                .thenIdle(45)
                .thenExecute(() -> {
                    h.assertTrue(npc.isAttacking(), "still fighting");
                    h.assertTrue(npc.getHealth() >= 16f, "combat regen 3 per 20 ticks: " + npc.getHealth());
                    player.discard();
                })
                .thenSucceed();
    }

    private static void noRegenWhenAiDisabled(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setHealthRegen(1);
        npc.ai.setAiDisabled(true);
        npc.setHealth(10f);
        h.runAfterDelay(60, () -> {
            h.assertValueEqual(10f, npc.getHealth(), "no regen while AIDisabled");
            h.succeed();
        });
    }

    private static void burnInSunIgnitesAtNoon(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setBurnInSun(true);
        h.succeedWhen(() -> h.assertTrue(npc.isOnFire(), "burning in the sun"));
    }

    private static void noBurnWithoutFlag(GameTestHelper h) {
        var npc = target(h, 0, 0);
        h.onEachTick(() -> h.assertFalse(npc.isOnFire(), "never burns without BurnInSun"));
        h.runAfterDelay(300, h::succeed);
    }

    private static void noBurnUnderRoof(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setBurnInSun(true);
        npc.ai.setMoveSpeed(0);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                h.setBlock(CENTER.offset(dx, 3, dz), Blocks.STONE);
            }
        }
        h.onEachTick(() -> h.assertFalse(npc.isOnFire(), "never burns under a roof"));
        h.runAfterDelay(300, h::succeed);
    }
}
