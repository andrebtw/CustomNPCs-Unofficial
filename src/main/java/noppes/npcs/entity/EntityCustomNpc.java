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
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreakDoorGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RestrictSunGoal;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import noppes.npcs.ai.control.NpcFlyingMoveControl;
import noppes.npcs.ai.control.NpcFlyingNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.LevelReader;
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
import noppes.npcs.ai.movement.NpcMovingPathGoal;
import noppes.npcs.ai.movement.NpcFollowGoal;
import noppes.npcs.ai.movement.NpcReturnGoal;
import noppes.npcs.ai.movement.NpcShelterGoal;
import noppes.npcs.ai.movement.NpcWaterNavGoal;
import noppes.npcs.ai.movement.NpcWanderGoal;
import noppes.npcs.ai.movement.SprintToTargetGoal;
import noppes.npcs.ai.attack.DodgeGoal;
import noppes.npcs.ai.attack.StalkGoal;
import noppes.npcs.ai.attack.HitAndRunGoal;
import noppes.npcs.ai.attack.NoTacticGoal;
import noppes.npcs.ai.attack.SurroundGoal;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.portal.TeleportTransition;
import noppes.npcs.ai.attack.OnslaughtGoal;
import noppes.npcs.entity.data.DataMelee;
import noppes.npcs.util.NpcMobEffects;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import noppes.npcs.ai.control.NpcBodyRotationControl;
import noppes.npcs.ai.target.NpcLookGoal;
import noppes.npcs.ai.target.NpcWatchClosestGoal;
import java.util.List;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import noppes.npcs.items.ItemNpcMovingPath;
import noppes.npcs.items.NpcItemRules;
import noppes.npcs.registry.NpcItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.ai.CombatHandler;
import noppes.npcs.ai.NpcJobGoal;
import noppes.npcs.roles.JobInterface;
import noppes.npcs.roles.JobType;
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
import noppes.npcs.util.NpcSounds;
import noppes.npcs.entity.projectile.ProjectileMath;
import noppes.npcs.entity.projectile.EntityProjectile;
import noppes.npcs.entity.data.DataRanged;
import noppes.npcs.entity.combat.NpcRespawn;
import noppes.npcs.entity.combat.DeadLoot;
import noppes.npcs.entity.combat.NpcLoot;
import noppes.npcs.entity.combat.NpcLootMenu;
import noppes.npcs.entity.data.DropSet;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.fluids.FluidType;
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
    /** The body yaw the look goal holds (StandingState 1, 3, 4); NaN = free (ruling 4). */
    public static final EntityDataAccessor<Float> DATA_FIXED_YAW =
            SynchedEntityData.defineId(EntityCustomNpc.class, EntityDataSerializers.FLOAT);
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
    /** The job (1.12.2 {@code job}), selected by {@code NpcJob}; its keys live on the root compound. */
    private JobInterface job = JobInterface.NONE;

    /** The attack tactic goal (1.12.2 {@code aiAttackTarget}); null when the NPC has none. */
    @Nullable
    public AbstractTacticGoal tacticGoal;
    /** The commander NPC this one follows into battle (1.12.2 {@code aiOwnerNPC}). */
    @Nullable
    public EntityCustomNpc aiOwnerNpc;

    /** Set when AI-relevant data changes; the goals are rebuilt on the next server tick (1.12.2 updateAI). */
    private boolean goalsDirty = true;
    /** Corpse loot (LootMode 2) of the last death; null when there is none. */
    @Nullable
    public DeadLoot deadLoot;
    /** 1.12.2 {@code killedTime}: wall-clock millis after which a killed NPC may respawn; 0 when unset. */
    private long killedTime = 0L;
    /** True while {@link #hurtServer} handles a hit of 0 damage or less. */
    private boolean zeroDamageHit = false;
    /** 1.12.2 {@code EntityAIReturn}. Null while killed. */
    @Nullable
    public NpcReturnGoal returnGoal;
    /** 1.12.2 {@code lookAi}. Null while killed. */
    @Nullable
    public NpcLookGoal lookGoal;
    /** The wander (MovingState 1) or path (2) goal, 1.12.2 {@code setMoveType}; null otherwise. */
    @Nullable
    private Goal movingGoal;
    /** 1.12.2 {@code interactingEntities}: the entities the NPC stopped for (2c-1 Task 5). */
    public final List<LivingEntity> interactingEntities = new ArrayList<>();
    /** Tick of the last interaction. 1.12.2 started at 0, so every NPC "interacted" for its first 2 s. */
    private int lastInteract = -1000;
    /** 1.12.2 config {@code NpcNavRange} (default 32): how far paths may reach. No config system yet. */
    public static final int NAV_RANGE = 32;
    /** The home dimension id (1.12.2 {@code homeDimensionId}); null until the NPC is first added. */
    @Nullable
    private String homeDimension;
    /** Cached {@link #getStartYPos()} (ruling 7: recomputed after a data change or 20 ticks). */
    private double homeY = Double.NaN;
    private long homeYTime;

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
        builder.define(DATA_FIXED_YAW, Float.NaN);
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
        lookGoal = null;
        returnGoal = null;
        movingGoal = null;
        aiOwnerNpc = null;
        if (isKilled()) { // 1.12.2 updateTasks: a killed NPC gets no goals at all
            return;
        }
        swapNavigation();
        // 1.12.2 order: water, return, (follow), watch-closest, look, then the combat response.
        int movementType = ai.getMovementType();
        if (movementType == 0) {
            goalSelector.addGoal(0, new NpcWaterNavGoal(this));
        }
        // 1.12.2 DataAI.setAvoidsWater: on keeps the vanilla water malus, off walks through water freely.
        // Swimmers path only through water (vanilla WaterAnimal sets 0 as well).
        setPathfindingMalus(PathType.WATER,
                movementType != 2 && ai.isAvoidsWater() ? PathType.WATER.getMalus() : 0.0f);
        returnGoal = new NpcReturnGoal(this);
        goalSelector.addGoal(1, returnGoal);
        int standing = ai.getStandingType();
        if (standing != 1 && standing != 3) {
            goalSelector.addGoal(3, new NpcWatchClosestGoal(this, 5.0f, 0.002f));
        }
        lookGoal = new NpcLookGoal(this);
        goalSelector.addGoal(4, lookGoal);
        // 1.12.2 addRegularEntries: the job right after look (world lines are not ported), unless AIDisabled.
        if (!ai.isAiDisabled() && job.type() != JobType.NONE) {
            goalSelector.addGoal(4, new NpcJobGoal(this));
        }
        if (!ai.isAiDisabled()) {
            goalSelector.addGoal(2, new NpcFollowGoal(this));
        }
        addDoorGoal();
        addShelterGoals();
        // Owner goals (1.12.2 EntityAIOwnerHurtByTarget/OwnerHurtTarget) come with roles.
        navigation.setRequiredPathLength(NAV_RANGE); // 1.12.2 FOLLOW_RANGE = NpcNavRange, targeting kept on AggroRange
        targetSelector.addGoal(0, new NpcClearTargetGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NpcClosestTargetGoal(this, 4, new NpcAttackSelector(this)));
        addResponseGoals();
        // 1.12.2 setMoveType, last: AIDisabled NPCs still wander and walk their path (2c-1 ruling 3).
        if (ai.getMovingType() == 1) {
            movingGoal = new NpcWanderGoal(this);
        } else if (ai.getMovingType() == 2) {
            movingGoal = new NpcMovingPathGoal(this);
        }
        if (movingGoal != null) {
            goalSelector.addGoal(10, movingGoal);
        }
    }

    /**
     * 1.12.2 {@code updateTasks()} navigator swap: MovementType 0 walks, 1 flies, 2 swims. The navigation is
     * replaced only when its kind changes, so a path in progress survives unrelated rebuilds. Sets the NPC's
     * own {@code navigation} field, never {@code getNavigation()} (the mount's while this NPC steers it).
     */
    private void swapNavigation() {
        int type = ai.getMovementType();
        boolean right = switch (type) {
            case 1 -> navigation instanceof NpcFlyingNavigation;
            case 2 -> navigation instanceof WaterBoundPathNavigation;
            default -> navigation instanceof GroundPathNavigation;
        };
        if (right) {
            return;
        }
        navigation.stop();
        switch (type) {
            case 1 -> {
                navigation = new NpcFlyingNavigation(this, level());
                moveControl = new NpcFlyingMoveControl(this);
            }
            case 2 -> {
                navigation = new WaterBoundPathNavigation(this, level());
                moveControl = new NpcFlyingMoveControl(this);
            }
            default -> {
                navigation = new GroundPathNavigation(this, level());
                moveControl = new MoveControl(this);
            }
        }
    }

    /**
     * 1.12.2 {@code canFly()}: MovementType above 0, swimmers included. Null-safe: the constructor may call it.
     * Review fix: false while killed, so a body falls to the floor (killed NPCs take no damage).
     */
    public boolean canFly() {
        return ai != null && ai.getMovementType() > 0 && !isKilled();
    }

    /**
     * 1.12.2 {@code doorInteractType()}: DoorInteract 1 opens doors and closes them behind, 0 breaks wooden
     * doors (240 ticks, only with mobGriefing; no difficulty gate, as 1.12.2), 2 neither. Ground navigation
     * only (1.12.2 skipped flyers; the vanilla door goals refuse other navigations). The navigation outlives
     * rebuilds, so its door flag is set both ways every time. The rebuild sets the NPC's own navigation:
     * {@code getNavigation()} returns the mount's while this NPC steers it.
     */
    private void addDoorGoal() {
        if (!(navigation instanceof GroundPathNavigation ground)) {
            return;
        }
        int door = ai.getDoorInteract();
        ground.setCanOpenDoors(door != 2);
        if (door == 1) {
            goalSelector.addGoal(5, new OpenDoorGoal(this, true));
        } else if (door == 0) {
            goalSelector.addGoal(5, new BreakDoorGoal(this, difficulty -> true));
        }
    }

    /**
     * 1.12.2 {@code getControllingPassenger}: a mob riding the NPC steers it only with MountControl (vanilla
     * lets any mob rider steer). Players never steer: vanilla only hands control to a {@code Mob}, as 1.12.2
     * only to an {@code EntityLiving}.
     */
    @Override
    @Nullable
    public LivingEntity getControllingPassenger() {
        return ai != null && ai.isMountControl() ? super.getControllingPassenger() : null;
    }

    /**
     * 1.12.2 {@code seekShelter()}: FindShelter 0 walks under cover at night or in rain; 1 avoids sunlit paths
     * by day (vanilla restrict-sun, ground navigation only) and walks into the shade. Not with AIDisabled.
     */
    private void addShelterGoals() {
        if (ai.isAiDisabled()) {
            return;
        }
        if (ai.getFindShelter() == 0) {
            goalSelector.addGoal(6, new NpcShelterGoal(this, true));
        } else if (ai.getFindShelter() == 1) {
            if (navigation instanceof GroundPathNavigation) {
                goalSelector.addGoal(6, new RestrictSunGoal(this));
            }
            goalSelector.addGoal(6, new NpcShelterGoal(this, false));
        }
    }

    /**
     * 1.12.2 {@code getBlockPathWeight}: a swimming NPC (MovementType 2) values water (10) over anything
     * else (0); the others value light (brightness - 0.5, +10 on an opaque block). Below 0 counts as a dark
     * spot for the shelter goals; random walk targets prefer the highest value, as in 1.12.2.
     */
    @Override
    public float getWalkTargetValue(BlockPos pos, LevelReader level) {
        if (ai != null && ai.getMovementType() == 2) {
            return level.getFluidState(pos).is(FluidTags.WATER) ? 10.0f : 0.0f;
        }
        float weight = level.getPathfindingCostFromLightLevels(pos);
        if (level.getBlockState(pos).isSolidRender()) {
            weight += 10.0f;
        }
        return weight;
    }

    /**
     * 1.12.2 {@code setResponse()}: sprinting, then the OnAttack response (0 fight, with pounce and
     * the tactic; 1 panic; 2 retreat; 3 nothing).
     */
    private void addResponseGoals() {
        if (ai.isAiDisabled()) {
            // 1.12.2 keeps an Onslaught goal; doHurtTarget refuses every hit.
            tacticGoal = new OnslaughtGoal(this);
            goalSelector.addGoal(9, tacticGoal);
            return;
        }
        if (ai.isCanSprint()) {
            goalSelector.addGoal(7, new SprintToTargetGoal(this));
        }
        if (ai.getOnAttack() == 1) {
            goalSelector.addGoal(8, new NpcPanicGoal(this, 1.2d));
        } else if (ai.getOnAttack() == 2) {
            tacticGoal = new AvoidTargetGoal(this);
        } else if (ai.getOnAttack() == 0) {
            if (ai.isCanLeap()) {
                goalSelector.addGoal(8, new PounceTargetGoal(this));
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
            goalSelector.addGoal(9, tacticGoal);
        }
    }

    /** This NPC's own navigation, never a steered mount's (unlike {@link #getNavigation()}). */
    public PathNavigation getOwnNavigation() {
        return navigation;
    }

    @Nullable
    public Goal getMovingGoal() {
        return movingGoal;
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

    /** The NPC's job; {@link JobInterface#NONE} when it has none. */
    public JobInterface job() {
        return job;
    }

    /** 1.12.2 {@code DataAdvanced.setJob}: a new job of type {@code id} (unknown ids: none), see {@link #setJob}. */
    public void setJobType(int id) {
        setJob(JobType.byId(id).create(this));
    }

    /**
     * Replaces the job with {@code newJob} (made for this NPC), reset on the server, and rebuilds the goals. The old
     * job's keys are not written again (1.12.2), and on the server it is deleted first (a chunk loader that changes
     * job releases its chunks; 1.12.2 did not).
     */
    public void setJob(JobInterface newJob) {
        if (!level().isClientSide()) {
            job.delete();
        }
        job = newJob;
        if (!level().isClientSide()) {
            job.reset();
        }
        markGoalsDirty();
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
        homeY = Double.NaN; // start position, offsets or movement type may have changed
        markGoalsDirty();
    }

    /** Shows the job's held item (or the main-hand weapon again) after the job changed it. */
    public void refreshHeldItem() {
        applyInventory();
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
            case MAINHAND -> {
                ItemStack held = job.heldItem(); // e.g. the farmer's harvest
                yield held.isEmpty() ? inventory.getWeapon(DataInventory.MAIN_HAND) : held;
            }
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
     * 1.12.2 getOwner(): none while AIDisabled, else the job's owner (the follower job's leader). Scene and
     * role owners (follower, companion) join here with their stages.
     */
    @Nullable
    public LivingEntity getOwner() {
        if (ai.isAiDisabled()) {
            return null;
        }
        return job.owner();
    }

    /** 1.12.2 {@code followRange}: 4 with an owner, else one less than the aggro range (at least 1). */
    public int followRange() {
        return getOwner() != null ? 4 : Math.max(1, stats.getAggroRange() - 1);
    }

    /**
     * 1.12.2 {@code tpTo}: puts the NPC behind {@code target} (against its horizontal facing), on the first of
     * the 3 x 3 spots from there that has room for it; the spots are tried as 1.12.2 did (row {@code i}, depth
     * {@code j}). Same dimension only (a leader in another dimension is not in this level, so never followed).
     */
    public void teleportNear(Entity target) {
        net.minecraft.core.Direction facing = target.getDirection().getOpposite();
        net.minecraft.core.BlockPos base = target.blockPosition().offset(facing.getStepX(), 0, facing.getStepZ());
        for (int i = -1; i < 2; ++i) {
            for (int j = 0; j < 3; ++j) {
                net.minecraft.core.BlockPos spot = facing.getStepX() == 0
                        ? base.offset(i, 0, j * facing.getStepZ())
                        : base.offset(j * facing.getStepX(), 0, i);
                // calculateTopPos: climb or sink to the first free column cell above a solid one
                for (int k = 0; k < 4; k++) {
                    var at = spot.above(k);
                    var box = getDimensions(getPose()).makeBoundingBox(at.getX() + 0.5d, at.getY(), at.getZ() + 0.5d);
                    if (level().noCollision(this, box)) {
                        teleportTo(at.getX() + 0.5d, at.getY(), at.getZ() + 0.5d);
                        getNavigation().stop();
                        return;
                    }
                }
            }
        }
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

    /**
     * 1.12.2 {@code attackEntityWithRangedAttack} (no scripted event, no soulstone callback): fires
     * {@code ShotCount} shots of the projectile item, each with the fire sound. The item is never used up.
     */
    public void performRangedAttack(LivingEntity target, boolean indirect) {
        if (ai.isAiDisabled()) {
            return;
        }
        ItemStack item = inventory.getWeapon(DataInventory.PROJECTILE);
        if (item.isEmpty()) {
            markGoalsDirty(); // 1.12.2 updateAI
            return;
        }
        DataRanged ranged = stats.ranged;
        for (int i = 0; i < ranged.getShotCount(); i++) {
            shoot(target, ranged.getAccuracy(), item, indirect);
            NpcSounds.play(level(), getX(), getY(), getZ(), ranged.getFireSound(), getSoundSource(), 2.0f, 1.0f);
        }
    }

    /** 1.12.2 {@code shoot(entity, ...)}: aims at the middle of the target's height. */
    public EntityProjectile shoot(LivingEntity target, int accuracy, ItemStack item, boolean indirect) {
        return shoot(target.getX(), target.getBoundingBox().minY + target.getBbHeight() / 2.0f, target.getZ(), accuracy, item, indirect);
    }

    /**
     * 1.12.2 {@code shoot(x, y, z, ...)}: a shot from the eyes with the DataRanged settings, the flat or
     * lobbed ({@code indirect}) launch angle for gravity shots, and the spread from {@code accuracy}.
     */
    public EntityProjectile shoot(double x, double y, double z, int accuracy, ItemStack item, boolean indirect) {
        EntityProjectile projectile = new EntityProjectile(level(), this, item);
        projectile.applyRanged(stats.ranged);
        double dx = x - getX();
        double dy = y - (getY() + getEyeHeight());
        double dz = z - getZ();
        double horizontal = projectile.hasGravity() ? Math.sqrt(dx * dx + dz * dz) : 0.0d;
        float angle = ProjectileMath.angleForXYZ(projectile.getSpeed(), dy, horizontal, indirect);
        projectile.shoot(dx, dy, dz, angle, ProjectileMath.inaccuracy(accuracy));
        level().addFreshEntity(projectile);
        return projectile;
    }

    /** 1.12.2 {@code delete}: an NPC removed for good (not unloaded or moved to another dimension) deletes its job. */
    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide() && !isRemoved() && reason.shouldDestroy()) {
            job.delete();
        }
        super.remove(reason);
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
            job.aiDeathExecute(source.getEntity() != null ? source.getEntity() : source.getDirectEntity());
        }
        super.die(source);
    }

    /**
     * 1.12.2 {@code onDeath} + {@code DataInventory.dropStuff}, replacing vanilla's loot table, equipment and
     * XP: each DataInventory drop is rolled once (chance raised by the aggressors' luck and looting) and
     * goes by its LootMode: 0 on the ground (through LivingDropsEvent), 1 to the attackers, 2 into the
     * corpse loot. Then the XP. doMobLoot is ignored, as in 1.12.2 (user ruling).
     */
    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        deadLoot = null;
        List<Map.Entry<LivingEntity, Double>> aggressors = new ArrayList<>(combat.aggressors.entrySet());
        aggressors.sort(Map.Entry.<LivingEntity, Double>comparingByValue().reversed());
        double base = baseDropChance(level, aggressors);
        List<List<ItemStack>> byMode = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (DropSet drop : inventory.drops) {
            if (drop.item.isEmpty() || !NpcLoot.passes(drop.chance, base, random.nextDouble())) {
                continue;
            }
            ItemStack stack = drop.createLoot(random, stats.getLevel());
            if (!stack.isEmpty()) {
                byMode.get(drop.lootMode).add(stack);
            }
        }
        dropOnGround(level, source, byMode.get(0));
        dropToAttackers(level, aggressors, byMode.get(1));
        fillCorpseLoot(aggressors, byMode.get(2));
        payExperience(level, aggressors);
    }

    /** {@link NpcLoot#baseChance} over the aggressors' LUCK attribute and main-hand looting level. */
    private static double baseDropChance(ServerLevel level, List<Map.Entry<LivingEntity, Double>> aggressors) {
        Holder<Enchantment> looting = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING);
        double luck = 0.0d;
        double lootingSum = 0.0d;
        int luckCount = 0;
        int lootingCount = 0;
        for (Map.Entry<LivingEntity, Double> e : aggressors) {
            LivingEntity entity = e.getKey();
            if (entity.getAttribute(Attributes.LUCK) != null) {
                luck += entity.getAttributeValue(Attributes.LUCK);
                luckCount++;
            }
            ItemStack held = entity.getMainHandItem().isEmpty() ? entity.getOffhandItem() : entity.getMainHandItem();
            if (held.isEnchanted()) {
                lootingSum += EnchantmentHelper.getItemEnchantmentLevel(looting, entity.getMainHandItem());
                lootingCount++;
            }
        }
        return NpcLoot.baseChance(luck, luckCount, lootingSum, lootingCount);
    }

    /** 1.12.2 {@code getEntityItem}: at eye height - 0.3, pickup delay 40, thrown outwards when many. */
    private ItemEntity lootEntity(ServerLevel level, ItemStack stack, boolean throwFar) {
        ItemEntity item = new ItemEntity(level, getX(), getY() - 0.3d + getEyeHeight(), getZ(), stack);
        item.setPickUpDelay(40);
        if (throwFar) {
            float speed = random.nextFloat() * 0.5f;
            float angle = random.nextFloat() * (float) Math.PI * 2.0f;
            item.setDeltaMovement(-Math.sin(angle) * speed, 0.2d, Math.cos(angle) * speed);
        }
        return item;
    }

    private void dropOnGround(ServerLevel level, DamageSource source, List<ItemStack> stacks) {
        List<ItemEntity> items = new ArrayList<>();
        for (ItemStack stack : stacks) {
            items.add(lootEntity(level, stack, stacks.size() > 7));
        }
        if (!items.isEmpty() && !CommonHooks.onLivingDrops(this, source, items, lastHurtByPlayerMemoryTime > 0)) {
            items.forEach(level::addFreshEntity);
        }
    }

    /**
     * LootMode 1: split over the attackers (players, and others too unless a player took part, 1.12.2
     * {@code onlyPlayers}). A player gets the items into the inventory, the rest at the NPC for them only;
     * another attacker at its feet; nobody at all: at the NPC.
     */
    private void dropToAttackers(ServerLevel level, List<Map.Entry<LivingEntity, Double>> aggressors, List<ItemStack> stacks) {
        if (stacks.isEmpty()) {
            return;
        }
        List<Map.Entry<LivingEntity, Double>> takers = aggressors.stream()
                .filter(e -> isPresent(e.getKey()) && (e.getKey() instanceof Player || !combat.onlyPlayers)).toList();
        if (takers.isEmpty()) {
            stacks.forEach(stack -> level.addFreshEntity(lootEntity(level, stack, stacks.size() > 7)));
            return;
        }
        Iterator<ItemStack> items = shuffled(stacks).iterator();
        int[] shares = NpcLoot.split(takers.stream().map(Map.Entry::getValue).toList(), stacks.size());
        for (int i = 0; i < takers.size(); i++) {
            LivingEntity taker = takers.get(i).getKey();
            for (int n = 0; n < shares[i] && items.hasNext(); n++) {
                ItemStack stack = items.next();
                if (taker instanceof Player player) {
                    if (player.getInventory().add(stack)) {
                        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS,
                                0.2f, ((random.nextFloat() - random.nextFloat()) * 0.7f + 1.0f) * 2.0f);
                    }
                    if (!stack.isEmpty()) {
                        ItemEntity rest = lootEntity(level, stack, false);
                        rest.setPickUpDelay(2);
                        rest.setTarget(player.getUUID());
                        level.addFreshEntity(rest);
                    }
                } else {
                    ItemEntity item = lootEntity(level, stack, false);
                    item.setPos(taker.getX(), taker.getY() + taker.getEyeHeight() / 2.0d, taker.getZ());
                    level.addFreshEntity(item);
                }
            }
        }
    }

    /**
     * Whether an aggressor can still receive loot or XP: the combat handler keeps references after a
     * player logs out or dies (a respawned player is a new entity), and items given to those vanish.
     */
    private static boolean isPresent(LivingEntity entity) {
        return !entity.isRemoved() && entity.isAlive();
    }

    /** LootMode 2: one shared container without player aggressors, else one per player by their share. */
    private void fillCorpseLoot(List<Map.Entry<LivingEntity, Double>> aggressors, List<ItemStack> stacks) {
        if (stacks.isEmpty()) {
            return;
        }
        DeadLoot loot = new DeadLoot();
        List<Map.Entry<LivingEntity, Double>> players = aggressors.stream().filter(e -> e.getKey() instanceof Player).toList();
        if (players.isEmpty()) {
            loot.shared = DeadLoot.container(stacks);
        } else {
            Iterator<ItemStack> items = shuffled(stacks).iterator();
            int[] shares = NpcLoot.split(players.stream().map(Map.Entry::getValue).toList(), stacks.size());
            for (int i = 0; i < players.size(); i++) {
                List<ItemStack> mine = new ArrayList<>();
                for (int n = 0; n < shares[i] && items.hasNext(); n++) {
                    mine.add(items.next());
                }
                if (!mine.isEmpty()) {
                    loot.perPlayer.put(players.get(i).getKey().getUUID(), DeadLoot.container(mine));
                }
            }
        }
        deadLoot = loot;
    }

    /**
     * 1.12.2 {@code getExpRNG} (MaxExp exclusive) paid out as orbs: at the NPC when LootMode is off, else
     * to each player aggressor by their share of the players' total (user ruling: 1.12.2 divided by the
     * last player's value); no players, no XP.
     */
    private void payExperience(ServerLevel level, List<Map.Entry<LivingEntity, Double>> aggressors) {
        int min = inventory.getMinExp();
        int max = inventory.getMaxExp();
        int xp = min + (max - min > 0 ? random.nextInt(max - min) : 0);
        if (xp <= 0) {
            return;
        }
        if (!inventory.isLootMode()) {
            ExperienceOrb.award(level, position(), xp);
            return;
        }
        double total = aggressors.stream().filter(e -> e.getKey() instanceof Player && isPresent(e.getKey()))
                .mapToDouble(Map.Entry::getValue).sum();
        if (total <= 0.0d) {
            return;
        }
        for (Map.Entry<LivingEntity, Double> e : aggressors) {
            if (e.getKey() instanceof Player player && isPresent(player)) {
                int share = (int) (xp * e.getValue() / total);
                if (share > 0) {
                    ExperienceOrb.award(level, player.position(), share);
                }
            }
        }
    }

    private List<ItemStack> shuffled(List<ItemStack> stacks) {
        List<ItemStack> copy = new ArrayList<>(stacks);
        Util.shuffle(copy, random);
        return copy;
    }

    /**
     * Right-clicking a killed NPC opens its corpse loot in a vanilla chest screen (spec; 1.12.2 had its own
     * screen, stage 4). Otherwise vanilla, which ignores dead mobs.
     */
    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!isKilled()) {
            // 1.12.2 processInteract: the client claims the click unless fighting (the held item is not used);
            // the server stops and looks at a player its faction is not aggressive to, then lets vanilla
            // item interactions (name tags) through.
            if (hand == InteractionHand.MAIN_HAND) {
                ItemStack held = player.getItemInHand(hand);
                boolean pather = held.is(NpcItems.MOVING_PATH.get());
                boolean tool = pather || held.is(NpcItems.NPC_WAND.get()) || held.is(NpcItems.MOB_CLONER.get())
                        || held.is(NpcItems.MOUNTER.get()) || held.is(NpcItems.SCRIPTER.get());
                if (level().isClientSide()) {
                    // Tools claim the click even in a fight, so the held item is not used as well.
                    if (tool || !isAttacking()) {
                        return InteractionResult.SUCCESS;
                    }
                } else if (tool) {
                    // 1.12.2: the tools take the click; the NPC drops its target and neither stops nor looks.
                    if (NpcItemRules.isGamemaster(player)) {
                        dropTarget();
                        setLastHurtMob(null);
                    }
                    if (pather && player instanceof ServerPlayer serverPlayer) {
                        ItemNpcMovingPath.register(this, held, serverPlayer);
                    }
                    return InteractionResult.SUCCESS_SERVER;
                } else {
                    Faction faction = getFaction();
                    if (!isAttacking() && (faction == null || !FactionChecks.isAggressiveToPlayer(faction, player))) {
                        addInteract(player);
                    }
                }
            }
            return super.interact(player, hand);
        }
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (level().isClientSide()) {
            // The client cannot know whether there is loot; claiming the click keeps the held item from
            // being used too (vanilla tries useItem after a PASS).
            return entityData.get(DATA_HIDE_BODY) ? InteractionResult.PASS : InteractionResult.SUCCESS;
        }
        SimpleContainer container = deadLoot == null ? null : deadLoot.containerFor(player);
        if (container == null) {
            return InteractionResult.PASS;
        }
        player.openMenu(new SimpleMenuProvider((id, playerInventory, p) -> new NpcLootMenu(id, playerInventory, container,
                viewer -> isKilled() && !isRemoved() && viewer.distanceToSqr(this) <= 64.0d),
                Component.translatable("container.customnpcs.npc_loot")));
        return InteractionResult.SUCCESS;
    }

    /** NPCs never use a held Totem of Undying (1.12.2 had none; vanilla would eat the configured weapon). */
    public static void onUseTotem(LivingUseTotemEvent event) {
        if (event.getEntity() instanceof EntityCustomNpc) {
            event.setCanceled(true);
        }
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
        if (noppes.npcs.CustomNpcs.freezeNpcs) {
            return; // frozen NPCs do not respawn (ruling 7); the check resumes after unfreezing
        }
        if (NpcRespawn.shouldRespawn(cycle, killedTime, System.currentTimeMillis(), level().isBrightOutside())) {
            reset();
        }
    }

    /**
     * 1.12.2 {@code reset()} for the parts that exist: alive at full health, killed state, combat,
     * target, fire, effects and path cleared, back at the start position when ReturnToStart (same
     * dimension too, 2c-1), goals rebuilt.
     */
    public void reset() {
        dead = false;
        deathTime = 0;
        killedTime = 0L;
        deadLoot = null;
        setHealth(getMaxHealth());
        entityData.set(DATA_KILLED, false);
        setSprinting(false);
        aiOwnerNpc = null;
        combat.reset();
        interactingEntities.clear();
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
        refreshDimensions();
        if (!level().isClientSide()) {
            job.reset();
        }
        markGoalsDirty();
        // Last: a dimension change copies this NPC, and the copy must carry the reset state.
        if (ai.isReturnToStart() && getOwner() == null && !isPassenger() && level() instanceof ServerLevel) {
            teleportHome();
        }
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
                if (!isKilled()) {
                    dead = false; // entity event 3 ran die() on the client; the next death must run it again
                }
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
        if (level().isClientSide() && getHealth() > 0.0f && (deathTime > 0 || dead)) {
            // A body that reset before the killed flag was ever synced (e.g. an expired body reloading)
            // gives the client no flag change: stop rendering it dead once its health is back.
            deathTime = 0;
            dead = false;
        }
        if (!level().isClientSide()) {
            if (noppes.npcs.CustomNpcs.freezeNpcs) {
                return; // 1.12.2 onLivingUpdate: frozen NPCs do nothing at all (no goals, movement, gravity, regen)
            }
            // 1.12.2 onLivingUpdate: health 0 enters the killed state; health back above 0 resets
            if (getHealth() <= 0.0f && !isKilled()) {
                removeAllEffects();
                // 1.12.2 setDead: the body drops its rider and leaves its mount (closes the 2b-3 "stays mounted")
                ejectPassengers();
                stopRiding();
                entityData.set(DATA_KILLED, true);
                markGoalsDirty();
                // 1.12.2 setDead: the job learns of it unless AIDisabled; SpawnCycle 3 and 4 are removed instead
                // (their removal deletes the job).
                int cycle = stats.getSpawnCycle();
                if (!ai.isAiDisabled() && cycle != 3 && cycle != 4) {
                    job.killed();
                }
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
            if (!ai.isAiDisabled() && !isKilled() && tacticGoal != null) {
                tacticGoal.updateRanged(); // 1.12.2 aiAttackTarget.update(), every tick
            }
            if (tickCount % 20 == 0 && !interactingEntities.isEmpty()) { // 1.12.2 onLivingUpdate cleanup
                interactingEntities.removeIf(e -> !e.isAlive() || e.isRemoved()
                        || e instanceof net.minecraft.server.level.ServerPlayer sp && sp.hasDisconnected());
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
        if (noppes.npcs.CustomNpcs.freezeNpcs && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false; // 1.12.2: frozen NPCs refuse damage (ruling 7: except void and /kill)
        }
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
        if (!level().isClientSide() && homeDimension == null) {
            homeDimension = level().dimension().identifier().toString();
        }
    }

    private BlockPos startPos() {
        return ai.getStartPos() == null ? blockPosition() : ai.getStartPos();
    }

    /** 1.12.2 {@code getStartXPos}: the start block plus {@code PositionOffsetX / 10} (5 = centre). */
    public double getStartXPos() {
        return NpcHome.offset(startPos().getX(), ai.getBodyOffsetX());
    }

    public double getStartZPos() {
        return NpcHome.offset(startPos().getZ(), ai.getBodyOffsetZ());
    }

    /** 1.12.2 {@code getStartYPos}/{@code calculateStartYPos}, cached for 20 ticks (ruling 7). */
    public double getStartYPos() {
        long now = level().getGameTime();
        if (Double.isNaN(homeY) || now - homeYTime >= 20L || now < homeYTime) {
            homeY = calculateStartYPos();
            homeYTime = now;
        }
        return homeY;
    }

    public Vec3 getHomePoint() {
        return new Vec3(getStartXPos(), getStartYPos(), getStartZPos());
    }

    /**
     * Scans down from the start block (in the home level) for the highest collision top under the NPC's
     * footprint; a swimming NPC skips water at or above its start. Nothing found: the start block Y.
     */
    private double calculateStartYPos() {
        Level home = homeLevel();
        if (home == null) {
            home = level();
        }
        BlockPos start = startPos();
        double w = Math.max(getBbWidth(), 0.2f) / 2.0d - 0.01d;
        double cx = getStartXPos();
        double cz = getStartZPos();
        for (BlockPos pos = start; pos.getY() >= home.getMinY(); pos = pos.below()) {
            if (ai.getMovementType() == 2 && pos.getY() >= start.getY() && home.getFluidState(pos).is(FluidTags.WATER)) {
                continue;
            }
            double top = -Double.MAX_VALUE;
            for (VoxelShape shape : home.getBlockCollisions(null, new AABB(cx - w, pos.getY(), cz - w, cx + w, pos.getY() + 1.0d, cz + w))) {
                if (!shape.isEmpty()) {
                    top = Math.max(top, shape.max(Direction.Axis.Y));
                }
            }
            if (top > -Double.MAX_VALUE) {
                return top;
            }
        }
        return start.getY();
    }

    /**
     * 1.12.2 {@code isWalking}: wandering or on a path, fighting, following, or walking a navigation path.
     * The client only knows the fight flag (DataAI is not synced).
     */
    public boolean isWalking() {
        return ai.getMovingType() != 0 || isAttacking() || isFollower() || !getNavigation().isDone();
    }

    /**
     * 1.12.2 {@code addVelocity}/{@code applyEntityCollision}: entity shoves only move a walking, living NPC,
     * and none with CanBeCollide off. Knockback and explosions set the motion directly, so they still apply.
     */
    @Override
    public boolean isPushable() {
        return super.isPushable() && ai != null && ai.isCanBeCollide() && isWalking() && !isKilled();
    }

    /** 1.12.2 {@code collideWithEntity}: with CanBeCollide off the NPC pushes nobody either. */
    @Override
    protected void pushEntities() {
        if (ai.isCanBeCollide()) {
            super.pushEntities();
        }
    }

    /** 1.12.2 {@code setJumping}: a standing NPC only jumps in water or lava. */
    @Override
    public void setJumping(boolean jumping) {
        if (jumping && ai != null && !isWalking() && !isInWater() && !isInLava()) {
            return;
        }
        super.setJumping(jumping);
    }

    @Override
    protected BodyRotationControl createBodyControl() {
        return new NpcBodyRotationControl(this);
    }

    public float getFixedBodyYaw() {
        return entityData.get(DATA_FIXED_YAW);
    }

    public void setFixedBodyYaw(float yaw) {
        if (!level().isClientSide()) {
            entityData.set(DATA_FIXED_YAW, yaw);
        }
    }

    /** 1.12.2 {@code isMoving}: on a path, or drifting fast enough while rising or falling. */
    public boolean isMoving() {
        double attribute = getAttributeValue(Attributes.MOVEMENT_SPEED);
        double speed = 0.069d;
        if (attribute != 0.0d) {
            speed = speed * 0.25d / attribute;
        }
        Vec3 motion = getDeltaMovement();
        return !getNavigation().isDone()
                || motion.horizontalDistance() >= speed / 2.0d && (motion.y <= -speed || motion.y > 0.0d);
    }

    /**
     * 1.12.2 {@code addInteract}: the NPC stops its path and counts as interacting with {@code entity}.
     * Refused without stopAndInteract, while fighting, for a dead entity and for a vanilla NoAI NPC.
     * Ruling 5: old partners are dropped when the last interaction is 9 s old (1.12.2 inverted the test).
     */
    public void addInteract(LivingEntity entity) {
        if (!ai.isStopAndInteract() || isAttacking() || !entity.isAlive() || isNoAi()) {
            return;
        }
        if (tickCount - lastInteract >= 180) {
            interactingEntities.clear();
        }
        getNavigation().stop();
        lastInteract = tickCount;
        if (!interactingEntities.contains(entity)) {
            interactingEntities.add(entity);
        }
    }

    /** 1.12.2 {@code isInteracting}: 2 s after the last interaction, up to 9 s while a partner is still around. */
    public boolean isInteracting() {
        if (tickCount - lastInteract < 40) {
            return true;
        }
        return ai.isStopAndInteract() && !interactingEntities.isEmpty() && tickCount - lastInteract < 180;
    }

    /** 1.12.2 {@code isVeryNearAssignedPlace}: within 0.1 sideways and 0.6 vertically of the home point. */
    public boolean isVeryNearAssignedPlace() {
        double dx = getX() - getStartXPos();
        double dy = getY() - getStartYPos();
        double dz = getZ() - getStartZPos();
        return Math.abs(dx) <= 0.1d && Math.abs(dz) <= 0.1d && Math.abs(dy) <= 0.6d;
    }

    @Nullable
    public String getHomeDimension() {
        return homeDimension;
    }

    public void setHomeDimension(@Nullable String dimension) {
        homeDimension = dimension;
        homeY = Double.NaN;
    }

    /** The loaded home level; null on the client, or when the home dimension is unknown or not loaded. */
    @Nullable
    private ServerLevel homeLevel() {
        if (!(level() instanceof ServerLevel here)) {
            return null;
        }
        if (homeDimension == null) {
            return here;
        }
        Identifier id = Identifier.tryParse(homeDimension);
        return id == null ? null : here.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    /** True in the home dimension, and when the home dimension is not loaded (ruling 6: never teleport into nothing). */
    public boolean isInHomeDimension() {
        ServerLevel home = homeLevel();
        return home == null || home == level();
    }

    /**
     * Puts the NPC on its home point, in its home dimension (1.12.2 {@code Util.teleportEntity} for another
     * dimension). Returns the NPC that ends up home: a dimension change replaces this entity with a copy.
     */
    public Entity teleportHome() {
        ServerLevel home = homeLevel();
        if (home == null || home == level()) {
            teleportTo(getStartXPos(), getStartYPos(), getStartZPos());
            return this;
        }
        home.getChunkAt(startPos()); // the home height needs the home chunk
        homeY = Double.NaN;
        Entity moved = teleport(new TeleportTransition(home, getHomePoint(), Vec3.ZERO, getYRot(), getXRot(),
                TeleportTransition.DO_NOTHING));
        return moved == null ? this : moved;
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
        return (ai != null && ai.getMovementType() == 2) || (stats != null && !stats.canDrown());
    }

    /** Swimmers ignore water currents only (1.12.2 isPushedByWater), lava still pushes them. */
    @Override
    public boolean isPushedByFluid(FluidType type) {
        if (type == NeoForgeMod.WATER_TYPE.value() && ai != null && ai.getMovementType() == 2) {
            return false;
        }
        return super.isPushedByFluid(type);
    }

    /**
     * 1.12.2 {@code EntityNPCFlying.travel}: flyers and swimmers apply no gravity. A swimmer out of water sinks at
     * a constant 0.15; a flyer in water or lava is slowed as vanilla flying mobs are; otherwise air friction.
     * A default NPC goes straight to vanilla.
     */
    @Override
    public void travel(Vec3 input) {
        if (!canFly()) {
            super.travel(input);
            return;
        }
        boolean inWater = isInWater();
        if (!inWater && ai.getMovementType() == 2) {
            Vec3 d = getDeltaMovement();
            setDeltaMovement(d.x, -0.15, d.z);
        }
        if (inWater && ai.getMovementType() == 1) {
            moveRelative(0.02f, input);
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.8));
        } else if (isInLava()) {
            moveRelative(0.02f, input);
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.5));
        } else {
            float f = 0.91f;
            if (onGround()) {
                BlockPos below = getBlockPosBelowThatAffectsMyMovement();
                f = level().getBlockState(below).getFriction(level(), below, this) * 0.91f;
            }
            moveRelative(onGround() ? 0.1f * 0.16277136f / (f * f * f) : 0.02f, input);
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(f));
        }
    }

    /** 1.12.2 skipped {@code updateFallState} for flyers and swimmers: no fall distance builds up. */
    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
        if (canFly()) {
            resetFallDistance();
            return;
        }
        super.checkFallDamage(y, onGround, state, pos);
    }

    /** 1.12.2 {@code EntityNPCFlying.isOnLadder}: no NPC climbs, ground NPCs included. */
    @Override
    public boolean onClimbable() {
        return false;
    }

    @Override
    public boolean causeFallDamage(double fallDistance, float damageMultiplier, DamageSource damageSource) {
        if (canFly()) {
            return false;
        }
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
        out.putInt("NpcJob", job.type().id());
        job.save(out);
        out.putLong("KilledTime", killedTime);
        if (homeDimension != null) {
            out.putString("HomeDimension", homeDimension);
            NpcHome.legacyDimensionId(homeDimension).ifPresent(id -> out.putInt("HomeDimensionId", id));
        }
        if (deadLoot != null) {
            deadLoot.save(out.child("DeadLoot"));
        }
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
        // 1.12.2 DataAdvanced: NpcJob picks the job (a change replaces and resets it), which then reads its keys.
        int jobId = in.getIntOr("NpcJob", 0);
        if (JobType.byId(jobId) != job.type()) {
            setJobType(jobId);
        }
        job.load(in);
        killedTime = in.getLongOr("KilledTime", killedTime);
        // User ruling: the string key wins; the 1.12.2 int only names the vanilla dimensions.
        in.getString("HomeDimension").or(() -> in.getInt("HomeDimensionId").flatMap(NpcHome::dimensionForLegacyId))
                .ifPresent(this::setHomeDimension);
        in.child("DeadLoot").ifPresent(loot -> deadLoot = DeadLoot.load(loot));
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
        int standing = ai.getStandingType();
        if (standing == 1 || standing == 3 || standing == 4) { // 1.12.2 DataAI.load (head only; ruling 4)
            float orientation = ai.getOrientation();
            setYRot(orientation);
            yBodyRot = orientation;
            yHeadRot = orientation;
        }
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
