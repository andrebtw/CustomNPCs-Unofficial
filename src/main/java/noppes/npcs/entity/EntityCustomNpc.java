package noppes.npcs.entity;

import java.util.Random;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import noppes.npcs.ai.attack.AbstractTacticGoal;
import noppes.npcs.ai.attack.AvoidTargetGoal;
import noppes.npcs.ai.attack.CommanderGoal;
import noppes.npcs.ai.attack.PounceTargetGoal;
import noppes.npcs.ai.movement.NpcPanicGoal;
import noppes.npcs.ai.movement.SprintToTargetGoal;
import noppes.npcs.ai.attack.DodgeGoal;
import noppes.npcs.ai.attack.StalkGoal;
import noppes.npcs.ai.attack.HitAndRunGoal;
import noppes.npcs.ai.attack.NoTacticGoal;
import noppes.npcs.ai.attack.SurroundGoal;
import net.minecraft.world.phys.Vec3;
import noppes.npcs.ai.attack.OnslaughtGoal;
import noppes.npcs.entity.data.DataMelee;
import noppes.npcs.util.NpcMobEffects;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.ai.CombatHandler;
import noppes.npcs.ai.NpcMath;
import noppes.npcs.ai.NpcSight;
import noppes.npcs.ai.selector.NpcAttackSelector;
import noppes.npcs.ai.target.NpcClearTargetGoal;
import noppes.npcs.ai.target.NpcClosestTargetGoal;
import noppes.npcs.client.NpcTextures;
import noppes.npcs.entity.data.DataAI;
import noppes.npcs.entity.data.DataAdvanced;
import noppes.npcs.entity.data.DataDisplay;
import noppes.npcs.entity.data.DataInventory;
import noppes.npcs.entity.data.DataStats;
import noppes.npcs.faction.Faction;
import noppes.npcs.faction.FactionChecks;
import noppes.npcs.faction.FactionRegistry;
import noppes.npcs.registry.NpcDamageTypes;
import noppes.npcs.entity.combat.NpcBlocking;
import noppes.npcs.entity.combat.NpcRespawn;
import noppes.npcs.util.NpcNames;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Custom NPC. Replaces 1.12.2 EntityNPCInterface/EntityCustomNpc for the display, stats, AI,
 * inventory and faction data; combat behaviour, roles and model parts come in later stages.
 */
public class EntityCustomNpc extends PathfinderMob {

