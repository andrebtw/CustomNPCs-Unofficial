package noppes.npcs.roles;

import noppes.npcs.entity.EntityCustomNpc;

/**
 * The NPC jobs by their 1.12.2 {@code NpcJob} id (1.12.2 {@code api.constants.JobType}). {@link #create} is the
 * 1.12.2 {@code setToNpc}: a job not ported yet is a {@link JobKept} holding its 1.12.2 keys (ruling P1) until its own
 * task replaces the entry.
 */
public enum JobType {
    NONE(0),
    BARD(1),
    HEALER(2),
    GUARD(3),
    ITEM_GIVER(4),
    FOLLOWER(5),
    SPAWNER(6),
    CONVERSATION(7),
    CHUNK_LOADER(8),
    PUPPET(9),
    BUILDER(10),
    FARMER(11);

    private static final JobType[] BY_ID = new JobType[values().length];

    static {
        for (JobType type : values()) {
            BY_ID[type.id] = type;
        }
    }

    private final int id;

    JobType(int id) {
        this.id = id;
    }

    /** The 1.12.2 {@code NpcJob} id. */
    public int id() {
        return id;
    }

    /** The job with this id; an unknown id is {@link #NONE} (1.12.2 {@code JobType.get}). */
    public static JobType byId(int id) {
        return id >= 0 && id < BY_ID.length ? BY_ID[id] : NONE;
    }

    /** A new job of this type for {@code npc}; {@link #NONE} is the shared {@link JobInterface#NONE}. */
    public JobInterface create(EntityCustomNpc npc) {
        return switch (this) {
            case NONE -> JobInterface.NONE;
            case BARD -> new JobBard(npc);
            case HEALER -> new JobHealer(npc);
            case GUARD -> new JobGuard(npc);
            case ITEM_GIVER -> new JobItemGiver(npc);
            case FOLLOWER -> new JobFollower(npc);
            case CONVERSATION -> new JobConversation(npc);
            case CHUNK_LOADER -> new JobChunkLoader(npc);
            case SPAWNER -> new JobSpawner(npc);
            case FARMER -> new JobFarmer(npc);
            default -> new JobKept(npc, this);
        };
    }
}
