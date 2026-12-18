package noppes.npcs.roles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.roles.data.SpawnerEntry;
import noppes.npcs.roles.data.SpawnerSettings;

/**
 * The spawner (1.12.2 {@code JobSpawner}): an attacked spawner spawns its alive set near itself with its target as the
 * helpers' target, a killed one its dead set with the killer as target.
 *
 * <p>Keys: {@code SpawnerId} (8 random letters and digits when absent), {@code SettingWhenAlive} and
 * {@code SettingWhenDead} ({@link SpawnerSettings}), {@code SettingDistance}, {@code SpawnerCooldownSetting} (millis),
 * {@code IsExactOffsetSpawn}, {@code DespawnInReset}. The older 1.12.2 forms load and are saved in the current form:
 * {@code SpawnerWhenAlive/Dead}, {@code OffsetWhenAlive/Dead}, {@code DataEntitysWhenAlive/Dead},
 * {@code DespawnOnTargetLostWhenAlive/Dead}; the oldest {@code SpawnerDoesntDie} (true: the dead set) with
 * {@code SpawnerNBT1..6}, {@code SpawnerType}, {@code SpawnerX/Y/ZOffset} and {@code DespawnOnTargetLost}.
 *
 * <p>Each spawned entity carries {@code NpcSpawnerId}, {@code NpcSpawnerSlot}, {@code NpcSpawnerDead} and the
 * spawner's UUID {@code NpcSpawnerOwner} in its persistent data (1.12.2 stored the session entity id, meaningless after
 * a reload), so a reloaded spawner adopts its living helpers. Spawned entities are never saved with the spawner.
 */
public final class JobSpawner extends JobInterface {

    private static final String ID_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

    private final SpawnerSettings alive = new SpawnerSettings();
    private final SpawnerSettings dead = new SpawnerSettings();
    private String id = randomId();
    /** {@code SpawnerCooldownSetting}: millis between two turns of the alive set. */
    private long cooldownSet = 3000L;
    /** The wall-clock millis before which the alive set does not spawn. */
    private long cooldown;
    @Nullable
    private LivingEntity target;
    private int distance = 60;
    private boolean exact;
    /** {@code DespawnInReset}: the other set's entities are removed. */
    private boolean resetUpdate = true;
    /** Living helpers left from before a load or reset are looked for at the next AI call (the NPC is in its level). */
    private boolean adoptPending = true;

    public JobSpawner(@Nullable EntityCustomNpc npc) {
        super(npc);
    }

    @Override
    public JobType type() {
        return JobType.SPAWNER;
    }