    public static final EntityDataAccessor<String> DATA_TEXTURE =
            SynchedEntityData.defineId(EntityCustomNpc.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<Float> DATA_SIZE =
            SynchedEntityData.defineId(EntityCustomNpc.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Integer> DATA_SHOW_NAME =
            SynchedEntityData.defineId(EntityCustomNpc.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<String> DATA_TITLE =
            SynchedEntityData.defineId(EntityCustomNpc.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<Integer> DATA_FACTION =
            SynchedEntityData.defineId(EntityCustomNpc.class, EntityDataSerializers.INT);
    /** 1.12.2 {@code Attacking}: in combat (set by {@link CombatHandler}). */
    public static final EntityDataAccessor<Boolean> DATA_ATTACKING =
            SynchedEntityData.defineId(EntityCustomNpc.class, EntityDataSerializers.BOOLEAN);
    /** 1.12.2 {@code IsDead}: the killed state (lying body waiting to respawn). */
    public static final EntityDataAccessor<Boolean> DATA_KILLED =
            SynchedEntityData.defineId(EntityCustomNpc.class, EntityDataSerializers.BOOLEAN);
    /** {@code HideBodyWhenKilled}, for the renderer and {@link #isPickable()}. */
    public static final EntityDataAccessor<Boolean> DATA_HIDE_BODY =
            SynchedEntityData.defineId(EntityCustomNpc.class, EntityDataSerializers.BOOLEAN);
    /** Upper bound for {@link #deathTime} while killed (vanilla saves it as a short). */
    private static final int MAX_DEATH_TIME = 100;

    /** Vanilla slots the NPC's gear is shown in; vanilla never drops them (DropChances 0). */
    private static final EquipmentSlot[] GEAR_SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    public final DataDisplay display = new DataDisplay(this::applyDisplay);
    public final DataStats stats = new DataStats(this::applyStats);
    public final DataAI ai = new DataAI(this::applyAi);
    public final DataInventory inventory = new DataInventory(this::applyInventory);
    public final DataAdvanced advanced = new DataAdvanced(this::applyAdvanced);
    public final CombatHandler combat = new CombatHandler(this);

    /** The attack tactic goal (1.12.2 {@code aiAttackTarget}); null when the NPC has none. */
    @Nullable
    public AbstractTacticGoal tacticGoal;
    /** The commander NPC this one follows into battle (1.12.2 {@code aiOwnerNPC}). */
    @Nullable
    public EntityCustomNpc aiOwnerNpc;

    /** Set when AI-relevant data changes; the goals are rebuilt on the next server tick (1.12.2 updateAI). */
    private boolean goalsDirty = true;
    /** 1.12.2 {@code killedTime}: wall-clock millis after which a killed NPC may respawn; 0 when unset. */
    private long killedTime = 0L;
    /** True while {@link #hurtServer} handles a hit of 0 damage or less. */
    private boolean zeroDamageHit = false;

    public EntityCustomNpc(EntityType<? extends EntityCustomNpc> type, Level level) {
        super(type, level);
        // Only the server picks a name; clients receive it through CustomName. A loaded NPC
        // overwrites this in readAdditionalSaveData, so it is never re-rolled.
        if (!level.isClientSide()) {
            display.setName(NpcNames.randomName(new Random()));
        }
        applyDisplay();
        applyStats();
        applyAi();
        applyInventory();
        applyAdvanced();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.FOLLOW_RANGE, 16.0)
                .add(Attributes.ATTACK_DAMAGE, 2.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_TEXTURE, DataDisplay.DEFAULT_TEXTURE);
        builder.define(DATA_SIZE, DataDisplay.DEFAULT_SIZE);
        builder.define(DATA_SHOW_NAME, 0);
        builder.define(DATA_TITLE, "");
        builder.define(DATA_FACTION, 0);
        builder.define(DATA_ATTACKING, false);
        builder.define(DATA_KILLED, false);
        builder.define(DATA_HIDE_BODY, false);
    }

    /** Goals are built by {@link #rebuildGoals()} on the first server tick, once the data is loaded. */
    @Override
    protected void registerGoals() {
    }

    /**
     * 1.12.2 {@code updateTasks()}: stops and drops every goal, then adds the ones the current data
     * asks for. Server only.
     */
    public void rebuildGoals() {
        if (ai == null || level().isClientSide()) {
            return;
        }
        goalsDirty = false;
        clearGoals(goalSelector);
        clearGoals(targetSelector);
        tacticGoal = null;
        aiOwnerNpc = null;
        if (isKilled()) { // 1.12.2 updateTasks: a killed NPC gets no goals at all
            return;
        }
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
        // Owner goals (1.12.2 EntityAIOwnerHurtByTarget/OwnerHurtTarget) come with roles.
        targetSelector.addGoal(0, new NpcClearTargetGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NpcClosestTargetGoal(this, 4, new NpcAttackSelector(this)));
        addResponseGoals();
    }

    /**
     * 1.12.2 {@code setResponse()}: sprinting, then the OnAttack response (0 fight, with pounce and
     * the tactic; 1 panic; 2 retreat; 3 nothing).
     */
    private void addResponseGoals() {
        if (ai.isAiDisabled()) {
            // 1.12.2 keeps an Onslaught goal; doHurtTarget refuses every hit.
            tacticGoal = new OnslaughtGoal(this);
            goalSelector.addGoal(3, tacticGoal);
            return;
        }
        if (ai.isCanSprint()) {
            goalSelector.addGoal(1, new SprintToTargetGoal(this));
        }
        if (ai.getOnAttack() == 1) {
            goalSelector.addGoal(2, new NpcPanicGoal(this, 1.2d));
        } else if (ai.getOnAttack() == 2) {
            tacticGoal = new AvoidTargetGoal(this);
        } else if (ai.getOnAttack() == 0) {
            if (ai.isCanLeap()) {
                goalSelector.addGoal(2, new PounceTargetGoal(this));
            }
            tacticGoal = switch (ai.getTactic()) {
                case 1 -> new DodgeGoal(this);
                case 2 -> new SurroundGoal(this);
                case 3 -> new HitAndRunGoal(this);
                case 4 -> new CommanderGoal(this);
                case 5 -> new StalkGoal(this);
                case 6 -> new NoTacticGoal(this);
                default -> new OnslaughtGoal(this);
            };
        }
        if (tacticGoal != null) {
            goalSelector.addGoal(3, tacticGoal);
        }
    }

    private static void clearGoals(GoalSelector selector) {
        for (WrappedGoal goal : selector.getAvailableGoals()) {
            if (goal.isRunning()) {
                goal.stop();
            }
        }
        selector.removeAllGoals(goal -> true);
    }

    private void markGoalsDirty() {
        goalsDirty = true;
    }

    /** Pushes display fields into synced data, the custom name and the SCALE attribute. */
    private void applyDisplay() {
        if (level().isClientSide()) {
            return;
        }
        entityData.set(DATA_TEXTURE, display.getTexture());
        entityData.set(DATA_SIZE, display.getSize());
        entityData.set(DATA_SHOW_NAME, display.getShowName());
        entityData.set(DATA_TITLE, display.getTitle());
        String name = display.getName();
        setCustomName(name.isEmpty() ? null : Component.literal(name));
        getAttribute(Attributes.SCALE).setBaseValue(display.scale());
    }

    /** Maps stats onto vanilla attributes. Lowering MAX_HEALTH clamps current health (LivingEntity). */
    private void applyStats() {
        if (level().isClientSide()) {
            return;
        }
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(stats.getMaxHealth());
        if (getHealth() > getMaxHealth()) {
            setHealth(getMaxHealth());
        }
        getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(stats.getAggroRange());
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(stats.melee.getStrength());
        entityData.set(DATA_HIDE_BODY, stats.isHideKilledBody());
        markGoalsDirty();
    }

    /** Movement attributes from DataAI (1.12.2 setWalkingSpeed / stepHeight). */
    private void applyAi() {
        if (level().isClientSide()) {
            return;
        }
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(ai.walkSpeed());
        getAttribute(Attributes.STEP_HEIGHT).setBaseValue(ai.getStepHeight());
        markGoalsDirty();
    }

    /**
     * Shows the DataInventory gear in the vanilla slots (so the humanoid layers render it) and keeps
     * vanilla from dropping it: NPC drops are DataInventory's job (2b-3).
     */
    private void applyInventory() {
        if (level().isClientSide()) {
            return;
        }
        for (EquipmentSlot slot : GEAR_SLOTS) {
            ItemStack stack = inventoryStack(slot);
            if (getItemBySlot(slot) != stack) {
                super.setItemSlot(slot, stack, false);
            }
            setDropChance(slot, 0.0f);
        }
    }

    private void applyAdvanced() {
        if (level().isClientSide()) {
            return;
        }
        // The effective faction (an unknown id falls back to the first one), as 1.12.2 synced
        // faction.id. A later registry change is picked up on the next applyAdvanced.
        Faction faction = getFaction();
        entityData.set(DATA_FACTION, faction == null ? advanced.getFactionId() : faction.id);
        markGoalsDirty();
    }

    private ItemStack inventoryStack(EquipmentSlot slot) {
        return switch (slot) {
            case MAINHAND -> inventory.getWeapon(DataInventory.MAIN_HAND);
            case OFFHAND -> inventory.getWeapon(DataInventory.OFF_HAND);
            case HEAD -> inventory.getArmor(DataInventory.HEAD);
            case CHEST -> inventory.getArmor(DataInventory.CHEST);
            case LEGS -> inventory.getArmor(DataInventory.LEGS);
            case FEET -> inventory.getArmor(DataInventory.FEET);
            default -> ItemStack.EMPTY;
        };
    }

    /**
     * Keeps DataInventory in step with vanilla equipment changes (/item replace, dispensers), so they
     * survive the next applyInventory and a reload. Same idea as setCustomName; the setters' change
     * check stops the recursion.
     */
    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack, boolean insideTransaction) {
        super.setItemSlot(slot, stack, insideTransaction);
        if (inventory == null || level().isClientSide()) {
            return;
        }
        switch (slot) {
            case MAINHAND -> inventory.setWeapon(DataInventory.MAIN_HAND, stack);
            case OFFHAND -> inventory.setWeapon(DataInventory.OFF_HAND, stack);
            case HEAD -> inventory.setArmor(DataInventory.HEAD, stack);
            case CHEST -> inventory.setArmor(DataInventory.CHEST, stack);
            case LEGS -> inventory.setArmor(DataInventory.LEGS, stack);
            case FEET -> inventory.setArmor(DataInventory.FEET, stack);
            default -> { }
        }
    }

    /**
     * The NPC's faction. An id missing from the registry falls back to the first faction without
     * changing the saved FactionID. Null on the client, where the registry does not exist; use
     * {@link #getSyncedFaction()} there.
     */
    @Nullable
    public Faction getFaction() {
        if (!(level() instanceof ServerLevel serverLevel)) {
            return null;
        }
        return FactionRegistry.get(serverLevel.getServer()).getOrFirst(advanced.getFactionId());
    }

    /**
     * Seam for 1.12.2 getOwner() (scene owner, follower/companion roles, follower job). Roles and
     * jobs are not ported yet, so an NPC never has an owner.
     */
    @Nullable
    public LivingEntity getOwner() {
        return null;
    }

    /**
     * Vanilla raises a slot's drop chance to 2 when the mob picks an item up. NPC gear never drops
     * through vanilla (DataInventory owns drops), so the chance stays 0.
     */
    @Override
    public void setGuaranteedDrop(EquipmentSlot slot) {
    }

    public boolean isAttacking() {
        return entityData.get(DATA_ATTACKING);
    }

    public void setAttacking(boolean attacking) {
        entityData.set(DATA_ATTACKING, attacking);
    }

    /** 1.12.2 {@code isFollower}: has an owner (scene, follower/companion role, follower job). */
    public boolean isFollower() {
        return getOwner() != null;
    }

    /** Whether the attack goal lets the target goals pick a new target (HitAndRun says no while running). */
    public boolean canNewAttack() {
        return tacticGoal == null || tacticGoal.canNewAttack();
    }

    /**
     * 1.12.2 {@code Util.jumpTowards}: a ballistic leap at {@code pos}. As in 1.12.2 the launch vector
     * is a unit vector (its {@code scale(speed)} result was discarded), and {@code speed} only shapes
     * the pitch.
     */
    public void jumpTowards(float speed, Vec3 pos) {
        double x = pos.x - getX();
        double y = pos.y - getBoundingBox().minY;
        double z = pos.z - getZ();
        float pitch = launchPitch(speed, y, Math.sqrt(x * x + z * z));
        float yaw = (float) (Math.atan2(x, z) * 180.0d / Math.PI);
        float pi = (float) Math.PI;
        setDeltaMovement(Math.sin(yaw / 180.0f * pi) * Math.cos(pitch / 180.0f * pi),
                Math.sin((pitch + 1.0f) / 180.0f * pi),
                Math.cos(yaw / 180.0f * pi) * Math.cos(pitch / 180.0f * pi));
        hurtMarked = true;
    }

    /** 1.12.2 {@code Util.getPitch}: launch angle (degrees) for speed, height and distance, g = 0.2. */
    static float launchPitch(float speed, double y, double horizontalDist) {
        float g = 0.2f;
        float s2 = speed * speed;
        double a = g * horizontalDist;
        double b = g * horizontalDist * horizontalDist + 2.0d * y * s2;
        double c = (double) (s2 * s2) - g * b;
        if (c < 0.0d) {
            return 90.0f;
        }
        float d = s2 - (float) Math.sqrt(c);
        return (float) (Math.atan2(d, a) * 180.0d / Math.PI);
    }

    /** 1.12.2 {@code canSee}: the sensing cache (one answer per entity per tick) over {@link #hasLineOfSight}. */
    public boolean canSee(Entity entity) {
        return getSensing().hasLineOfSight(entity);
    }

    /**
     * 1.12.2 {@code canEntityBeSeen} per DirectLOS. Every mode but DEAF is limited to the aggro range
     * (eye to eye, a quarter of it while "sleeping"). NORMAL: a free line (vanilla collider clip).
     * DEAF: never. BLIND: no line needed. NONE: no line needed, and no invisibility roll. WARY, CALM,
     * REALISTIC: a free line and the target within the 60 degree view cone; WARY and REALISTIC may also
     * sense a target outside the cone ({@link NpcSight#senseChance}); none of the three see while
     * sleeping. Every mode but NORMAL and NONE rolls {@link NpcSight#invisibleChance} for an invisible
     * living target, players included (user ruling; 1.12.2 tested {@code EntityLiving}, i.e. mobs only).
     */
    @Override
    public boolean hasLineOfSight(Entity target) {
        int mode = ai.getSeeTarget();
        if (mode == DataAI.SEE_TARGET_DEAF || target.level() != level()) {
            return false;
        }
        boolean sleeping = isSightSleeping();
        double aggroRange = Math.clamp(stats.getAggroRange() / (sleeping ? 4.0d : 1.0d), 1.0d, 512.0d);
        Vec3 eye = getEyePosition();
        Vec3 targetEye = target.getEyePosition();
        double distance = eye.distanceTo(targetEye);
        if (distance > aggroRange) {
            return false;
        }
        if (mode == DataAI.SEE_TARGET_NONE) {
            return true;
        }
        boolean wary = mode == DataAI.SEE_TARGET_WARY || mode == DataAI.SEE_TARGET_REALISTIC;
        boolean direct = wary || mode == DataAI.SEE_TARGET_CALM;
        if (direct && sleeping) {
            return false;
        }
        if (mode != DataAI.SEE_TARGET_BLIND && !super.hasLineOfSight(target)) {
            return false;
        }
        if (direct) {
            double[] angles = NpcMath.yawPitch(eye, targetEye);
            if (!NpcSight.inViewCone(getYHeadRot(), getXRot(), angles[0], angles[1])
                    && (!wary || NpcSight.senseChance(distance, aggroRange, target.isShiftKeyDown()) < random.nextDouble())) {
                return false;
            }
        }
        if (target instanceof LivingEntity living && mode != DataAI.SEE_TARGET_NORMAL) {
            MobEffectInstance effect = living.getEffect(MobEffects.INVISIBILITY);
            if (effect != null) {
                return NpcSight.invisibleChance(effect.getAmplifier(), distance, aggroRange, target.isShiftKeyDown())
                        > random.nextDouble();
            }
        }
        return true;
    }

    /**
     * 1.12.2 {@code isPlayerSleeping}: dead, or in the sleeping animation while idle. Animations come
     * later, so only the dead part applies for now.
     */
    private boolean isSightSleeping() {
        return getHealth() <= 0.0f;
    }

    /**
     * 1.12.2 {@code tryAttackEntityAsMob} (no animation hitboxes, no scripted event): MeleeStrength
     * as {@code customnpcs:npc} damage (not difficulty-scaled), short delays skip the target's hurt cooldown, the potion effect is applied
     * on every swing, and KnockBack pushes the target away on a hit.
     */
    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        if (ai.isAiDisabled() || target == null || !target.isAlive()) {
            return false;
        }
        DataMelee melee = stats.melee;
        if (melee.getDelay() < 10) {
            target.invulnerableTime = 0;
        }
        boolean hit = target.hurtServer(level, NpcDamageTypes.npc(this), melee.getStrength());
        if (hit) {
            setLastHurtMob(target);
            if (melee.getKnockback() > 0 && target instanceof LivingEntity living) {
                living.knockback(0.2d * melee.getKnockback(), getX() - target.getX(), getZ() - target.getZ());
            }
        }
        if (melee.getEffectType() == 1) {
            target.igniteForSeconds(melee.getEffectTime());
        } else if (melee.getEffectType() != 0 && target instanceof LivingEntity living) {
            Holder<MobEffect> effect = NpcMobEffects.byLegacyId(melee.getEffectType());
            if (effect != null) {
                living.addEffect(new MobEffectInstance(effect, melee.getEffectTime() * 20, melee.getEffectStrength()), this);
            }
        }
        return hit;
    }

    /** 1.12.2 {@code isKilled}: dead and lying (or hidden) until {@link #reset()}. Both sides. */
    public boolean isKilled() {
        return entityData.get(DATA_KILLED);
    }

    public long getKilledTime() {
        return killedTime;
    }

    /** 1.12.2 {@code onDeath} prelude; the drops follow in {@link #dropAllDeathLoot}. */
    @Override
    public void die(DamageSource source) {
        if (!level().isClientSide() && !dead && !isRemoved()) {
            setSprinting(false);
            getNavigation().stop();
            clearFire();
            removeAllEffects();
        }
        super.die(source);
    }

    /** The NPC pays its own XP (DataInventory MinExp/MaxExp); vanilla's mob XP is off. */
    @Override
    protected void dropExperience(ServerLevel level, @Nullable Entity killer) {
    }

    /**
     * 1.12.2 {@code onDeathUpdate}/{@code setDead}: SpawnCycle 3 (never) and 4 (natural) let vanilla remove
     * the body after the death animation. The other cycles keep it: the respawn time is fixed on the
     * first tick (wall clock, 1.12.2), then {@link #reset()} once {@link NpcRespawn} allows it.
     */
    @Override
    protected void tickDeath() {
        if (level().isClientSide()) {
            deathTime = Math.min(deathTime + 1, MAX_DEATH_TIME);
            return;
        }
        int cycle = stats.getSpawnCycle();
        if (cycle == 3 || cycle == 4) {
            super.tickDeath();
            return;
        }
        deathTime = Math.min(deathTime + 1, MAX_DEATH_TIME);
        if (killedTime <= 0L) {
            killedTime = stats.getRespawnTime() * 1000L + System.currentTimeMillis();
        }
        if (NpcRespawn.shouldRespawn(cycle, killedTime, System.currentTimeMillis(), level().isBrightOutside())) {
            reset();
        }
    }

    /**
     * 1.12.2 {@code reset()} for the parts that exist: alive at full health, killed state, combat,
     * target, fire, effects and path cleared, back at the start position when ReturnToStart (same
     * dimension only; HomeDimensionId is a later stage), goals rebuilt.
     */
    public void reset() {
        dead = false;
        deathTime = 0;
        killedTime = 0L;
        setHealth(getMaxHealth());
        entityData.set(DATA_KILLED, false);
        setSprinting(false);
        aiOwnerNpc = null;
        combat.reset();
        dropTarget();
        setLastHurtByMob(null);
        clearFire();
        removeAllEffects();
        invulnerableTime = 0; // the killing blow's hurt window must not refuse the next fight's first hit
        lastHurt = 0.0f;
        hurtTime = 0;
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        fallDistance = 0.0d;
        ai.setMovingPos(0);
        setPose(Pose.STANDING);
        BlockPos start = ai.getStartPos();
        if (ai.isReturnToStart() && start != null && getOwner() == null && !isPassenger()) {
            teleportTo(start.getX() + 0.5d, start.getY(), start.getZ() + 0.5d);
        }
        refreshDimensions();
        markGoalsDirty();
    }

    /** 1.12.2 {@code updateHitbox}: a killed NPC lies down (width / 0.75, height / 4.75). */
    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        EntityDimensions dimensions = super.getDefaultDimensions(pose);
        if (stats != null && isKilled()) { // stats is null while the Entity constructor runs
            return dimensions.scale(1.0f / 0.75f, 1.0f / 4.75f);
        }
        return dimensions;
    }

