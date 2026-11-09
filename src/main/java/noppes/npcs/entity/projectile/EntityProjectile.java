package noppes.npcs.entity.projectile;

import com.mojang.serialization.Codec;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.faction.Faction;
import noppes.npcs.faction.FactionChecks;
import noppes.npcs.registry.NpcDamageTypes;
import noppes.npcs.util.NpcMobEffects;
import noppes.npcs.util.NpcSounds;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import noppes.npcs.entity.data.DataRanged;
import noppes.npcs.registry.NpcEntities;

/**
 * The flying item an NPC shoots, from 1.12.2 {@code noppes.npcs.entity.EntityProjectile}. It carries the
 * {@link DataRanged} projectile settings it was fired with. Flight follows 1.12.2 {@code onUpdate}: no air
 * drag (0.95 when accelerating, 0.8 in water), 0.03 gravity when {@code pPhysics}, acceleration toward the
 * launch direction, arrows and sticky shots stick in blocks and despawn after {@link #LIFESPAN} ticks.
 *
 * <p>Ported differences: hits are worked out on the server only and the in-ground state is synced (1.12.2
 * ran the block ray on both sides); the owner is vanilla's {@code Owner} reference, found again for any
 * entity after a reload (ruling 5); {@code inTile}/{@code inData} became {@code inBlockState}; the hitbox
 * follows {@code size} (1.12.2 sized it before reading the settings). Scripted events are not ported.
 */
public class EntityProjectile extends Projectile {

    /** 1.12.2 config {@code ProjectileLifespan} default (ticks in the air, and in the ground). */
    public static final int LIFESPAN = 1200;

