package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;
import static noppes.npcs.gametest.NpcCombatGameTests.npc;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.entity.data.DataInventory;
import noppes.npcs.entity.projectile.EntityProjectile;
import noppes.npcs.registry.NpcDamageTypes;
import noppes.npcs.registry.NpcEntities;

/** Stage 2b-4: projectiles and ranged NPCs, in the combat arena. */
public final class NpcRangedGameTests {

    public static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        FUNCTIONS.register("projectile_without_gravity_flies_straight", () -> NpcRangedGameTests::projectileWithoutGravityFliesStraight);
        FUNCTIONS.register("projectile_with_gravity_drops", () -> NpcRangedGameTests::projectileWithGravityDrops);
        FUNCTIONS.register("projectile_round_trips", () -> NpcRangedGameTests::projectileRoundTrips);
        FUNCTIONS.register("empty_item_projectile_is_discarded_on_load", () -> NpcRangedGameTests::emptyItemProjectileIsDiscardedOnLoad);
        FUNCTIONS.register("stuck_projectile_despawns_after_lifespan", () -> NpcRangedGameTests::stuckProjectileDespawnsAfterLifespan);
        FUNCTIONS.register("shot_damages_target_by_p_damage", () -> NpcRangedGameTests::shotDamagesTargetByPDamage);
        FUNCTIONS.register("shot_passes_through_friends", () -> NpcRangedGameTests::shotPassesThroughFriends);
        FUNCTIONS.register("shot_knockback_pushes_target", () -> NpcRangedGameTests::shotKnockbackPushesTarget);
        FUNCTIONS.register("shot_effect_applies_potion", () -> NpcRangedGameTests::shotEffectAppliesPotion);
        FUNCTIONS.register("shot_effect_fire_ignites", () -> NpcRangedGameTests::shotEffectFireIgnites);
        FUNCTIONS.register("snowball_breaks_on_block", () -> NpcRangedGameTests::snowballBreaksOnBlock);
        FUNCTIONS.register("area_shot_applies_effect_around", () -> NpcRangedGameTests::areaShotAppliesEffectAround);
        FUNCTIONS.register("zero_damage_shot_still_hits", () -> NpcRangedGameTests::zeroDamageShotStillHits);
        FUNCTIONS.register("ranged_npc_shoots_target", () -> NpcRangedGameTests::rangedNpcShootsTarget);
        FUNCTIONS.register("shot_count_fires_several", () -> NpcRangedGameTests::shotCountFiresSeveral);
        FUNCTIONS.register("no_projectile_item_means_melee", () -> NpcRangedGameTests::noProjectileItemMeansMelee);
        FUNCTIONS.register("no_shot_without_sight", () -> NpcRangedGameTests::noShotWithoutSight);
        FUNCTIONS.register("fire_indirect_2_shoots_without_sight", () -> NpcRangedGameTests::fireIndirect2ShootsWithoutSight);
        FUNCTIONS.register("ai_disabled_never_shoots", () -> NpcRangedGameTests::aiDisabledNeverShoots);
        FUNCTIONS.register("killed_npc_never_shoots", () -> NpcRangedGameTests::killedNpcNeverShoots);
        FUNCTIONS.register("out_of_range_walks_closer", () -> NpcRangedGameTests::outOfRangeWalksCloser);
        FUNCTIONS.register("npc_hit_makes_pig_panic", () -> NpcRangedGameTests::npcHitMakesPigPanic);
        FUNCTIONS.register("exit_ranged_npc_shoots_then_switches_to_melee", () -> NpcRangedGameTests::exitRangedNpcShootsThenSwitchesToMelee);
        FUNCTIONS.register("exit_default_npc_never_shoots", () -> NpcRangedGameTests::exitDefaultNpcNeverShoots);
        FUNCTIONS.register("stuck_shot_stays_stuck_when_its_block_grows", () -> NpcRangedGameTests::stuckShotStaysStuckWhenItsBlockGrows);
        FUNCTIONS.register("area_shot_spares_friends", () -> NpcRangedGameTests::areaShotSparesFriends);
        FUNCTIONS.register("hit_and_run_never_shoots_while_running", () -> NpcRangedGameTests::hitAndRunNeverShootsWhileRunning);
        FUNCTIONS.register("projectile_size_is_clamped", () -> NpcRangedGameTests::projectileSizeIsClamped);
        FUNCTIONS.register("non_living_hits_respect_max_hurt_time", () -> NpcRangedGameTests::nonLivingHitsRespectMaxHurtTime);
    }

    private NpcRangedGameTests() {}

    /** A shot of {@code item} fired by {@code npc} with its current DataRanged, along {@code dir} (no spread). */
    static EntityProjectile shoot(GameTestHelper h, EntityCustomNpc npc, ItemStack item, Vec3 dir) {
        EntityProjectile p = new EntityProjectile(h.getLevel(), npc, item);
        p.applyRanged(npc.stats.ranged);
        p.shoot(dir.x, dir.y, dir.z, 0.0f, 0.0f);
        h.getLevel().addFreshEntity(p);
        return p;
    }

    /** A straight (no gravity) shot from {@code npc} at the middle of {@code target}. */
    static EntityProjectile shootAt(GameTestHelper h, EntityCustomNpc npc, ItemStack item, Entity target) {
        EntityProjectile p = new EntityProjectile(h.getLevel(), npc, item);
        p.applyRanged(npc.stats.ranged);
        Vec3 aim = target.position().add(0, target.getBbHeight() / 2, 0).subtract(p.position());
        p.shoot(aim.x, aim.y, aim.z, 0.0f, 0.0f);
        h.getLevel().addFreshEntity(p);
        return p;
    }

    /** A pig without AI at {@code offset(dx, dz)}, so it stays where the shot is aimed. */
    static Pig pig(GameTestHelper h, double dx, double dz) {
        Pig pig = h.spawn(EntityType.PIG, NpcCombatGameTests.offset(dx, dz));
        pig.setNoAi(true);
        return pig;
    }

    /** An NPC whose shots fly straight (pPhysics off), so a test can aim at a target. */
    static EntityCustomNpc straightShooter(GameTestHelper h, double dx, double dz) {
        var npc = npc(h, dx, dz);
        npc.stats.ranged.setPhysics(false);
        return npc;
    }

    /** Saves {@code p} the way chunk saving does and loads a fresh copy (not added to the level). */
    static EntityProjectile reload(GameTestHelper h, EntityProjectile p) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, h.getLevel().registryAccess());
        p.saveWithoutId(out);
        var in = TagValueInput.create(ProblemReporter.DISCARDING, h.getLevel().registryAccess(), out.buildResult());
        return (EntityProjectile) EntityType.create(NpcEntities.PROJECTILE.get(), in, h.getLevel(), EntitySpawnReason.LOAD)
                .orElseThrow();
    }

    private static void projectileWithoutGravityFliesStraight(GameTestHelper h) {
        var npc = npc(h, -8, 0);
        npc.stats.ranged.setPhysics(false);
        var p = shoot(h, npc, new ItemStack(Items.SNOWBALL), new Vec3(1, 0, 0));
        Vec3 start = p.position();
        h.runAfterDelay(5, () -> {
            int t = p.ticksInAir;
            h.assertTrue(t > 0, "flew");
            Vec3 d = p.position().subtract(start);
            // speed 1 block/tick; 1.12.2 shoot lifts the aim by 1 degree, no gravity keeps it linear
            h.assertTrue(Math.abs(d.x - t) < 0.05, "x moved " + d.x + " in " + t + " ticks");
            h.assertTrue(Math.abs(d.y - t * Math.sin(Math.toRadians(1))) < 0.01, "y moved " + d.y);
            p.discard();
            h.succeed();
        });
    }

    private static void projectileWithGravityDrops(GameTestHelper h) {
        var npc = npc(h, -8, 0);
        var p = shoot(h, npc, new ItemStack(Items.SNOWBALL), new Vec3(1, 0, 0));
        double startY = p.getY();
        h.runAfterDelay(5, () -> {
            h.assertTrue(p.getY() < startY - 0.1, "fell from " + startY + " to " + p.getY());
            p.discard();
            h.succeed();
        });
    }

    private static void projectileRoundTrips(GameTestHelper h) {
        var npc = npc(h);
        var r = npc.stats.ranged;
        r.setPDamage(7);
        r.setPSize(8);
        r.setPSpeed(15);
        r.setPhysics(false);
        r.setGlows(true);
        r.setRender3D(false);
        r.setSpin(true);
        r.setStick(true);
        r.setPTrail(3);
        r.setPEffect(2);
        r.setPImpact(2);
        EntityProjectile p = new EntityProjectile(h.getLevel(), npc, new ItemStack(Items.FLINT, 3));
        p.applyRanged(r);
        var loaded = reload(h, p);
        h.assertValueEqual(3, loaded.getItem().getCount(), "item count");
        h.assertTrue(loaded.getItem().is(Items.FLINT), "item");
        h.assertValueEqual(7.0f, loaded.damage, "damage");
        h.assertValueEqual(2, loaded.punch, "punch");
        h.assertValueEqual(2, loaded.effect, "effect");
        h.assertValueEqual(8, loaded.getSize(), "size");
        h.assertValueEqual(1.5f, loaded.getSpeed(), "speed");
        h.assertFalse(loaded.hasGravity(), "gravity");
        h.assertTrue(loaded.glows(), "glows");
        h.assertTrue(loaded.isRotating(), "spin");
        h.assertValueEqual(3, loaded.getTrail(), "trail");
        h.assertTrue(loaded.getOwner() == npc, "owner found again (ruling 5)");
        h.succeed();
    }

    private static void emptyItemProjectileIsDiscardedOnLoad(GameTestHelper h) {
        var npc = npc(h);
        EntityProjectile p = new EntityProjectile(h.getLevel(), npc, ItemStack.EMPTY);
        h.assertTrue(reload(h, p).isRemoved(), "1.12.2 setDead on an empty Item");
        h.succeed();
    }

    private static void stuckProjectileDespawnsAfterLifespan(GameTestHelper h) {
        var npc = npc(h, -2, 0);
        for (int y = 0; y < 4; y++) {
            h.setBlock(CENTER.east(2).above(y), Blocks.STONE);
        }
        var p = shoot(h, npc, new ItemStack(Items.ARROW), new Vec3(1, 0, 0));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(p.isInGround(), "stuck in the wall"))
                .thenIdle(5)
                .thenExecute(() -> {
                    h.assertFalse(p.isRemoved(), "a stuck arrow stays");
                    p.setTicksInGround(EntityProjectile.LIFESPAN - 2);
                })
                .thenWaitUntil(() -> h.assertTrue(p.isRemoved(), "removed at the lifespan"))
                .thenSucceed();
    }

    private static void shotDamagesTargetByPDamage(GameTestHelper h) {
        var npc = straightShooter(h, -3, 0);
        npc.stats.ranged.setPDamage(5);
        var pig = pig(h, 3, 0);
        shootAt(h, npc, new ItemStack(Items.FLINT), pig);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(pig.getHealth() < pig.getMaxHealth(), "pig hit"))
                .thenExecute(() -> {
                    h.assertValueEqual(pig.getMaxHealth() - 5, pig.getHealth(), "pDamage dealt");
                    var src = pig.getLastDamageSource();
                    h.assertTrue(src != null && src.is(NpcDamageTypes.NPC_PROJECTILE), "npc_projectile damage (ruling 2)");
                    h.assertTrue(src.getEntity() == npc, "the NPC is the attacker");
                })
                .thenSucceed();
    }

    private static void shotPassesThroughFriends(GameTestHelper h) {
        var npc = straightShooter(h, -4, 0);
        npc.stats.ranged.setPDamage(2);
        var friend = npc(h, 0, 0); // same (default) faction
        var pig = pig(h, 4, 0);
        shootAt(h, npc, new ItemStack(Items.FLINT), pig);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(pig.getHealth() < pig.getMaxHealth(), "pig behind the friend hit"))
                .thenExecute(() -> h.assertValueEqual(friend.getMaxHealth(), friend.getHealth(), "friend untouched"))
                .thenSucceed();
    }

    private static void shotKnockbackPushesTarget(GameTestHelper h) {
        var plain = straightShooter(h, -4, -4);
        plain.stats.ranged.setPDamage(1);
        var punch = straightShooter(h, -4, 4);
        punch.stats.ranged.setPDamage(1);
        punch.stats.ranged.setPImpact(2);
        var pigA = pig(h, 0, -4);
        var pigB = pig(h, 0, 4);
        shootAt(h, plain, new ItemStack(Items.FLINT), pigA);
        shootAt(h, punch, new ItemStack(Items.FLINT), pigB);
        // Pigs without AI do not move, so their velocity keeps the push.
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(pigA.getHealth() < pigA.getMaxHealth() && pigB.getHealth() < pigB.getMaxHealth(), "both hit"))
                .thenExecute(() -> {
                    double a = pigA.getDeltaMovement().x;
                    double b = pigB.getDeltaMovement().x;
                    h.assertTrue(b > a + 0.5, "pImpact 2 pushes harder (ruling 3): " + b + " vs " + a);
                })
                .thenSucceed();
    }

    private static void shotEffectAppliesPotion(GameTestHelper h) {
        var npc = straightShooter(h, -3, 0);
        npc.stats.ranged.setPEffect(2);
        var pig = pig(h, 3, 0);
        shootAt(h, npc, new ItemStack(Items.FLINT), pig);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(pig.hasEffect(MobEffects.POISON), "poisoned"))
                .thenSucceed();
    }

    private static void shotEffectFireIgnites(GameTestHelper h) {
        var npc = straightShooter(h, -3, 0);
        npc.stats.ranged.setPEffect(1);
        var pig = pig(h, 3, 0);
        shootAt(h, npc, new ItemStack(Items.FLINT), pig);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(pig.getHealth() < pig.getMaxHealth(), "pig hit"))
                .thenExecute(() -> h.assertTrue(pig.isOnFire(), "set on fire"))
                .thenSucceed();
    }

    private static void snowballBreaksOnBlock(GameTestHelper h) {
        var npc = straightShooter(h, -2, 0);
        for (int y = 0; y < 4; y++) {
            h.setBlock(CENTER.east(2).above(y), Blocks.STONE);
        }
        var p = shoot(h, npc, new ItemStack(Items.SNOWBALL), new Vec3(1, 0, 0));
        h.startSequence()
                .thenWaitUntil(() -> {
                    h.assertFalse(p.isInGround(), "a snowball never sticks");
                    h.assertTrue(p.isRemoved(), "broke on the wall");
                })
                .thenSucceed();
    }

    private static void areaShotAppliesEffectAround(GameTestHelper h) {
        var npc = straightShooter(h, -2, 0);
        npc.stats.ranged.setPArea(1);
        npc.stats.ranged.setPEffect(2);
        for (int y = 0; y < 4; y++) {
            for (int z = -2; z <= 2; z++) {
                h.setBlock(CENTER.east(4).above(y).south(z), Blocks.OBSIDIAN);
            }
        }
        var a = pig(h, 3, -1.5);
        var b = pig(h, 3, 1.5);
        shoot(h, npc, new ItemStack(Items.FLINT), new Vec3(1, 0, 0));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(a.hasEffect(MobEffects.POISON) && b.hasEffect(MobEffects.POISON),
                        "both pigs near the impact poisoned"))
                .thenSucceed();
    }

    private static void zeroDamageShotStillHits(GameTestHelper h) {
        var npc = straightShooter(h, -3, 0);
        npc.stats.ranged.setPDamage(0);
        npc.stats.ranged.setPEffect(2);
        var pig = pig(h, 3, 0);
        shootAt(h, npc, new ItemStack(Items.FLINT), pig);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(pig.hasEffect(MobEffects.POISON), "a 0-damage shot still hits (0.001)"))
                .thenSucceed();
    }

    /** An aggressive-faction NPC with {@code item} in its projectile slot (set at spawn). */
    static EntityCustomNpc archer(GameTestHelper h, double dx, double dz, ItemStack item) {
        var npc = NpcCombatGameTests.aggressive(h, dx, dz);
        npc.inventory.setWeapon(DataInventory.PROJECTILE, item);
        return npc;
    }

    /** Every projectile in the level thrown by {@code npc}. */
    static List<EntityProjectile> shotsBy(GameTestHelper h, EntityCustomNpc npc) {
        return h.getLevel().getEntitiesOfClass(EntityProjectile.class, npc.getBoundingBox().inflate(48), p -> p.getOwner() == npc);
    }

    private static void wall(GameTestHelper h, int east) {
        for (int y = 0; y < 5; y++) {
            for (int z = -16; z <= 16; z++) { // the arena's full width: no way round
                h.setBlock(CENTER.east(east).above(y).south(z), Blocks.STONE);
            }
        }
    }

    private static void rangedNpcShootsTarget(GameTestHelper h) {
        var npc = archer(h, -4, 0, new ItemStack(Items.ARROW));
        npc.stats.ranged.setPDamage(3);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(4, 0));
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(player.hits.isEmpty(), "player shot"))
                .thenExecute(() -> {
                    var src = player.getLastDamageSource();
                    h.assertTrue(src != null && src.is(NpcDamageTypes.NPC_PROJECTILE), "hit by a projectile");
                    h.assertTrue(src.getEntity() == npc, "fired by the NPC");
                    h.assertTrue(npc.distanceTo(player) > 5.0f, "shot from range, distance " + npc.distanceTo(player));
                    player.discard();
                })
                .thenSucceed();
    }

    private static void shotCountFiresSeveral(GameTestHelper h) {
        var npc = archer(h, -4, 0, new ItemStack(Items.ARROW));
        npc.stats.ranged.setShotCount(3);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(4, 0));
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(shotsBy(h, npc).isEmpty(), "a volley"))
                .thenExecute(() -> {
                    h.assertValueEqual(3, shotsBy(h, npc).size(), "ShotCount projectiles at once");
                    player.discard();
                })
                .thenSucceed();
    }

    private static void noProjectileItemMeansMelee(GameTestHelper h) {
        var npc = NpcCombatGameTests.aggressive(h, -4, 0);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(4, 0));
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(player.hits.isEmpty(), "player hit"))
                .thenExecute(() -> {
                    h.assertTrue(player.getLastDamageSource().is(NpcDamageTypes.NPC), "melee hit");
                    h.assertTrue(shotsBy(h, npc).isEmpty(), "never shot");
                    player.discard();
                })
                .thenSucceed();
    }

    private static void noShotWithoutSight(GameTestHelper h) {
        var npc = archer(h, -4, 0, new ItemStack(Items.ARROW));
        wall(h, 0);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(4, 0));
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> npc.setTarget(player))
                .thenIdle(80)
                .thenExecute(() -> {
                    h.assertTrue(npc.getTarget() == player, "kept the target, so the test is about sight");
                    h.assertTrue(shotsBy(h, npc).isEmpty(), "no shot through the wall");
                    player.discard();
                })
                .thenSucceed();
    }

    private static void fireIndirect2ShootsWithoutSight(GameTestHelper h) {
        var npc = archer(h, -4, 0, new ItemStack(Items.ARROW));
        npc.stats.ranged.setFireIndirect(2);
        wall(h, 0);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(4, 0));
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> npc.setTarget(player))
                .thenWaitUntil(() -> h.assertFalse(shotsBy(h, npc).isEmpty(), "FireIndirect 2 shoots without sight"))
                .thenExecute(player::discard)
                .thenSucceed();
    }

    private static void aiDisabledNeverShoots(GameTestHelper h) {
        var npc = archer(h, -4, 0, new ItemStack(Items.ARROW));
        npc.ai.setAiDisabled(true);
        var pig = pig(h, 4, 0);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> npc.performRangedAttack(pig, false))
                .thenIdle(2)
                .thenExecute(() -> h.assertTrue(shotsBy(h, npc).isEmpty(), "AIDisabled NPCs never shoot"))
                .thenSucceed();
    }

    private static void killedNpcNeverShoots(GameTestHelper h) {
        var npc = archer(h, -4, 0, new ItemStack(Items.ARROW));
        npc.stats.ranged.setMinDelay(5);
        npc.stats.ranged.setMaxDelay(6);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(4, 0));
        Set<Integer> before = new HashSet<>();
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(shotsBy(h, npc).isEmpty(), "shooting"))
                .thenExecute(() -> NpcDeathGameTests.kill(h, npc))
                .thenWaitUntil(() -> h.assertTrue(npc.isKilled(), "killed"))
                .thenExecute(() -> shotsBy(h, npc).forEach(p -> before.add(p.getId())))
                .thenIdle(60)
                .thenExecute(() -> {
                    for (EntityProjectile p : shotsBy(h, npc)) {
                        h.assertTrue(before.contains(p.getId()), "no new shot after death");
                    }
                    player.discard();
                })
                .thenSucceed();
    }

    private static void outOfRangeWalksCloser(GameTestHelper h) {
        var npc = archer(h, -6, 0, new ItemStack(Items.ARROW));
        npc.stats.ranged.setRange(5);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(6, 0));
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(shotsBy(h, npc).isEmpty(), "shot once close enough"))
                .thenExecute(() -> {
                    h.assertTrue(npc.distanceTo(player) < 6.5f, "walked into MaxFiringRange first, distance " + npc.distanceTo(player));
                    player.discard();
                })
                .thenSucceed();
    }

    /** 2b-3 deferred minor: customnpcs:npc is in #minecraft:panic_causes, so a hit animal panics. */
    private static void npcHitMakesPigPanic(GameTestHelper h) {
        var npc = npc(h, -1, 0);
        Pig pig = h.spawn(EntityType.PIG, NpcCombatGameTests.offset(1, 0));
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> npc.doHurtTarget(h.getLevel(), pig))
                .thenWaitUntil(() -> h.assertTrue(pig.goalSelector.getAvailableGoals().stream()
                        .anyMatch(g -> g.getGoal() instanceof PanicGoal && g.isRunning()), "pig panics"))
                .thenSucceed();
    }

    /**
     * 2b-3 deferred minor: a non-living source is refused only for MaxHurtResistantTime / 2 ticks. 2b-3 writes
     * invulnerableTime = max/2 + 10; canDamage tested it against max/2, so with max 4 such hits were refused
     * for 10 ticks instead of 2.
     */
    private static void nonLivingHitsRespectMaxHurtTime(GameTestHelper h) {
        var npc = npc(h);
        npc.ai.setMaxHurtResistantTime(4);
        npc.stats.setHealthRegen(0);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> h.assertTrue(npc.hurtServer(h.getLevel(), npc.damageSources().generic(), 2f), "first hit"))
                .thenIdle(1)
                .thenExecute(() -> h.assertFalse(npc.hurtServer(h.getLevel(), npc.damageSources().generic(), 2f),
                        "refused inside the 2-tick window"))
                .thenIdle(4)
                .thenExecute(() -> {
                    h.assertTrue(npc.hurtServer(h.getLevel(), npc.damageSources().generic(), 2f), "accepted 5 ticks after the first");
                    h.assertValueEqual(npc.getMaxHealth() - 4, npc.getHealth(), "two hits went through");
                })
                .thenSucceed();
    }

    private static boolean lastHitIs(TestPlayer player, net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> type) {
        var src = player.getLastDamageSource();
        return src != null && src.is(type);
    }

    /** 2b-4 exit: a ranged NPC shoots per DataRanged and switches to melee inside DistanceToMelee, and back. */
    private static void exitRangedNpcShootsThenSwitchesToMelee(GameTestHelper h) {
        var npc = archer(h, -5, 0, new ItemStack(Items.ARROW));
        npc.stats.ranged.setMeleeDistance(4);
        npc.stats.ranged.setPDamage(3);
        npc.stats.melee.setStrength(2);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(5, 0));
        int[] hits = new int[1];
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(!player.hits.isEmpty() && lastHitIs(player, NpcDamageTypes.NPC_PROJECTILE),
                        "shot from 10 blocks"))
                .thenExecute(() -> {
                    player.setHealth(player.getMaxHealth());
                    player.teleportTo(npc.getX() + 2, npc.getY(), npc.getZ());
                    hits[0] = player.hits.size();
                })
                .thenWaitUntil(() -> h.assertTrue(player.hits.size() > hits[0] && lastHitIs(player, NpcDamageTypes.NPC),
                        "hit in melee inside DistanceToMelee"))
                .thenExecute(() -> {
                    player.setHealth(player.getMaxHealth());
                    player.teleportTo(npc.getX() + 10, npc.getY(), npc.getZ());
                    hits[0] = player.hits.size();
                })
                .thenWaitUntil(() -> h.assertTrue(player.hits.size() > hits[0] && lastHitIs(player, NpcDamageTypes.NPC_PROJECTILE),
                        "shot again once out of DistanceToMelee"))
                .thenExecute(player::discard)
                .thenSucceed();
    }

    /** 2b-4 exit: a default NPC (empty projectile slot, friendly faction) never shoots. */
    private static void exitDefaultNpcNeverShoots(GameTestHelper h) {
        var npc = h.spawn(NpcEntities.CUSTOM_NPC.get(), NpcCombatGameTests.offset(-3, 0));
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(3, 0));
        h.runAfterDelay(100, () -> {
            h.assertTrue(shotsBy(h, npc).isEmpty(), "no projectile");
            h.assertTrue(player.hits.isEmpty(), "no hit");
            player.discard();
            h.succeed();
        });
    }

    /**
     * Review fix: a shot stuck in a block that changes to a state still holding it (bottom slab to double
     * slab, farmland trampled to dirt) stays stuck and still despawns; it used to re-stick and come loose
     * every tick, resetting both lifespans for good.
     */
    private static void stuckShotStaysStuckWhenItsBlockGrows(GameTestHelper h) {
        var npc = npc(h, -4, 0);
        var slabPos = CENTER.east(2);
        h.setBlock(slabPos, Blocks.STONE_SLAB);
        EntityProjectile p = new EntityProjectile(h.getLevel(), npc, new ItemStack(Items.ARROW));
        p.applyRanged(npc.stats.ranged);
        p.setPos(h.absoluteVec(Vec3.atBottomCenterOf(slabPos).add(0, 2, 0)));
        p.shoot(0, -1, 0, -90.0f, 0.0f);
        h.getLevel().addFreshEntity(p);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(p.isInGround(), "stuck in the slab"))
                .thenExecute(() -> h.setBlock(slabPos, Blocks.STONE_SLAB.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.DOUBLE)))
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(p.isInGround(), "still stuck in the double slab");
                    p.setTicksInGround(EntityProjectile.LIFESPAN - 2);
                })
                .thenWaitUntil(() -> h.assertTrue(p.isRemoved(), "despawns at the lifespan"))
                .thenSucceed();
    }

    /** Review fix (player-friendly over 1.12.2): an area shot spares the shooter's friends and the shooter. */
    private static void areaShotSparesFriends(GameTestHelper h) {
        var npc = straightShooter(h, -2, 0); // default faction 0, friendly to players
        npc.stats.ranged.setPArea(2);
        npc.stats.ranged.setPEffect(2);
        for (int y = 0; y < 4; y++) {
            for (int z = -2; z <= 2; z++) {
                h.setBlock(CENTER.east(4).above(y).south(z), Blocks.OBSIDIAN);
            }
        }
        var pig = pig(h, 3, -1.5);
        var friend = npc(h, 3, 1.5);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(2.5, 2.5));
        shoot(h, npc, new ItemStack(Items.FLINT), new Vec3(1, 0, 0));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(pig.hasEffect(MobEffects.POISON), "the pig near the impact is poisoned"))
                .thenExecute(() -> {
                    h.assertFalse(player.hasEffect(MobEffects.POISON), "friendly player not poisoned");
                    h.assertValueEqual(player.getMaxHealth(), player.getHealth(), "friendly player not blasted");
                    h.assertFalse(friend.hasEffect(MobEffects.POISON), "same-faction NPC not poisoned");
                    h.assertFalse(npc.hasEffect(MobEffects.POISON), "shooter not poisoned");
                    player.discard();
                })
                .thenSucceed();
    }

    /** Review fix: HitAndRun drops its target while running; the burst must not keep firing then. */
    private static void hitAndRunNeverShootsWhileRunning(GameTestHelper h) {
        var npc = archer(h, -5, 0, new ItemStack(Items.ARROW));
        npc.ai.setTactic(3);
        npc.stats.ranged.setBurstCount(4);
        npc.stats.ranged.setFireRate(1);
        npc.stats.ranged.setMinDelay(1);
        npc.stats.ranged.setMaxDelay(2);
        npc.stats.ranged.setPDamage(0);
        var player = TestPlayer.spawn(h, GameType.SURVIVAL, NpcCombatGameTests.offset(5, 0));
        int[] state = {0, 0, 0}; // last count, ran (target null seen), shots fired while targetless
        boolean[] wasNull = {false};
        h.onEachTick(() -> {
            int count = shotsBy(h, npc).size();
            boolean isNull = npc.getTarget() == null && npc.tickCount > 5;
            if (isNull && wasNull[0] && count > state[0]) {
                state[2]++;
            }
            if (isNull) {
                state[1] = 1;
            }
            wasNull[0] = isNull;
            state[0] = count;
        });
        h.runAfterDelay(200, () -> {
            h.assertTrue(state[1] == 1, "the NPC ran at least once (target cleared)");
            h.assertValueEqual(0, state[2], "shots fired while running with no target");
            player.discard();
            h.succeed();
        });
    }

    /** Review fix: the shot's size is clamped to 1..50 (it drives the hitbox; 1.12.2's GUI allowed 5..20). */
    private static void projectileSizeIsClamped(GameTestHelper h) {
        var npc = npc(h);
        npc.stats.ranged.setPSize(100000);
        EntityProjectile big = new EntityProjectile(h.getLevel(), npc, new ItemStack(Items.FLINT));
        big.applyRanged(npc.stats.ranged);
        h.assertValueEqual(50, big.getSize(), "clamped to 50");
        h.assertTrue(big.getBbWidth() <= 5.0f, "hitbox at most 5, was " + big.getBbWidth());
        npc.stats.ranged.setPSize(0);
        EntityProjectile small = new EntityProjectile(h.getLevel(), npc, new ItemStack(Items.FLINT));
        small.applyRanged(npc.stats.ranged);
        h.assertValueEqual(1, small.getSize(), "clamped to 1");
        h.succeed();
    }
}