    private static String randomId() {
        StringBuilder builder = new StringBuilder(8);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) {
            builder.append(ID_CHARS.charAt(random.nextInt(ID_CHARS.length())));
        }
        return builder.toString();
    }

    // ---- data ----

    @Override
    public void load(ValueInput in) {
        read(root(in));
    }

    @Override
    public void save(ValueOutput out) {
        out.store(ROOT, write());
    }

    /** Reads the job's keys from the NPC root compound, in any 1.12.2 form (1.12.2 getters: absent is 0 or false). */
    public void read(CompoundTag root) {
        alive.clear();
        dead.clear();
        alive.maximum = 10;
        dead.maximum = 10;
        distance = 60;
        id = root.getStringOr("SpawnerId", "");
        if (id.isEmpty()) {
            id = randomId();
        }
        if (root.get("SpawnerDoesntDie") instanceof ByteTag doesntDie) { // the oldest form
            cooldownSet = 3000L;
            exact = false;
            resetUpdate = true;
            SpawnerSettings set = doesntDie.value() != 0 ? dead : alive;
            set.spawnType = root.getIntOr("SpawnerType", 0);
            set.offset[0] = root.getIntOr("SpawnerXOffset", 0);
            set.offset[1] = root.getIntOr("SpawnerYOffset", 0);
            set.offset[2] = root.getIntOr("SpawnerZOffset", 0);
            set.despawnOnTargetLost = root.getBooleanOr("DespawnOnTargetLost", false);
            for (int i = 1; i < 7; i++) {
                root.getCompound("SpawnerNBT" + i).ifPresent(entry -> set.add(SpawnerEntry.load(entry)));
            }
        } else {
            cooldownSet = root.getLongOr("SpawnerCooldownSetting", 0L);
            exact = root.getBooleanOr("IsExactOffsetSpawn", false);
            resetUpdate = root.getBooleanOr("DespawnInReset", false);
            if (root.get("SettingDistance") instanceof IntTag setting) {
                distance = setting.value();
            }
            if (root.get("SpawnerWhenAlive") instanceof IntTag aliveType) { // the 1.12.2 "OLD" form
                alive.spawnType = aliveType.value();
                dead.spawnType = root.getIntOr("SpawnerWhenDead", 0);
                alive.setOffset(root.getIntArray("OffsetWhenAlive").orElse(new int[0]));
                dead.setOffset(root.getIntArray("OffsetWhenDead").orElse(new int[0]));
                alive.loadEntries(root.getListOrEmpty("DataEntitysWhenAlive"));
                dead.loadEntries(root.getListOrEmpty("DataEntitysWhenDead"));
                alive.despawnOnTargetLost = root.getBooleanOr("DespawnOnTargetLostWhenAlive", false);
                dead.despawnOnTargetLost = root.getBooleanOr("DespawnOnTargetLostWhenDead", false);
            } else {
                alive.load(root.getCompoundOrEmpty("SettingWhenAlive"));
                dead.load(root.getCompoundOrEmpty("SettingWhenDead"));
            }
        }
        adoptPending = true;
    }

    /** The job's keys in the current form. */
    public CompoundTag write() {
        CompoundTag tag = new CompoundTag();
        tag.putString("SpawnerId", id);
        tag.put("SettingWhenAlive", alive.save());
        tag.put("SettingWhenDead", dead.save());
        tag.putInt("SettingDistance", distance);
        tag.putLong("SpawnerCooldownSetting", cooldownSet);
        tag.putBoolean("IsExactOffsetSpawn", exact);
        tag.putBoolean("DespawnInReset", resetUpdate);
        return tag;
    }

    public SpawnerSettings settings(boolean isDead) {
        return isDead ? dead : alive;
    }

    public String id() {
        return id;
    }

    public long cooldownSetting() {
        return cooldownSet;
    }

    public int distance() {
        return distance;
    }

    public boolean exact() {
        return exact;
    }

    public boolean despawnInReset() {
        return resetUpdate;
    }

    /** The entities of a set the spawner tracks (a live view). */
    public List<Entity> spawned(boolean isDead) {
        return Collections.unmodifiableList(settings(isDead).spawned);
    }

    /** The slot a one-by-one set spawns next. */
    public int nextSlot(boolean isDead) {
        return settings(isDead).number;
    }

    // ---- life ----

    /** 1.12.2 {@code reset}: the cycle restarts, the target and cooldown are cleared, helpers are adopted and checked. */
    @Override
    public void reset() {
        alive.number = 0;
        dead.number = 0;
        target = null;
        cooldown = 0L;
        adoptPending = true;
        checkSpawns();
    }

    /**
     * The job goal stopped: living helpers are adopted and checked. 1.12.2 ran the whole {@link #reset()}, which also
     * cleared the cooldown and the cycle, so losing and regaining a target spawned again at once.
     */
    @Override
    public void stop() {
        adoptPending = true;
        adoptIfPending();
    }

    @Override
    public void killed() {
        reset();
    }

    /** The dead set spawns with the killer as target. */
    @Override
    public void aiDeathExecute(@Nullable Entity attacker) {
        if (attacker instanceof LivingEntity living) {
            target = living;
        }
        aiUpdateTask();
    }

    /** 1.12.2: nothing; helpers are left to their own despawning. */
    @Override
    public void delete() {}

    // ---- AI ----

    private boolean isDead() {
        return npc.getHealth() <= 0.0f;
    }

    @Override
    public boolean aiShouldExecute() {
        adoptIfPending();
        boolean isDead = isDead();
        SpawnerSettings set = settings(isDead);
        if (set.entries().isEmpty() || npc.isKilled()) {
            return false;
        }
        target = findTarget();
        if (!set.spawned.isEmpty()) {
            checkSpawns();
        }
        return target != null;
    }

    /** The helpers get the target; a one-by-one cycle goes on after the highest slot still out. */
    @Override
    public void aiStartExecuting() {
        LivingEntity current = findTarget();
        for (SpawnerSettings set : List.of(alive, dead)) {
            int highest = -1;
            for (Entity entity : List.copyOf(set.spawned)) {
                highest = Math.max(highest, entity.getPersistentData().getIntOr("NpcSpawnerSlot", 0));
                conveyTarget(entity, current);
            }
            if (highest >= 0 && !set.entries().isEmpty()) {
                set.number = (highest + 1) % set.entries().size();
            }
        }
    }

    /**
     * While a set's entities are out they are checked (and the alive cooldown kept running, as 1.12.2 did every 20
     * ticks); otherwise a turn spawns when there is a target and, for the alive set, the cooldown is over. The turn
     * itself starts the cooldown (1.12.2 started it only once the helpers had been out for a 20-tick boundary, so a
     * helper killed at once came back at once).
     */
    @Override
    public void aiUpdateTask() {
        adoptIfPending();
        boolean isDead = isDead();
        SpawnerSettings set = settings(isDead);
        if (!set.spawned.isEmpty()) {
            if (npc.level().getGameTime() % 20 == 0) {
                startCooldown();
            }
            checkSpawns();
            return;
        }
        adoptPending = true; // helpers of other chunks may have loaded since the last look
        adoptIfPending();
        if (!set.spawned.isEmpty()) {
            return;
        }
        LivingEntity current = set.entries().isEmpty() ? null : findTarget();
        if (current == null || !isDead && (!inAggroRange(current) || isOnCooldown())) {
            return; // the alive set takes a turn only with a target within aggro range, off cooldown
        }
        if (!isDead) {
            startCooldown();
        }
        int size = set.entries().size();
        switch (set.spawnType) {
            case 0 -> { // one by one (fixed 1.12.2 off-by-one: it ran one past the last entry, an empty turn)
                spawnEntity(set.number, isDead);
                set.number++;
                if (set.number >= size) {
                    set.number = 0;
                }
            }
            case 1 -> { // all
                for (int slot = 0; slot < size; slot++) {
                    set.number = slot;
                    spawnEntity(slot, isDead);
                }
            }
            default -> { // random
                set.number = npc.getRandom().nextInt(size);
                spawnEntity(set.number, isDead);
            }
        }
    }

    private boolean inAggroRange(LivingEntity current) {
        return npc.distanceTo(current) <= npc.stats.getAggroRange();
    }

    private void startCooldown() {
        cooldown = System.currentTimeMillis() + (long) (cooldownSet * (npc.getRandom().nextFloat() < 0.5f ? 1.1d : 0.9d));
    }

    /** True while the alive set waits for its cooldown (wall-clock millis). */
    public boolean isOnCooldown() {
        return System.currentTimeMillis() < cooldown;
    }

    /**
     * Spawns the entry in {@code slot} of a set ({@code count} entities) near the spawner with the target as theirs;
     * the alive set only with a target within the NPC's aggro range. Monsters are skipped in peaceful. Returns what was
     * spawned.
     */
    public List<Entity> spawnEntity(int slot, boolean isDead) {
        List<Entity> list = new ArrayList<>();
        SpawnerSettings set = settings(isDead);
        SpawnerEntry entry = set.get(slot);
        if (entry == null || !(npc.level() instanceof ServerLevel level)) {
            return list;
        }
        if (target == null) {
            target = npc.getTarget();
        }
        if (!isDead) {
            LivingEntity current = findTarget();
            if (current == null || !inAggroRange(current)) {
                return list;
            }
        }
        for (int i = 0; i < entry.count(); i++) {
            Entity entity = entry.create(level);
            if (entity == null) {
                break;
            }
            if (level.getDifficulty() == Difficulty.PEACEFUL && entity instanceof Monster) {
                continue;
            }
            double[] pos = spawnPosition(set);
            entity.snapTo(pos[0], pos[1], pos[2], entity.getYRot(), entity.getXRot());
            CompoundTag data = entity.getPersistentData();
            data.putString("NpcSpawnerId", id);
            data.putInt("NpcSpawnerSlot", slot);
            data.putBoolean("NpcSpawnerDead", isDead);
            data.store("NpcSpawnerOwner", UUIDUtil.CODEC, npc.getUUID());
            if (entity instanceof EntityCustomNpc helper) {
                helper.stats.setSpawnCycle(4);
                helper.stats.setRespawnTime(0);
                helper.ai.setReturnToStart(false);
                helper.ai.setOnAttack(0);
                helper.ai.setStartPos(BlockPos.containing(pos[0], pos[1], pos[2]));
                helper.setHomeDimension(level.dimension().identifier().toString());
            }
            if (!level.addFreshEntity(entity)) {
                continue;
            }
            conveyTarget(entity, target);
            set.spawned.add(entity);
            list.add(entity);
        }
        return list;
    }

    /**
     * The NPC position plus the set's offset, each axis scaled by a random -1..1 unless exact ({@code all} adds 2 unless
     * exact), then moved to the end of a path the NPC finds there, else the NPC position (1.12.2).
     */
    private double[] spawnPosition(SpawnerSettings set) {
        var random = npc.getRandom();
        int add = !exact && set.spawnType == 1 ? 2 : 0;
        double x = npc.getX() + (add + set.offset[0]) * scale() - 0.5d + random.nextFloat();
        double y = npc.getY() + (add + set.offset[1]) * scale();
        double z = npc.getZ() + (add + set.offset[2]) * scale() - 0.5d + random.nextFloat();
        Path path = npc.getNavigation().createPath(x, y, z, 1);
        Node end = path == null ? null : path.getEndNode();
        if (end != null) {
            return new double[] {end.x + 0.5d, end.y, end.z + 0.5d};
        }
        return new double[] {npc.getX(), npc.getY(), npc.getZ()};
    }

    private double scale() {
        if (exact) {
            return 1.0d;
        }
        var random = npc.getRandom();
        return random.nextFloat() * (random.nextFloat() < 0.5f ? -1.0d : 1.0d);
    }

    // ---- targets ----

    /**
     * 1.12.2 {@code getTarget}: the NPC's attack target, else its revenge target within {@code SettingDistance}, else
     * one of its spawned entities' targets; a dead NPC keeps the one it has (the killer).
     */
    @Nullable
    private LivingEntity findTarget() {
        LivingEntity found = targetOf(npc);
        if (found == null) {
            for (SpawnerSettings set : List.of(alive, dead)) {
                for (Entity entity : set.spawned) {
                    if (entity instanceof LivingEntity living) {
                        found = targetOf(living);
                        if (found != null) {
                            target = found;
                            return found;
                        }
                    }
                }
            }
        }
        target = found;
        return found;
    }

    @Nullable
    private LivingEntity targetOf(LivingEntity entity) {
        if (entity == npc && (!npc.isAlive() || npc.getHealth() <= 0.0f)) {
            return target;
        }
        if (entity instanceof Mob mob) {
            LivingEntity attack = mob.getTarget();
            if (attack != null && attack.isAlive()) {
                return attack;
            }
        }
        LivingEntity revenge = entity.getLastHurtByMob();
        if (revenge != null && revenge.isAlive()) {
            return entity.distanceTo(revenge) > distance ? null : revenge;
        }
        return null;
    }

    private void conveyTarget(Entity entity, @Nullable LivingEntity newTarget) {
        if (entity instanceof Mob mob) {
            mob.setTarget(newTarget);
        } else if (entity instanceof LivingEntity living) {
            living.setLastHurtByMob(newTarget);
        }
        if (entity == npc) {
            target = newTarget;
        }
    }

    /** A helper without a target gets the spawner's (sometimes again at random, 1.12.2). */
    private void checkTarget(Entity entity) {
        if (entity instanceof Mob mob) {
            if (mob.getTarget() == null || npc.getRandom().nextInt(100) == 1) {
                mob.setTarget(target);
            }
        } else if (entity instanceof LivingEntity living) {
            if (living.getLastHurtByMob() == null || npc.getRandom().nextInt(100) == 1) {
                living.setLastHurtByMob(target);
            }
        }
    }

    // ---- spawned entities ----

    /** Removes the spawned entities that {@link #shouldDelete} and gives the others the target. */
    private void checkSpawns() {
        for (SpawnerSettings set : List.of(alive, dead)) {
            for (Entity entity : List.copyOf(set.spawned)) {
                if (shouldDelete(entity)) {
                    if (!entity.isRemoved()) {
                        entity.discard();
                    }
                    set.spawned.remove(entity);
                } else {
                    checkTarget(entity);
                }
            }
        }
    }

    /**
     * True for an entity that is not this spawner's, of the other set while {@code DespawnInReset}, of an entry that is
     * gone, dead or removed, or (with {@code DespawnOnTargetLost}) without a target; one beyond {@code SettingDistance}
     * is brought back to the spawner instead.
     */
    private boolean shouldDelete(Entity entity) {
        CompoundTag data = entity.getPersistentData();
        if (!(data.get("NpcSpawnerSlot") instanceof IntTag slot) || !(data.get("NpcSpawnerDead") instanceof ByteTag deadTag)) {
            return true;
        }
        boolean isDead = isDead();
        boolean entityDead = deadTag.value() != 0;
        if (resetUpdate && isDead != entityDead) {
            return true;
        }
        if (!isOurs(entity) || settings(entityDead).get(slot.value()) == null) {
            return true;
        }
        if (!entity.isAlive()) {
            return true;
        }
        if (!npc.isInRange(entity, distance)) {
            if (entity instanceof LivingEntity living) {
                living.setLastHurtByMob(null);
            }
            entity.teleportTo(npc.getX(), npc.getY(), npc.getZ());
            return false;
        }
        if (!settings(isDead).despawnOnTargetLost) {
            return false;
        }
        if (entity instanceof LivingEntity living) {
            if (living.getLastHurtByMob() == null) {
                conveyTarget(living, findTarget());
            }
            if (living.getLastHurtByMob() == null) {
                living.setLastHurtByMob(findTarget());
            }
            return living.getLastHurtByMob() == null;
        }
        return false;
    }

    /** Spawned by this spawner: its {@code SpawnerId} and its UUID as owner. */
    private boolean isOurs(Entity entity) {
        CompoundTag data = entity.getPersistentData();
        return id.equals(data.getStringOr("NpcSpawnerId", ""))
                && data.read("NpcSpawnerOwner", UUIDUtil.CODEC).filter(npc.getUUID()::equals).isPresent();
    }

    /**
     * Adopts the living entities of each empty set found within {@code SettingDistance} (fixed 1.12.2 bug: it adopted
     * only dead ones, so a reload orphaned every living helper), then checks them.
     */
    private void adoptIfPending() {
        if (!adoptPending || !(npc.level() instanceof ServerLevel level)) {
            return;
        }
        adoptPending = false;
        for (boolean isDead : new boolean[] {false, true}) {
            SpawnerSettings set = settings(isDead);
            if (set.spawned.isEmpty()) {
                set.spawned.addAll(level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(distance),
                        entity -> entity != npc && entity.isAlive() && isOurs(entity)
                                && entity.getPersistentData().getBooleanOr("NpcSpawnerDead", false) == isDead));
            }
        }
        checkSpawns();
    }
}
