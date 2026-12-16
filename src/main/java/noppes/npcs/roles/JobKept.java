package noppes.npcs.roles;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * A job whose behaviour is not ported: it does nothing and keeps its 1.12.2 root keys exactly as they were read, so
 * they survive saves until the job's own stage (spec goal 11: the puppet and the builder) or task (ruling P1: the jobs
 * of stage 2d-6 until each one's task replaces its {@link JobType#create} entry). Each key list is the job's 1.12.2
 * {@code save}/{@code load} keys, older forms it still loads included.
 */
public final class JobKept extends JobInterface {

    private static final Map<JobType, List<String>> KEYS = new EnumMap<>(JobType.class);

    static {
        KEYS.put(JobType.HEALER, List.of("HealerData", "HealerRange", "HealerSpeed", "HealerType", "BeaconEffects"));
        KEYS.put(JobType.GUARD, List.of("GuardTargets", "GuardAttackAnimals", "GuardAttackMobs", "GuardAttackCreepers"));
        KEYS.put(JobType.ITEM_GIVER, List.of("igCooldownType", "igGivingMethod", "igCooldown", "ItemGiverId", "igLines",
                "igJobInventory", "igAvailability"));
        KEYS.put(JobType.FOLLOWER, List.of("FollowingEntityName"));
        List<String> spawner = new ArrayList<>(List.of("SpawnerId", "SettingWhenAlive", "SettingWhenDead",
                "SettingDistance", "SpawnerCooldownSetting", "IsExactOffsetSpawn", "DespawnInReset",
                // 1.12.2 "OLD" form
                "SpawnerWhenAlive", "SpawnerWhenDead", "OffsetWhenAlive", "OffsetWhenDead", "DataEntitysWhenAlive",
                "DataEntitysWhenDead", "DespawnOnTargetLostWhenAlive", "DespawnOnTargetLostWhenDead",
                // 1.12.2 "very OLD" form
                "SpawnerDoesntDie", "SpawnerType", "SpawnerXOffset", "SpawnerYOffset", "SpawnerZOffset",
                "DespawnOnTargetLost"));
        for (int i = 1; i < 7; i++) {
            spawner.add("SpawnerNBT" + i);
        }
        KEYS.put(JobType.SPAWNER, List.copyOf(spawner));
        KEYS.put(JobType.CONVERSATION, List.of("ConversationAvailability", "ConversationQuest", "ConversationDelay",
                "ConversationRange", "ConversationMode", "ConversationLines", "ConversationQuestTitle"));
        KEYS.put(JobType.CHUNK_LOADER, List.of("ChunkPlayerLastSeen"));
        List<String> puppet = new ArrayList<>(List.of("Puppet"));
        for (String part : new String[] {"Head", "LArm", "RArm", "Body", "LLeg", "RLeg"}) {
            puppet.add("Puppet" + part);
        }
        for (String part : new String[] {"Head", "LArm", "RArm", "Body", "LLeg", "RLeg"}) {
            puppet.add("Puppet" + part + "2");
        }
        puppet.addAll(List.of("PuppetStanding", "PuppetAttacking", "PuppetMoving", "PuppetAnimate", "PuppetAnimationSpeed"));
        KEYS.put(JobType.PUPPET, List.copyOf(puppet));
        KEYS.put(JobType.BUILDER, List.of("BuildX", "BuildY", "BuildZ", "Placing"));
        KEYS.put(JobType.FARMER, List.of("JobChestMode", "JobHolding", "Range"));
    }

    private final JobType type;
    private final List<String> keys;
    private CompoundTag kept = new CompoundTag();

    public JobKept(EntityCustomNpc npc, JobType type) {
        super(npc);
        this.type = type;
        this.keys = keys(type);
    }

    /** The 1.12.2 root keys {@code type} keeps; empty for a type with none. */
    public static List<String> keys(JobType type) {
        return KEYS.getOrDefault(type, List.of());
    }

    @Override
    public JobType type() {
        return type;
    }

    @Override
    public void load(ValueInput in) {
        CompoundTag root = root(in);
        kept = new CompoundTag();
        for (String key : keys) {
            Tag value = root.get(key);
            if (value != null) {
                kept.put(key, value.copy());
            }
        }
    }

    @Override
    public void save(ValueOutput out) {
        if (!kept.isEmpty()) {
            out.store(ROOT, kept.copy());
        }
    }
}