    /** A hidden body cannot be clicked (1.12.2 skipped it in its look ray); a shown one can, for its loot. */
    @Override
    public boolean isPickable() {
        return super.isPickable() && !(isKilled() && entityData.get(DATA_HIDE_BODY));
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_KILLED.equals(key)) {
            if (level().isClientSide()) {
                deathTime = 0; // 1.12.2 client wasKilled reset: a respawned NPC stops rendering dead
            }
            refreshDimensions();
        }
    }

    /** The amount of the last hit taken (vanilla {@code lastHurt}), for {@link CombatHandler#canDamage}. */
    public float getLastHurtAmount() {
        return lastHurt;
    }

    /** 1.12.2 {@code capabilities.disableDamage}: creative and spectator players are never targets. */
    public static boolean isUntargetablePlayer(@Nullable Entity entity) {
        return entity instanceof Player player
                && (player.getAbilities().invulnerable || player.isCreative() || player.isSpectator());
    }

    /**
     * 1.12.2 {@code isInRange}: a box test (each axis within {@code range}), not a sphere. 1.12.2
     * skipped the vertical test below y=0; worlds go below 0 now, so it always applies.
     */
    public boolean isInRange(double x, double y, double z, double range) {
        return Math.abs(getY() - y) <= range && Math.abs(getX() - x) <= range && Math.abs(getZ() - z) <= range;
    }

    public boolean isInRange(Entity entity, double range) {
        return isInRange(entity.getX(), entity.getY(), entity.getZ(), range);
    }

    /** 1.12.2 {@code isFriend}: another NPC of the same faction or of a friend faction (either way). */
    public boolean isFriend(@Nullable Entity entity) {
        if (!(entity instanceof EntityCustomNpc other)) {
            return false;
        }
        Faction own = getFaction();
        Faction theirs = other.getFaction();
        if (own == null || theirs == null) {
            return false;
        }
        return own.id == theirs.id || theirs.friendFactions.contains(own.id)
                || other.advanced.getFriendFactions().contains(own.id)
                || own.friendFactions.contains(theirs.id)
                || advanced.getFriendFactions().contains(theirs.id);
    }

    /**
     * 1.12.2 {@code setAttackTarget}: creative/spectator players and the owner are refused, and an
     * existing target is kept while the combat handler has a priority target. Clearing the target
     * also stops the running target goals. Scripted target events and attack lines are not ported.
     */
    @Override
    public void setTarget(@Nullable LivingEntity entity) {
        if (combat == null) { // Entity super-constructor
            super.setTarget(entity);
            return;
        }
        if (isUntargetablePlayer(entity) || (entity != null && entity == getOwner()) || getTarget() == entity
                || !mayTarget(entity)) {
            return;
        }
        if (getTarget() != null && combat.priorityTarget != null) {
            return;
        }
        if (entity == null) {
            for (WrappedGoal goal : targetSelector.getAvailableGoals()) {
                if (goal.isRunning()) {
                    goal.stop();
                }
            }
        }
        super.setTarget(entity);
    }

    /** 1.12.2 {@code setPriorityAttackTarget}: the combat handler's choice, past the priority lock. */
    public void setPriorityTarget(@Nullable LivingEntity entity) {
        if (!isAlive() || getTarget() == entity || isUntargetablePlayer(entity)
                || (entity != null && entity == getOwner()) || isFriend(entity) || !mayTarget(entity)) {
            return;
        }
        super.setTarget(entity);
    }

    /** Clears a target that is no longer valid, past the priority lock (the combat reset calls it). */
    public void dropTarget() {
        if (getTarget() != null) {
            super.setTarget(null);
        }
    }

    /** 1.12.2 {@code onAttack}: take up a fight on someone else's behalf (faction defence). */
    public void onAttack(@Nullable LivingEntity entity) {
        if (entity != null && entity != this && !isAttacking() && ai.getOnAttack() != 3
                && entity != getOwner() && mayTarget(entity)) {
            super.setTarget(entity);
        }
    }

    /**
     * 1.12.2 {@code canAttackClass} is false while AIDisabled ({@link #mayTarget}), so target goals never
     * pick anyone and drop a running target. NPCs
     * fight in peaceful too (1.12.2 NPCs are not monsters), so the vanilla peaceful check is skipped.
     */
    @Override
    public boolean canAttack(LivingEntity target) {
        return target.canBeSeenAsEnemy() && mayTarget(target);
    }

    /**
     * Whether the NPC may hold this entity as its target, on every path (user rulings): an AIDisabled
     * NPC takes no target at all (1.12.2 still took the attacker when hit), and with AttackInvisible
     * false (the 1.12.2 default) invisible entities are refused (1.12.2 only saved the key).
     * {@code null} (no target) is always allowed.
     */
    public boolean mayTarget(@Nullable LivingEntity entity) {
        return entity == null || (!ai.isAiDisabled() && (ai.isAttackInvisible() || !entity.isInvisible()));
    }

    @Override
    public void aiStep() {
        if (!level().isClientSide()) {
            // 1.12.2 onLivingUpdate: health 0 enters the killed state; health back above 0 resets
            if (getHealth() <= 0.0f && !isKilled()) {
                removeAllEffects();
                entityData.set(DATA_KILLED, true);
                markGoalsDirty();
            } else if (getHealth() > 0.0f && isKilled()) {
                reset();
            }
            if (goalsDirty) {
                rebuildGoals();
            }
            // 1.12.2 onUpdate: a target that turned creative (or a dying NPC) drops it, past the lock.
            // So does a target it may no longer hold (turned invisible, or AIDisabled switched on).
            if (deathTime > 0 || isUntargetablePlayer(getTarget()) || !mayTarget(getTarget())) {
                super.setTarget(null);
            }
            if (!ai.isAiDisabled() && !isKilled() && tickCount % 20 == 0) {
                regenerate();
                drawMonsters();
            }
            burnInSun();
            combat.update();
        }
        super.aiStep();
    }

    /**
     * 1.12.2 {@code attackEntityFrom}, for the parts that exist in 2b-2: the NPC refuses damage from
     * its owner, its own faction and friendly players, and from suffocation; otherwise nearby NPCs
     * may defend it and it takes up the fight. Resistances apply first (by damage message id). Scripted
     * events and animations are not ported.
     */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (tacticRefusesDamage()) {
            return false;
        }
        if (source.is(DamageTypes.IN_WALL)) {
            return false;
        }
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD) && isKilled()) {
            reset(); // 1.12.2: void damage brings a killed NPC back, then the hit goes on
        }
        amount = stats.resistances.apply(source.getMsgId(), source.is(DamageTypeTags.IS_PROJECTILE), amount);
        if (!combat.canDamage(source, amount)) {
            return false;
        }
        LivingEntity attacker = source.getEntity() instanceof LivingEntity living ? living : null;
        Faction faction = getFaction();
        if (attacker != null && attacker == getOwner()) {
            return false;
        }
        if (attacker instanceof EntityCustomNpc other) {
            Faction theirs = other.getFaction();
            if (faction != null && theirs != null && faction.id == theirs.id) {
                return false;
            }
        } else if (attacker instanceof Player player && faction != null && FactionChecks.isFriendlyToPlayer(faction, player)) {
            return false;
        }
        if (isKilled()) {
            return false;
        }
        if (attacker == null || (attacker instanceof Player player && player.isCreative())) {
            return superHurt(level, source, amount);
        }
        if (amount > 0.0f && faction != null) {
            for (EntityCustomNpc npc : level.getEntitiesOfClass(EntityCustomNpc.class, getBoundingBox().inflate(32.0, 16.0, 32.0))) {
                if (npc != this) {
                    npc.advanced.tryDefendFaction(npc, faction.id, this, attacker);
                }
            }
        }
        if (isAttacking()) {
            LivingEntity target = getTarget();
            // 0 damage never switches the target either (user ruling; 1.12.2 had no amount check here)
            if (amount > 0.0f && target != null && distanceTo(target) > distanceTo(attacker)) {
                setTarget(attacker);
            }
        } else if (amount > 0.0f) {
            setTarget(attacker);
        }
        return superHurt(level, source, amount);
    }

    /**
     * Vanilla damage, after the 1.12.2 block roll ({@code customAttackEntityFrom}): a blocked hit deals 0
     * and returns false, but still counts as a hit (aggressor, revenge target) because
     * {@link #zeroDamageHit} looks at the amount before the block. The hurt-resistance time follows
     * {@code MaxHurtResistantTime}: vanilla resists while {@code invulnerableTime > 10}, so it is set to
     * {@code max / 2 + 10} to resist for {@code max / 2} ticks, as 1.12.2 did.
     */
    private boolean superHurt(ServerLevel level, DamageSource source, float amount) {
        boolean outer = zeroDamageHit;
        zeroDamageHit = amount <= 0.0f;
        boolean blocked = amount > 0.0f && rollBlock(source);
        if (blocked) {
            amount = 0.0f;
            onBlocked(source);
        }
        boolean fresh = invulnerableTime <= 10;
        try {
            boolean hurt = super.hurtServer(level, source, amount);
            if (hurt && fresh) {
                invulnerableTime = ai.getMaxHurtResistantTime() / 2 + 10;
            }
            return hurt && !blocked;
        } finally {
            zeroDamageHit = outer;
        }
    }

    /** 1.12.2 {@code canBlockDamageSource} roll: needs a source position and a blockable source. */
    private boolean rollBlock(DamageSource source) {
        Vec3 from = source.getSourcePosition();
        if (from == null || source.is(DamageTypeTags.BYPASSES_ARMOR)) {
            return false;
        }
        int side = NpcBlocking.side(position(), getYRot(), getViewVector(1.0f), from);
        float chance = NpcBlocking.chance(stats.getChanceBlockDamage(), side,
                !inventory.getWeapon(DataInventory.PROJECTILE).isEmpty(),
                NpcBlocking.kind(getMainHandItem()), NpcBlocking.kind(getOffhandItem()));
        return chance > 0.0f && chance >= random.nextFloat();
    }

    /**
     * Shield sound (1.12.2 entity state 29, which 1.21.11 no longer has, so it is played here) and, for
     * a melee attacker, the 1.12.2 {@code blockUsingShield} push back.
     */
    private void onBlocked(DamageSource source) {
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.SHIELD_BLOCK, getSoundSource(),
                1.0f, 0.8f + random.nextFloat() * 0.4f);
        if (!source.is(DamageTypeTags.IS_PROJECTILE) && source.getEntity() instanceof LivingEntity attacker) {
            attacker.knockback(0.5d, getX() - attacker.getX(), getZ() - attacker.getZ());
        }
    }

    /** 1.12.2 {@code isPotionApplicable}: PotionImmune refuses all, arthropods (CreatureType 2) poison. */
    @Override
    @SuppressWarnings("deprecation")
    public boolean canBeAffected(MobEffectInstance effect) {
        if (stats.isPotionImmune() || (stats.getCreatureType() == 2 && effect.is(MobEffects.POISON))) {
            return false;
        }
        return super.canBeAffected(effect);
    }

    /** 1.12.2 {@code setInWeb}: IgnoreCobweb walks through cobwebs (other sticky blocks still slow). */
    @Override
    public void makeStuckInBlock(BlockState state, Vec3 motionMultiplier) {
        if (stats.isIgnoreCobweb() && state.is(Blocks.COBWEB)) {
            return;
        }
        super.makeStuckInBlock(state, motionMultiplier);
    }

    /** 1.12.2 {@code knockBack}: scaled by the {@code knockback} resistance (2 - value). */
    @Override
    public void knockback(double strength, double x, double z) {
        super.knockback(strength * (2.0f - stats.resistances.get("knockback")), x, z);
    }

    /**
     * Vanilla records every attacker as the revenge target, which the hurt-by goal answers. User
     * ruling: a 0-damage hit (snowball, /damage 0) does not provoke the NPC.
     */
    @Override
    protected void resolveMobResponsibleForDamage(DamageSource source) {
        if (!zeroDamageHit) {
            super.resolveMobResponsibleForDamage(source);
        }
    }

    /** The tactic's damage veto (1.12.2 {@code aiAttackTarget.damaged()}, Dodge). */
    private boolean tacticRefusesDamage() {
        return tacticGoal != null && tacticGoal.damaged();
    }

    /** 1.12.2 {@code damageEntity}: every applied hit feeds the combat handler. */
    @Override
    protected void actuallyHurt(ServerLevel level, DamageSource source, float amount) {
        super.actuallyHurt(level, source, amount);
        if (!zeroDamageHit) { // a 0-damage hit records no aggressor (user ruling)
            combat.damage(source, amount);
        }
    }

    /**
     * 1.12.2 onLivingUpdate heal: HealthRegen out of combat, CombatRegen in combat, with the healing
     * particle (1.12.2 {@code ShowHealingParticles}, default on; no config yet).
     */
    private void regenerate() {
        if (getHealth() >= getMaxHealth()) {
            return;
        }
        int amount = isAttacking() ? stats.getCombatRegen() : stats.getHealthRegen();
        if (amount > 0) {
            heal(amount);
            if (level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + getBbHeight(), getZ(), 1,
                        getBbWidth() / 3.0d, 0.05d, getBbWidth() / 3.0d, 1.0d);
            }
        }
    }

    /** 1.12.2 onLivingUpdate: BurnInSun catches fire in bright daylight under open sky (no rain check). */
    private void burnInSun() {
        if (!stats.isBurnInSun() || !level().isBrightOutside()) {
            return;
        }
        float f = getLightLevelDependentMagicValue();
        if (f > 0.5f && random.nextFloat() * 30.0f < (f - 0.4f) * 2.0f && level().canSeeSky(blockPosition())) {
            igniteForSeconds(8.0f);
        }
    }

    /** 1.12.2 onLivingUpdate: idle monsters that see an NPC of a GetsAttacked faction go for it. */
    private void drawMonsters() {
        Faction faction = getFaction();
        if (faction == null || !faction.getsAttacked) {
            return;
        }
        double range = getAttributeValue(Attributes.FOLLOW_RANGE);
        for (Monster monster : level().getEntitiesOfClass(Monster.class, getBoundingBox().inflate(range))) {
            if (monster.getTarget() == null && monster.hasLineOfSight(this)) {
                monster.setTarget(this);
            }
        }
    }

    public int getSyncedFaction() {
        return entityData.get(DATA_FACTION);
    }

    /** 1.12.2 startPos() lazily takes the current position; here it is fixed when first added. */
    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!level().isClientSide() && ai.getStartPos() == null) {
            ai.setStartPos(blockPosition());
        }
    }

    /** Render scale from synced data (size 5 = 1.0). Usable on both sides. */
    public float getDisplayScale() {
        return entityData.get(DATA_SIZE) / DataDisplay.DEFAULT_SIZE;
    }

    public String getSyncedTexture() {
        return entityData.get(DATA_TEXTURE);
    }

    /** Skin from the synced texture string; invalid strings fall back to Steve. */
    public Identifier getSkinTexture() {
        return NpcTextures.resolve(getSyncedTexture());
    }

    public String getSyncedTitle() {
        return entityData.get(DATA_TITLE);
    }

    public int getSyncedShowName() {
        return entityData.get(DATA_SHOW_NAME);
    }

    @Override
    public boolean fireImmune() {
        // stats is null while the Entity constructor runs.
        return (stats != null && stats.isImmuneToFire()) || super.fireImmune();
    }

    @Override
    public boolean canBreatheUnderwater() {
        return stats != null && !stats.canDrown();
    }

    @Override
    public boolean causeFallDamage(double fallDistance, float damageMultiplier, DamageSource damageSource) {
        if (stats.isNoFallDamage()) {
            return false;
        }
        return super.causeFallDamage(fallDistance, damageMultiplier, damageSource);
    }

    @Override
    public boolean shouldShowName() {
        if (!hasCustomName()) {
            return false;
        }
        return switch (getSyncedShowName()) {
            case 1 -> false;
            case 2 -> isAggressive();
            default -> true;
        };
    }

    /** 1.12.2 {@code canDespawn}: only SpawnCycle 4 (natural) NPCs despawn. */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return stats.getSpawnCycle() == 4;
    }

    @Override
    public boolean requiresCustomPersistence() {
        return stats.getSpawnCycle() != 4;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        display.save(out);
        stats.save(out);
        ai.save(out);
        inventory.save(out);
        advanced.save(out);
        out.putLong("KilledTime", killedTime);
        // The gear lives in Weapons/Armor. Without this, /data merge would re-read stale vanilla
        // equipment; with it, an "equipment" key on load always comes from the user.
        out.discard("equipment");
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        display.load(in);
        stats.load(in);
        ai.load(in);
        inventory.load(in);
        advanced.load(in);
        killedTime = in.getLongOr("KilledTime", killedTime);
        // 1.21 /summon and /data merge give gear as "equipment"; take it into DataInventory so
        // applyInventory keeps it instead of reverting to Weapons/Armor.
        in.read("equipment", EntityEquipment.CODEC).ifPresent(equipment -> {
            for (EquipmentSlot slot : GEAR_SLOTS) {
                ItemStack stack = equipment.get(slot);
                if (!stack.isEmpty()) {
                    setItemSlot(slot, stack);
                }
            }
        });
        applyDisplay();
        applyStats();
        applyAi();
        applyInventory();
        applyAdvanced();
        // Vanilla read Health while MAX_HEALTH was still the default (flat /summon NBT has no
        // "attributes"), so it was clamped to 20. Re-read it now that MaxHealth is applied.
        setHealth(in.getFloatOr("Health", getMaxHealth()));
    }

    /**
     * Keeps display.name in step with vanilla renames (name tags, /data, CustomName on load), so
     * they are not reverted by the next applyDisplay. setName's equality check stops the recursion.
     */
    @Override
    public void setCustomName(Component name) {
        super.setCustomName(name);
        if (display != null && !level().isClientSide()) {
            display.setName(name == null ? "" : name.getString());
        }
    }
}