    private static final EntityDataAccessor<ItemStack> DATA_ITEM = SynchedEntityData.defineId(EntityProjectile.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Integer> DATA_VELOCITY = SynchedEntityData.defineId(EntityProjectile.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_SIZE = SynchedEntityData.defineId(EntityProjectile.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TRAIL = SynchedEntityData.defineId(EntityProjectile.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_GRAVITY = SynchedEntityData.defineId(EntityProjectile.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_GLOWS = SynchedEntityData.defineId(EntityProjectile.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_ARROW = SynchedEntityData.defineId(EntityProjectile.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_3D = SynchedEntityData.defineId(EntityProjectile.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_SPIN = SynchedEntityData.defineId(EntityProjectile.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_STICKS = SynchedEntityData.defineId(EntityProjectile.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_IN_GROUND = SynchedEntityData.defineId(EntityProjectile.class, EntityDataSerializers.BOOLEAN);

    public boolean accelerate = false;
    public boolean canBePickedUp = false;
    public int accuracy = 60;
    public int amplify = 0;
    public int arrowShake = 0;
    public int duration = 5;
    public int effect = 0;
    public int explosiveRadius = 0;
    /** {@code pImpact}: knockback level (ruling 3; 1.12.2 never used it). */
    public int punch = 0;
    public int ticksInAir = 0;
    public float damage = 5.0f;
    private int ticksInGround = 0;
    private Vec3 acceleration = Vec3.ZERO;
    @Nullable
    private BlockPos tilePos;
    @Nullable
    private BlockState inBlockState;

    public EntityProjectile(EntityType<? extends EntityProjectile> type, Level level) {
        super(type, level);
    }

    /** 1.12.2 NPC constructor: starts at the thrower's eyes, a little to the side and down. */
    public EntityProjectile(Level level, LivingEntity thrower, ItemStack item) {
        this(NpcEntities.PROJECTILE.get(), level);
        setOwner(thrower);
        entityData.set(DATA_ITEM, item.copy());
        entityData.set(DATA_ARROW, item.is(ItemTags.ARROWS));
        float yaw = thrower.getYRot();
        snapTo(thrower.getX() - Mth.cos(yaw / 180.0f * Mth.PI) * 0.1f, thrower.getEyeY() - 0.1d,
                thrower.getZ() - Mth.sin(yaw / 180.0f * Mth.PI) * 0.1f, yaw, thrower.getXRot());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_ITEM, ItemStack.EMPTY);
        builder.define(DATA_VELOCITY, 10);
        builder.define(DATA_SIZE, 10);
        builder.define(DATA_TRAIL, 0);
        builder.define(DATA_GRAVITY, false);
        builder.define(DATA_GLOWS, false);
        builder.define(DATA_ARROW, false);
        builder.define(DATA_3D, false);
        builder.define(DATA_SPIN, false);
        builder.define(DATA_STICKS, false);
        builder.define(DATA_IN_GROUND, false);
    }

    /** Size drives the hitbox, so it is kept to 1..50 (0.1 to 5 blocks; the 1.12.2 GUI allowed 5..20). */
    static int clampSize(int size) {
        return Math.clamp(size, 1, 50);
    }

    /** 1.12.2 {@code getStatProperties}. */
    public void applyRanged(DataRanged r) {
        damage = r.getPDamage();
        punch = r.getPImpact();
        accelerate = r.isAccelerate();
        explosiveRadius = r.getPArea();
        effect = r.getPEffect();
        duration = r.getPDur();
        amplify = r.getPEffAmp();
        entityData.set(DATA_TRAIL, r.getPTrail());
        entityData.set(DATA_SIZE, clampSize(r.getPSize()));
        entityData.set(DATA_GLOWS, r.isGlows());
        entityData.set(DATA_VELOCITY, r.getPSpeed());
        entityData.set(DATA_GRAVITY, r.isPhysics());
        entityData.set(DATA_3D, r.isRender3D());
        entityData.set(DATA_SPIN, r.isSpin());
        entityData.set(DATA_STICKS, r.isStick());
    }

    /**
     * 1.12.2 {@code shoot(x, y, z, angle, inaccuracy)}: heads along the offset, at pitch {@code angle} when
     * the shot has gravity (else straight at it), with 1.12.2's one degree of lift and gaussian spread.
     */
    public void shoot(double dx, double dy, double dz, float angle, float inaccuracy) {
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.atan2(dx, dz) * 180.0f / Mth.PI;
        float pitch = hasGravity() ? angle : (float) Math.atan2(dy, horizontal) * 180.0f / Mth.PI;
        setYRot(yaw);
        yRotO = yaw;
        setXRot(pitch);
        xRotO = pitch;
        double mx = Mth.sin(yaw / 180.0f * Mth.PI) * Mth.cos(pitch / 180.0f * Mth.PI);
        double mz = Mth.cos(yaw / 180.0f * Mth.PI) * Mth.cos(pitch / 180.0f * Mth.PI);
        double my = Mth.sin((pitch + 1.0f) / 180.0f * Mth.PI);
        mx += random.nextGaussian() * 0.0075d * inaccuracy;
        mz += random.nextGaussian() * 0.0075d * inaccuracy;
        my += random.nextGaussian() * 0.0075d * inaccuracy;
        setDeltaMovement(new Vec3(mx, my, mz).scale(getSpeed()));
        acceleration = len > 0.0d ? new Vec3(dx / len * 0.1d, dy / len * 0.1d, dz / len * 0.1d) : Vec3.ZERO;
        ticksInGround = 0;
    }

    @Override
    public void tick() {
        super.tick();
        boolean server = !level().isClientSide();
        if (effect == 1 && !isInGround()) {
            igniteForSeconds(1.0f);
        }
        if (server && !isInGround() && sticksOrArrow() && tilePos != null && insideTile()) {
            setInGround(true);
        }
        if (arrowShake > 0) {
            arrowShake--;
        }
        if (isInGround()) {
            if (server) {
                BlockState now = tilePos == null ? null : level().getBlockState(tilePos);
                if (now != null && now != inBlockState && insideTile()) {
                    inBlockState = now; // the block changed but still holds the shot (slab to double slab)
                }
                if (now != null && now == inBlockState) {
                    if (++ticksInGround >= LIFESPAN) {
                        discard();
                    }
                } else {
                    setInGround(false);
                    setDeltaMovement(getDeltaMovement().multiply(random.nextFloat() * 0.2f, random.nextFloat() * 0.2f,
                            random.nextFloat() * 0.2f));
                    ticksInGround = 0;
                    ticksInAir = 0;
                }
            }
            return;
        }
        ticksInAir++;
        if (server && ticksInAir >= LIFESPAN) {
            discard();
            return;
        }
        Vec3 from = position();
        Vec3 motion = getDeltaMovement();
        HitResult hit = level().clip(new ClipContext(from, from.add(motion), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (server) {
            Vec3 to = hit.getType() != HitResult.Type.MISS ? hit.getLocation() : from.add(motion);
            AABB box = getBoundingBox().expandTowards(motion).inflate(1.0d);
            EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(level(), this, from, to, box, this::canHitEntity, 0.3f);
            if (entityHit != null) {
                hit = entityHit;
            }
            if (hit.getType() != HitResult.Type.MISS
                    && !net.neoforged.neoforge.event.EventHooks.onProjectileImpact(this, hit)) {
                entityData.set(DATA_SPIN, false);
                onImpact(hit);
            }
            if (isRemoved() || isInGround()) {
                return;
            }
        }
        motion = getDeltaMovement();
        setPos(getX() + motion.x, getY() + motion.y, getZ() + motion.z);
        setYRot((float) Math.atan2(motion.x, motion.z) * 180.0f / Mth.PI);
        setXRot((float) Math.atan2(motion.y, motion.horizontalDistance()) * 180.0f / Mth.PI);
        if (isRotating()) {
            setXRot(getXRot() - ticksInAir % 15 * (isBlock() ? 10 : 20) * getSpeed());
        }
        float factor = accelerate ? 0.95f : 1.0f;
        if (isInWater()) {
            if (!server) {
                for (int i = 0; i < 4; i++) {
                    level().addParticle(ParticleTypes.BUBBLE, getX() - motion.x * 0.25d, getY() - motion.y * 0.25d,
                            getZ() - motion.z * 0.25d, motion.x, motion.y, motion.z);
                }
            }
            factor = 0.8f;
        }
        motion = motion.scale(factor);
        if (hasGravity()) {
            motion = motion.add(0.0d, -ProjectileMath.GRAVITY, 0.0d);
        }
        if (accelerate) {
            motion = motion.add(acceleration);
        }
        setDeltaMovement(motion);
        if (!server) {
            ParticleOptions trail = trailParticle(getTrail());
            if (trail != null) {
                level().addParticle(trail, getX(), getY(), getZ(), 0.0d, 0.0d, 0.0d);
            }
        }
        applyEffectsFromBlocks();
    }

    /** 1.12.2 {@code ParticleType.getMCType}; null for none or unknown. */
    @Nullable
    static ParticleOptions trailParticle(int type) {
        return switch (type) {
            case 1 -> ParticleTypes.SMOKE;
            case 2 -> ParticleTypes.PORTAL;
            case 3 -> new DustParticleOptions(0xFF0000, 1.0f);
            case 4 -> ParticleTypes.ENCHANTED_HIT;
            case 5 -> ParticleTypes.LARGE_SMOKE;
            case 6 -> ParticleTypes.WITCH;
            case 7 -> ParticleTypes.ENCHANT;
            case 8 -> ParticleTypes.CRIT;
            default -> null;
        };
    }

    private boolean insideTile() {
        VoxelShape shape = level().getBlockState(tilePos).getCollisionShape(level(), tilePos);
        for (AABB aabb : shape.toAabbs()) {
            if (aabb.move(tilePos).contains(position())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Hit filter: pickable, not the thrower in its first 25 ticks of flight, and not the thrower's friends
     * (1.12.2 dropped such a hit after picking it, which also skipped a target or wall behind it that tick).
     */
    @Override
    protected boolean canHitEntity(Entity target) {
        if (!target.canBeHitByProjectile()) {
            return false;
        }
        if (ownedBy(target) && ticksInAir < 25) {
            return false;
        }
        return !isFriendOfThrower(target);
    }

    /**
     * 1.12.2 {@code isOnSameTeam} of the throwing NPC (players its faction is friendly to, its owner, NPCs of
     * its faction), plus players that cannot be hurt (1.12.2 {@code disableDamage}).
     */
    public boolean isFriendOfThrower(Entity hit) {
        if (hit instanceof Player player && player.getAbilities().invulnerable) {
            return true;
        }
        if (!(getOwner() instanceof EntityCustomNpc npc)) {
            return false;
        }
        Faction faction = npc.getFaction();
        if (hit instanceof Player player) {
            return faction != null && FactionChecks.isFriendlyToPlayer(faction, player);
        }
        if (hit == npc.getOwner()) {
            return true;
        }
        if (hit instanceof EntityCustomNpc other) {
            Faction theirs = other.getFaction();
            return faction != null && theirs != null && faction.id == theirs.id;
        }
        return false;
    }

    /** 1.12.2 {@code onImpact} without the scripted event. Server only. */
    protected void onImpact(HitResult hit) {
        ServerLevel level = (ServerLevel) level();
        playImpactSound(hit.getType() == HitResult.Type.ENTITY);
        if (hit instanceof EntityHitResult entityHit) {
            hitEntity(level, entityHit.getEntity());
        } else if (hit instanceof BlockHitResult blockHit) {
            BlockState state = level.getBlockState(blockHit.getBlockPos());
            state.onProjectileHit(level, state, blockHit, this);
            if (sticksOrArrow()) {
                stick(blockHit, state);
            } else {
                breakParticles(level, blockPosition());
            }
        }
        if (isRemoved()) {
            return;
        }
        if (explosiveRadius > 0) {
            Entity owner = getOwner();
            level.explode(owner == null ? this : owner, null, new ExplosionDamageCalculator() {
                @Override
                public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
                    return !sparedByArea(entity) && super.shouldDamageEntity(explosion, entity);
                }
            }, getX(), getY(), getZ(), explosiveRadius, effect == 1, Level.ExplosionInteraction.MOB);
            if (effect != 0) {
                double r = explosiveRadius * 2.0d;
                for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r))) {
                    if (!sparedByArea(living)) {
                        applyEffect(living);
                    }
                }
                level.levelEvent(LevelEvent.PARTICLES_SPELL_POTION_SPLASH, blockPosition(), potionColor(effect));
            }
            discard();
            return;
        }
        if (!sticksOrArrow()) {
            discard();
        }
    }

    /**
     * The shooter and its friends are spared by area shots (player-friendly over 1.12.2, which blasted and
     * poisoned everyone around, the shooter and the players it escorts included).
     */
    private boolean sparedByArea(Entity entity) {
        return entity == getOwner() || isFriendOfThrower(entity);
    }

    private void hitEntity(ServerLevel level, Entity entity) {
        float amount = damage == 0.0f ? 0.001f : damage;
        if (entity.hurtServer(level, NpcDamageTypes.npcProjectile(this, getOwner()), amount)) {
            if (entity instanceof LivingEntity living && sticksOrArrow()) {
                living.setArrowCount(living.getArrowCount() + 1);
                if (!(entity instanceof EnderMan)) {
                    discard();
                }
            }
            if (punch > 0 && entity instanceof LivingEntity living) {
                // Ruling 3: 1.12.2 never applied pImpact; vanilla Punch (AbstractArrow.doKnockback).
                double resist = Math.max(0.0d, 1.0d - living.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
                Vec3 push = getDeltaMovement().multiply(1.0d, 0.0d, 1.0d).normalize().scale(punch * 0.6d * resist);
                if (push.lengthSqr() > 0.0d) {
                    living.push(push.x, 0.1d, push.z);
                }
            }
            if (isBlock() || !sticksOrArrow()) {
                breakParticles(level, entity.blockPosition());
            }
            if (entity instanceof LivingEntity living) {
                applyEffect(living);
            }
        } else if (hasGravity() && sticksOrArrow()) {
            setDeltaMovement(getDeltaMovement().scale(-0.1d));
            setYRot(getYRot() + 180.0f);
            yRotO += 180.0f;
            ticksInAir = 0;
        }
    }

    /** 1.12.2: fire ({@code effect} 1) for {@code duration} seconds, or the legacy potion id. */
    private void applyEffect(LivingEntity living) {
        if (effect == 1) {
            living.igniteForSeconds(duration);
        } else if (effect != 0) {
            Holder<MobEffect> mobEffect = NpcMobEffects.byLegacyId(effect);
            if (mobEffect != null) {
                living.addEffect(new MobEffectInstance(mobEffect, duration * 20, amplify), getEffectSource());
            }
        }
    }

    /** Block items break like blocks (level event 2001); other items burst into 8 item particles. */
    private void breakParticles(ServerLevel level, BlockPos pos) {
        ItemStack item = getItem();
        if (item.getItem() instanceof BlockItem blockItem) {
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(blockItem.getBlock().defaultBlockState()));
        } else if (!item.isEmpty()) {
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, item), getX(), getY(), getZ(), 8, 0.15d, 0.2d, 0.15d, 0.0d);
        }
    }

    /** 1.12.2 {@code getPotionColor}: the splash colour of the area effect. */
    static int potionColor(int effect) {
        return switch (effect) {
            case 2, 3 -> 32660;
            case 4 -> 32696;
            case 5 -> 32698;
            case 6, 8 -> 32732;
            case 7 -> 15;
            default -> 0;
        };
    }

    /** 1.12.2 impact callback of NPC shots: the hit (entity) or ground (block) sound. */
    private void playImpactSound(boolean entityHit) {
        if (getOwner() instanceof EntityCustomNpc npc) {
            String sound = entityHit ? npc.stats.ranged.getHitSound() : npc.stats.ranged.getGroundSound();
            float pitch = 1.2f / (random.nextFloat() * 0.2f + 0.9f);
            NpcSounds.play(level(), getX(), getY(), getZ(), sound, SoundSource.NEUTRAL, 1.0f, pitch);
        }
    }

    /** 1.12.2: sticks just in front of the hit point and falls under gravity once it comes loose. */
    private void stick(BlockHitResult hit, BlockState state) {
        tilePos = hit.getBlockPos();
        inBlockState = state;
        Vec3 motion = hit.getLocation().subtract(position());
        Vec3 back = motion.lengthSqr() > 1.0E-7d ? motion.normalize().scale(0.05d) : Vec3.ZERO;
        setPos(hit.getLocation().subtract(back));
        setDeltaMovement(motion);
        setInGround(true);
        arrowShake = 7;
        entityData.set(DATA_GRAVITY, true);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SIZE.equals(key)) {
            refreshDimensions();
        } else if (DATA_IN_GROUND.equals(key) && isInGround() && level().isClientSide()) {
            arrowShake = 7;
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        float s = getSize() / 10.0f;
        return EntityDimensions.scalable(s, s);
    }

    /** 1.12.2 {@code isInRangeToRenderDist}. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double d = getBoundingBox().getSize() * 4.0d * 64.0d;
        return distance < d * d;
    }

    /** 1.12.2 {@code getDisplayName}: named after the item it carries. */
    @Override
    protected Component getTypeName() {
        ItemStack item = getItem();
        return item.isEmpty() ? super.getTypeName() : item.getHoverName();
    }

    public ItemStack getItem() { return entityData.get(DATA_ITEM); }
    public int getSize() { return entityData.get(DATA_SIZE); }
    public float getSpeed() { return entityData.get(DATA_VELOCITY) / 10.0f; }
    public int getTrail() { return entityData.get(DATA_TRAIL); }
    public boolean hasGravity() { return entityData.get(DATA_GRAVITY); }
    public boolean glows() { return entityData.get(DATA_GLOWS); }
    public boolean isArrow() { return entityData.get(DATA_ARROW); }
    public boolean isBlock() { return getItem().getItem() instanceof BlockItem; }
    public boolean is3D() { return entityData.get(DATA_3D) || isBlock(); }
    public boolean isRotating() { return entityData.get(DATA_SPIN); }
    public boolean sticksToWalls() { return is3D() && entityData.get(DATA_STICKS); }
    public boolean isInGround() { return entityData.get(DATA_IN_GROUND); }
    protected boolean sticksOrArrow() { return isArrow() || sticksToWalls(); }

    private void setInGround(boolean value) {
        entityData.set(DATA_IN_GROUND, value);
    }

    /** For tests: how long a stuck shot has been in the ground. */
    public void setTicksInGround(int ticks) {
        ticksInGround = ticks;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        if (tilePos != null) {
            out.putShort("xTile", (short) tilePos.getX());
            out.putShort("yTile", (short) tilePos.getY());
            out.putShort("zTile", (short) tilePos.getZ());
        }
        out.storeNullable("inBlockState", BlockState.CODEC, inBlockState);
        out.putByte("shake", (byte) arrowShake);
        out.putBoolean("inGround", isInGround());
        out.putBoolean("isArrow", isArrow());
        Vec3 m = getDeltaMovement();
        out.store("direction", Codec.DOUBLE.listOf(), List.of(m.x, m.y, m.z));
        out.store("acceleration", Vec3.CODEC, acceleration);
        out.putBoolean("canBePickedUp", canBePickedUp);
        if (!getItem().isEmpty()) {
            out.store("Item", ItemStack.CODEC, getItem());
        }
        out.putFloat("damagev2", damage);
        out.putInt("punch", punch);
        out.putInt("size", getSize());
        out.putInt("velocity", entityData.get(DATA_VELOCITY));
        out.putInt("explosiveRadius", explosiveRadius);
        out.putInt("effectDuration", duration);
        out.putInt("effectAmplifier", amplify);
        out.putBoolean("gravity", hasGravity());
        out.putBoolean("accelerate", accelerate);
        out.putBoolean("glows", glows());
        out.putInt("PotionEffect", effect);
        out.putInt("trailenum", getTrail());
        out.putBoolean("Render3D", entityData.get(DATA_3D));
        out.putBoolean("Spins", isRotating());
        out.putBoolean("Sticks", entityData.get(DATA_STICKS));
        out.putInt("accuracy", accuracy);
        out.putInt("ticksInGround", ticksInGround);
        out.putInt("ticksInAir", ticksInAir);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        var x = in.getInt("xTile");
        tilePos = x.isPresent() ? new BlockPos(x.get(), in.getShortOr("yTile", (short) 0), in.getShortOr("zTile", (short) 0)) : null;
        inBlockState = in.read("inBlockState", BlockState.CODEC).orElse(null);
        arrowShake = in.getByteOr("shake", (byte) 0) & 0xFF;
        setInGround(in.getBooleanOr("inGround", false));
        entityData.set(DATA_ARROW, in.getBooleanOr("isArrow", false));
        in.read("direction", Codec.DOUBLE.listOf()).filter(l -> l.size() == 3)
                .ifPresent(l -> setDeltaMovement(new Vec3(l.get(0), l.get(1), l.get(2))));
        acceleration = in.read("acceleration", Vec3.CODEC).orElse(Vec3.ZERO);
        canBePickedUp = in.getBooleanOr("canBePickedUp", false);
        damage = in.getFloatOr("damagev2", damage);
        punch = in.getIntOr("punch", 0);
        entityData.set(DATA_SIZE, clampSize(in.getIntOr("size", 10)));
        entityData.set(DATA_VELOCITY, in.getIntOr("velocity", 10));
        explosiveRadius = in.getIntOr("explosiveRadius", 0);
        duration = in.getIntOr("effectDuration", 5);
        amplify = in.getIntOr("effectAmplifier", 0);
        entityData.set(DATA_GRAVITY, in.getBooleanOr("gravity", false));
        accelerate = in.getBooleanOr("accelerate", false);
        entityData.set(DATA_GLOWS, in.getBooleanOr("glows", false));
        effect = in.getIntOr("PotionEffect", 0);
        entityData.set(DATA_TRAIL, in.getIntOr("trailenum", 0));
        entityData.set(DATA_3D, in.getBooleanOr("Render3D", false));
        entityData.set(DATA_SPIN, in.getBooleanOr("Spins", false));
        entityData.set(DATA_STICKS, in.getBooleanOr("Sticks", false));
        accuracy = in.getIntOr("accuracy", 60);
        ticksInGround = in.getIntOr("ticksInGround", 0);
        ticksInAir = in.getIntOr("ticksInAir", 0);
        ItemStack item = in.read("Item", ItemStack.CODEC).orElse(ItemStack.EMPTY);
        if (item.isEmpty()) {
            discard(); // 1.12.2 setDead
        } else {
            entityData.set(DATA_ITEM, item);
        }
    }
}
