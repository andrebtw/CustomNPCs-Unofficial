package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;
import static noppes.npcs.gametest.NpcCombatGameTests.npc;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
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
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import noppes.npcs.entity.data.DropSet;
import noppes.npcs.registry.NpcEntities;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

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
        FUNCTIONS.register("killed_npc_stays_as_body", () -> NpcDeathGameTests::killedNpcStaysAsBody);
        FUNCTIONS.register("killed_npc_refuses_damage_and_is_not_targeted", () -> NpcDeathGameTests::killedNpcRefusesDamageAndIsNotTargeted);
        FUNCTIONS.register("respawn_after_respawn_time", () -> NpcDeathGameTests::respawnAfterRespawnTime);
        FUNCTIONS.register("respawn_waits_for_respawn_time", () -> NpcDeathGameTests::respawnWaitsForRespawnTime);
        FUNCTIONS.register("respawned_npc_can_die_again", () -> NpcDeathGameTests::respawnedNpcCanDieAgain);
        FUNCTIONS.register("spawn_cycle_never_removes_body", () -> NpcDeathGameTests::spawnCycleNeverRemovesBody);
        FUNCTIONS.register("spawn_cycle_natural_removes_body_and_despawns", () -> NpcDeathGameTests::spawnCycleNaturalRemovesBodyAndDespawns);
        FUNCTIONS.register("void_damage_resets_killed_npc", () -> NpcDeathGameTests::voidDamageResetsKilledNpc);
        FUNCTIONS.register("hide_body_is_not_pickable", () -> NpcDeathGameTests::hideBodyIsNotPickable);
        FUNCTIONS.register("killed_hitbox_is_lying", () -> NpcDeathGameTests::killedHitboxIsLying);
        FUNCTIONS.register("killed_state_survives_reload", () -> NpcDeathGameTests::killedStateSurvivesReload);
        FUNCTIONS.register("ground_drop_falls_at_npc", () -> NpcDeathGameTests::groundDropFallsAtNpc);
        FUNCTIONS.register("killer_feet_drop_goes_to_player", () -> NpcDeathGameTests::killerFeetDropGoesToPlayer);
        FUNCTIONS.register("corpse_loot_opens_for_killer", () -> NpcDeathGameTests::corpseLootOpensForKiller);
        FUNCTIONS.register("corpse_loot_refused_for_other_player", () -> NpcDeathGameTests::corpseLootRefusedForOtherPlayer);
        FUNCTIONS.register("kill_without_attacker_gives_shared_loot", () -> NpcDeathGameTests::killWithoutAttackerGivesSharedLoot);
        FUNCTIONS.register("xp_drops_at_npc_without_loot_mode", () -> NpcDeathGameTests::xpDropsAtNpcWithoutLootMode);
        FUNCTIONS.register("xp_goes_to_player_with_loot_mode", () -> NpcDeathGameTests::xpGoesToPlayerWithLootMode);
        FUNCTIONS.register("respawn_clears_corpse_loot", () -> NpcDeathGameTests::respawnClearsCorpseLoot);
        FUNCTIONS.register("corpse_loot_survives_reload", () -> NpcDeathGameTests::corpseLootSurvivesReload);
        FUNCTIONS.register("exit_kill_loot_xp_respawn", () -> NpcDeathGameTests::exitKillLootXpRespawn);
        FUNCTIONS.register("exit_default_npc_schedules_respawn", () -> NpcDeathGameTests::exitDefaultNpcSchedulesRespawn);
        FUNCTIONS.register("killer_feet_drop_for_gone_player_falls_at_npc", () -> NpcDeathGameTests::killerFeetDropForGonePlayerFallsAtNpc);
        FUNCTIONS.register("held_totem_is_never_used", () -> NpcDeathGameTests::heldTotemIsNeverUsed);
        FUNCTIONS.register("corpse_loot_is_take_only", () -> NpcDeathGameTests::corpseLootIsTakeOnly);
        NOON.register("spawn_cycle_day_respawns_by_day", () -> NpcDeathGameTests::spawnCycleDayRespawnsByDay);
        NOON.register("spawn_cycle_night_stays_killed_by_day", () -> NpcDeathGameTests::spawnCycleNightStaysKilledByDay);
        MIDNIGHT.register("spawn_cycle_night_respawns_by_night", () -> NpcDeathGameTests::spawnCycleNightRespawnsByNight);
        MIDNIGHT.register("spawn_cycle_day_stays_killed_by_night", () -> NpcDeathGameTests::spawnCycleDayStaysKilledByNight);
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

    /** Kills the NPC with generic damage (no attacker). */
    static void kill(GameTestHelper h, EntityCustomNpc npc) {
        npc.hurtServer(h.getLevel(), npc.damageSources().generic(), 1000f);
    }

    /**
     * Saves the NPC the way chunk saving does, lets {@code edit} change the saved tag, removes the NPC
     * and adds the loaded copy to the level.
     */
    static EntityCustomNpc reloadInPlace(GameTestHelper h, EntityCustomNpc npc, Consumer<CompoundTag> edit) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, h.getLevel().registryAccess());
        npc.saveWithoutId(out);
        CompoundTag tag = out.buildResult();
        edit.accept(tag);
        var in = TagValueInput.create(ProblemReporter.DISCARDING, h.getLevel().registryAccess(), tag);
        var copy = (EntityCustomNpc) EntityType.create(NpcEntities.CUSTOM_NPC.get(), in, h.getLevel(), EntitySpawnReason.LOAD)
                .orElseThrow();
        npc.discard();
        h.getLevel().addFreshEntity(copy);
        return copy;
    }

    private static void killedNpcStaysAsBody(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(2, 0));
        h.runAfterDelay(2, () -> npc.hurtServer(h.getLevel(), npc.damageSources().playerAttack(player), 1000f));
        h.runAfterDelay(42, () -> {
            h.assertFalse(npc.isRemoved(), "the body stays");
            h.assertTrue(npc.isKilled(), "killed");
            h.assertFalse(npc.isAlive(), "not alive");
            h.assertTrue(npc.getTarget() == null, "no target");
            h.assertValueEqual(0L, npc.goalSelector.getAvailableGoals().stream().count(), "no goals");
            player.discard();
            h.succeed();
        });
    }

    private static void killedNpcRefusesDamageAndIsNotTargeted(GameTestHelper h) {
        var hunter = NpcCombatGameTests.aggressive(h, -4, 0);
        hunter.advanced.setAttackOtherFactions(true);
        hunter.ai.setMoveSpeed(0);
        var prey = npc(h, 4, 0);
        prey.stats.setRespawnTime(100);
        prey.stats.setHealthRegen(0);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(hunter.getTarget() == prey, "hunts the live prey"))
                .thenExecute(() -> kill(h, prey))
                .thenWaitUntil(() -> h.assertTrue(hunter.getTarget() == null, "lets go of the body"))
                .thenExecute(() -> h.assertFalse(prey.hurtServer(h.getLevel(), prey.damageSources().generic(), 4f), "body takes no damage"))
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertTrue(hunter.getTarget() == null, "never targets the body again");
                    h.assertValueEqual(0f, prey.getHealth(), "health stays 0");
                    h.assertTrue(prey.isKilled(), "still killed");
                })
                .thenSucceed();
    }

    private static void respawnAfterRespawnTime(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(0);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    npc.teleportTo(npc.getX() + 3, npc.getY(), npc.getZ());
                    kill(h, npc);
                })
                .thenWaitUntil(() -> h.assertTrue(npc.isKilled(), "killed"))
                .thenWaitUntil(() -> h.assertFalse(npc.isKilled(), "respawned"))
                .thenExecute(() -> {
                    h.assertValueEqual(20f, npc.getHealth(), "full health");
                    h.assertValueEqual(0, npc.deathTime, "deathTime reset");
                    h.assertTrue(npc.isAlive(), "alive");
                    h.assertTrue(npc.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(npc.ai.getStartPos())) < 1.0d,
                            "back at the start position");
                })
                .thenSucceed();
    }

    private static void respawnWaitsForRespawnTime(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(5);
        h.runAfterDelay(2, () -> kill(h, npc));
        h.runAfterDelay(22, () -> {
            h.assertTrue(npc.isKilled(), "still killed before RespawnTime");
            h.succeed();
        });
    }

    private static void respawnedNpcCanDieAgain(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(0);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> kill(h, npc))
                .thenWaitUntil(() -> h.assertTrue(npc.isKilled(), "killed once"))
                .thenWaitUntil(() -> h.assertFalse(npc.isKilled(), "respawned once"))
                .thenExecute(() -> {
                    h.assertFalse(npc.isAttacking(), "not attacking after reset");
                    h.assertTrue(npc.combat.aggressors.isEmpty(), "aggressors cleared");
                    kill(h, npc);
                })
                .thenWaitUntil(() -> h.assertTrue(npc.isKilled(), "killed twice"))
                .thenWaitUntil(() -> h.assertFalse(npc.isKilled(), "respawned twice"))
                .thenSucceed();
    }

    private static void spawnCycleNeverRemovesBody(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setSpawnCycle(3);
        h.runAfterDelay(2, () -> kill(h, npc));
        h.runAfterDelay(35, () -> {
            h.assertTrue(npc.isRemoved(), "removed after the death animation");
            h.succeed();
        });
    }

    private static void spawnCycleNaturalRemovesBodyAndDespawns(GameTestHelper h) {
        var npc = target(h, 0, 0);
        var keeper = target(h, 4, 0);
        npc.stats.setSpawnCycle(4);
        h.assertTrue(npc.removeWhenFarAway(100.0d), "natural NPCs despawn far away");
        h.assertFalse(npc.requiresCustomPersistence(), "natural NPCs are not persistent");
        h.assertFalse(keeper.removeWhenFarAway(100.0d), "other cycles never despawn");
        h.runAfterDelay(2, () -> kill(h, npc));
        h.runAfterDelay(35, () -> {
            h.assertTrue(npc.isRemoved(), "removed after the death animation");
            h.succeed();
        });
    }

    private static void voidDamageResetsKilledNpc(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> kill(h, npc))
                .thenWaitUntil(() -> h.assertTrue(npc.isKilled(), "killed"))
                .thenExecute(() -> {
                    npc.hurtServer(h.getLevel(), npc.damageSources().fellOutOfWorld(), 4f);
                    h.assertFalse(npc.isKilled(), "void damage resets a killed NPC (1.12.2)");
                    h.assertTrue(npc.getHealth() > 0f, "alive again");
                })
                .thenSucceed();
    }

    private static void hideBodyIsNotPickable(GameTestHelper h) {
        var hidden = target(h, -2, 0);
        hidden.stats.setHideKilledBody(true);
        hidden.stats.setRespawnTime(100);
        var shown = target(h, 2, 0);
        shown.stats.setRespawnTime(100);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    kill(h, hidden);
                    kill(h, shown);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    h.assertTrue(hidden.isKilled() && shown.isKilled(), "both killed");
                    h.assertFalse(hidden.isPickable(), "a hidden body cannot be clicked");
                    h.assertTrue(shown.isPickable(), "a shown body can be clicked (corpse loot)");
                })
                .thenSucceed();
    }

    private static void killedHitboxIsLying(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        h.runAfterDelay(2, () -> kill(h, npc));
        h.runAfterDelay(8, () -> {
            h.assertTrue(npc.getBbHeight() < 0.5f, "lying hitbox: " + npc.getBbHeight());
            h.succeed();
        });
    }

    /**
     * The GameTest server ticks faster than the wall clock, so the respawn time cannot run out inside a
     * test: the second reload moves the saved KilledTime into the past instead.
     */
    private static void killedStateSurvivesReload(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        EntityCustomNpc[] copy = new EntityCustomNpc[1];
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> kill(h, npc))
                .thenIdle(3)
                .thenExecute(() -> copy[0] = reloadInPlace(h, npc, tag -> {}))
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(copy[0].isKilled(), "still killed after reload");
                    h.assertTrue(copy[0].getKilledTime() == npc.getKilledTime() && npc.getKilledTime() > 0L,
                            "KilledTime kept: " + npc.getKilledTime() + " vs " + copy[0].getKilledTime());
                    copy[0] = reloadInPlace(h, copy[0], tag -> tag.putLong("KilledTime", System.currentTimeMillis() - 1L));
                })
                .thenWaitUntil(() -> h.assertFalse(copy[0].isKilled(), "respawns once the saved time has passed"))
                .thenSucceed();
    }

    private static void respawnsInTime(GameTestHelper h, int cycle) {
        var npc = target(h, 0, 0);
        npc.stats.setSpawnCycle(cycle);
        npc.stats.setRespawnTime(0);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> kill(h, npc))
                .thenWaitUntil(() -> h.assertTrue(npc.isKilled(), "killed"))
                .thenWaitUntil(() -> h.assertFalse(npc.isKilled(), "respawned"))
                .thenSucceed();
    }

    private static void staysKilled(GameTestHelper h, int cycle) {
        var npc = target(h, 0, 0);
        npc.stats.setSpawnCycle(cycle);
        npc.stats.setRespawnTime(0);
        h.runAfterDelay(2, () -> kill(h, npc));
        h.runAfterDelay(62, () -> {
            h.assertTrue(npc.isKilled() && !npc.isRemoved(), "stays killed outside its time of day");
            h.succeed();
        });
    }

    private static void spawnCycleDayRespawnsByDay(GameTestHelper h) { respawnsInTime(h, 1); }
    private static void spawnCycleNightStaysKilledByDay(GameTestHelper h) { staysKilled(h, 2); }
    private static void spawnCycleNightRespawnsByNight(GameTestHelper h) { respawnsInTime(h, 2); }
    private static void spawnCycleDayStaysKilledByNight(GameTestHelper h) { staysKilled(h, 1); }

    /** Adds a 100 % drop of {@code item} with the given LootMode. */
    static void addDrop(EntityCustomNpc npc, net.minecraft.world.item.Item item, int lootMode) {
        var drop = new DropSet();
        drop.item = new ItemStack(item);
        drop.setLootMode(lootMode);
        npc.inventory.drops.add(drop);
    }

    static List<ItemEntity> itemsNear(GameTestHelper h, Entity entity, net.minecraft.world.item.Item item, double radius) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, entity.getBoundingBox().inflate(radius),
                e -> e.getItem().is(item));
    }

    static int xpNear(GameTestHelper h, Entity entity, double radius) {
        return h.getLevel().getEntitiesOfClass(ExperienceOrb.class, entity.getBoundingBox().inflate(radius)).stream()
                .mapToInt(ExperienceOrb::getValue).sum();
    }

    static boolean holds(net.minecraft.world.Container container, net.minecraft.world.item.Item item) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (container.getItem(i).is(item)) {
                return true;
            }
        }
        return false;
    }

    /** A mock ServerPlayer (creative, joins the player list) next to the NPC; remove it with {@link #removePlayer}. */
    static ServerPlayer serverPlayer(GameTestHelper h, EntityCustomNpc npc) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.teleportTo(npc.getX() + 1.5d, npc.getY(), npc.getZ());
        return player;
    }

    static void removePlayer(GameTestHelper h, ServerPlayer player) {
        h.getLevel().getServer().getPlayerList().remove(player);
    }

    private static void groundDropFallsAtNpc(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        addDrop(npc, Items.DIAMOND, 0);
        h.runAfterDelay(2, () -> {
            kill(h, npc);
            h.assertValueEqual(1, itemsNear(h, npc, Items.DIAMOND, 3).size(), "one diamond at the NPC");
            h.succeed();
        });
    }

    private static void killerFeetDropGoesToPlayer(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        addDrop(npc, Items.DIAMOND, 1);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(6, 0));
        h.runAfterDelay(2, () -> {
            npc.hurtServer(h.getLevel(), npc.damageSources().playerAttack(player), 1000f);
            h.assertTrue(player.getInventory().contains(new ItemStack(Items.DIAMOND)), "diamond in the killer's inventory");
            h.assertValueEqual(0, itemsNear(h, npc, Items.DIAMOND, 3).size(), "nothing left on the ground");
            player.discard();
            h.succeed();
        });
    }

    private static void corpseLootOpensForKiller(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        addDrop(npc, Items.DIAMOND, 2);
        ServerPlayer[] player = new ServerPlayer[1];
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    player[0] = serverPlayer(h, npc);
                    npc.hurtServer(h.getLevel(), npc.damageSources().playerAttack(player[0]), 1000f);
                    h.assertValueEqual(0, itemsNear(h, npc, Items.DIAMOND, 3).size(), "corpse loot is not dropped");
                })
                .thenIdle(3) // the killed state starts on the NPC's next tick
                .thenExecute(() -> {
                    try {
                        h.assertTrue(npc.interact(player[0], InteractionHand.MAIN_HAND).consumesAction(), "right-click opens the loot");
                        h.assertTrue(player[0].containerMenu instanceof ChestMenu chest && holds(chest.getContainer(), Items.DIAMOND),
                                "chest menu with the diamond: " + player[0].containerMenu);
                    } finally {
                        removePlayer(h, player[0]);
                    }
                })
                .thenSucceed();
    }

    private static void corpseLootRefusedForOtherPlayer(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        addDrop(npc, Items.DIAMOND, 2);
        var other = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(-2, 0));
        h.runAfterDelay(2, () -> {
            var killer = serverPlayer(h, npc);
            try {
                npc.hurtServer(h.getLevel(), npc.damageSources().playerAttack(killer), 1000f);
                h.assertTrue(npc.deadLoot != null && npc.deadLoot.containerFor(killer) != null, "the killer has loot");
                h.assertTrue(npc.deadLoot.containerFor(other) == null, "another player has none");
                h.assertFalse(npc.interact(other, InteractionHand.MAIN_HAND).consumesAction(), "right-click does nothing");
            } finally {
                removePlayer(h, killer);
                other.discard();
            }
            h.succeed();
        });
    }

    private static void killWithoutAttackerGivesSharedLoot(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        npc.inventory.setMinExp(10);
        npc.inventory.setMaxExp(11);
        addDrop(npc, Items.DIAMOND, 2);
        addDrop(npc, Items.EMERALD, 0);
        var anyone = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(-2, 0));
        h.runAfterDelay(2, () -> {
            kill(h, npc);
            h.assertTrue(npc.deadLoot != null && npc.deadLoot.shared != null && holds(npc.deadLoot.shared, Items.DIAMOND),
                    "shared corpse loot");
            h.assertTrue(npc.deadLoot.containerFor(anyone) == npc.deadLoot.shared, "anyone may open it");
            h.assertValueEqual(1, itemsNear(h, npc, Items.EMERALD, 3).size(), "ground drop still falls");
            h.assertValueEqual(0, xpNear(h, npc, 16), "LootMode true without players: no XP (1.12.2)");
            anyone.discard();
            h.succeed();
        });
    }

    private static void xpDropsAtNpcWithoutLootMode(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        npc.inventory.setLootMode(false);
        npc.inventory.setMinExp(10);
        npc.inventory.setMaxExp(11);
        h.runAfterDelay(2, () -> {
            kill(h, npc);
            h.assertValueEqual(10, xpNear(h, npc, 2), "10 XP at the NPC");
            h.succeed();
        });
    }

    private static void xpGoesToPlayerWithLootMode(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        npc.inventory.setMinExp(10);
        npc.inventory.setMaxExp(11);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(8, 0));
        h.runAfterDelay(2, () -> {
            npc.hurtServer(h.getLevel(), npc.damageSources().playerAttack(player), 1000f);
            h.assertValueEqual(10, xpNear(h, player, 1), "10 XP at the player");
            h.assertValueEqual(0, xpNear(h, npc, 2), "none at the NPC");
            player.discard();
            h.succeed();
        });
    }

    private static void respawnClearsCorpseLoot(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(0);
        addDrop(npc, Items.DIAMOND, 2);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    kill(h, npc);
                    h.assertTrue(npc.deadLoot != null, "loot while killed");
                })
                .thenWaitUntil(() -> h.assertFalse(npc.isKilled() || npc.getHealth() <= 0f, "respawned"))
                .thenExecute(() -> h.assertTrue(npc.deadLoot == null, "loot cleared on respawn"))
                .thenSucceed();
    }

    private static void corpseLootSurvivesReload(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        addDrop(npc, Items.DIAMOND, 2);
        addDrop(npc, Items.EMERALD, 0);
        EntityCustomNpc[] copy = new EntityCustomNpc[1];
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> kill(h, npc))
                .thenIdle(3)
                .thenExecute(() -> copy[0] = reloadInPlace(h, npc, tag -> {}))
                .thenIdle(5)
                .thenExecute(() -> {
                    h.assertTrue(copy[0].deadLoot != null && copy[0].deadLoot.shared != null
                            && holds(copy[0].deadLoot.shared, Items.DIAMOND), "corpse loot kept (user ruling)");
                    h.assertValueEqual(1, itemsNear(h, copy[0], Items.EMERALD, 3).size(), "drops not rolled again");
                })
                .thenSucceed();
    }

    /** 2b-3 exit: an aggressive NPC killed by a player drops its loot and XP, lies dead, then respawns. */
    private static void exitKillLootXpRespawn(GameTestHelper h) {
        var npc = NpcCombatGameTests.aggressive(h, 0, 0);
        npc.stats.setRespawnTime(0); // the GameTest clock runs ahead of the wall clock (see the ledger)
        npc.inventory.setLootMode(false);
        npc.inventory.setMinExp(5);
        npc.inventory.setMaxExp(6);
        addDrop(npc, Items.DIAMOND, 0);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(4, 0));
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    h.assertTrue(npc.hurtServer(h.getLevel(), npc.damageSources().playerAttack(player), 1000f), "killed by the player");
                    h.assertValueEqual(1, itemsNear(h, npc, Items.DIAMOND, 3).size(), "loot on the ground");
                    h.assertValueEqual(5, xpNear(h, npc, 2), "XP at the NPC");
                })
                .thenWaitUntil(() -> h.assertTrue(npc.isKilled() && !npc.isRemoved(), "lies dead"))
                .thenWaitUntil(() -> h.assertFalse(npc.isKilled(), "respawns"))
                .thenExecute(() -> {
                    h.assertValueEqual(20f, npc.getHealth(), "full health");
                    h.assertTrue(npc.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(npc.ai.getStartPos())) < 1.0d,
                            "at its start position");
                    player.discard();
                })
                .thenSucceed();
    }

    /** A default NPC keeps its body and schedules the 1.12.2 default 20 s respawn. */
    private static void exitDefaultNpcSchedulesRespawn(GameTestHelper h) {
        var npc = npc(h, 0, 0);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> kill(h, npc))
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(npc.isKilled() && !npc.isRemoved(), "killed body stays");
                    long left = npc.getKilledTime() - System.currentTimeMillis();
                    h.assertTrue(left > 19000L && left <= 20000L, "respawns in 20 s: " + left);
                })
                .thenSucceed();
    }

    /** Review fix: a player who hit the NPC and is gone by its death must not swallow the LootMode 1 items. */
    private static void killerFeetDropForGonePlayerFallsAtNpc(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        addDrop(npc, Items.DIAMOND, 1);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(3, 0));
        h.runAfterDelay(2, () -> {
            npc.hurtServer(h.getLevel(), npc.damageSources().playerAttack(player), 2f);
            h.assertTrue(npc.combat.aggressors.containsKey(player), "the player is an aggressor");
            player.discard(); // logged out (or died and respawned as a new entity)
            kill(h, npc);
            h.assertFalse(player.getInventory().contains(new ItemStack(Items.DIAMOND)), "not into the gone player's inventory");
            h.assertValueEqual(1, itemsNear(h, npc, Items.DIAMOND, 3).size(), "falls at the NPC instead");
            h.succeed();
        });
    }

    /** Review fix: vanilla's totem check would eat the NPC's configured weapon and cancel its death. */
    private static void heldTotemIsNeverUsed(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        npc.inventory.setWeapon(noppes.npcs.entity.data.DataInventory.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> kill(h, npc))
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(npc.isKilled(), "dies despite the totem");
                    h.assertTrue(npc.inventory.getWeapon(noppes.npcs.entity.data.DataInventory.MAIN_HAND).is(Items.TOTEM_OF_UNDYING),
                            "the configured totem is kept");
                })
                .thenSucceed();
    }

    /** Review fix: items put into the corpse chest would be deleted on respawn, so it is take-only. */
    private static void corpseLootIsTakeOnly(GameTestHelper h) {
        var npc = target(h, 0, 0);
        npc.stats.setRespawnTime(100);
        addDrop(npc, Items.DIAMOND, 2);
        ServerPlayer[] player = new ServerPlayer[1];
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    player[0] = serverPlayer(h, npc);
                    npc.hurtServer(h.getLevel(), npc.damageSources().playerAttack(player[0]), 1000f);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    try {
                        npc.interact(player[0], InteractionHand.MAIN_HAND);
                        var menu = player[0].containerMenu;
                        h.assertTrue(menu instanceof ChestMenu, "loot open");
                        h.assertFalse(menu.getSlot(1).mayPlace(new ItemStack(Items.STONE)), "cannot put items in");
                        h.assertTrue(menu.getSlot(0).mayPickup(player[0]), "can take the loot");
                    } finally {
                        removePlayer(h, player[0]);
                    }
                })
                .thenSucceed();
    }
}
