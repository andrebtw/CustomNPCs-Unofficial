package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;
import static noppes.npcs.gametest.NpcCombatGameTests.npc;

import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.entity.projectile.EntityProjectile;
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
}
