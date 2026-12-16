package noppes.npcs.roles;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * The follower (1.12.2 {@code JobFollower}): follows the first CustomNPCs NPC whose name equals
 * {@code FollowingEntityName} ignoring case. Every 10 ticks while not attacking and without a leader, the first
 * living, not killed NPC other than itself within range (the aggro range clamped to 2..{@link EntityCustomNpc#NAV_RANGE},
 * as a box) becomes the leader. The leader is the NPC's {@code getOwner()}, so the owner seams apply and
 * {@code NpcFollowGoal} does the walking. It is dropped when removed, killed or farther than the navigation reach
 * (1.12.2 dropped and re-found it every time it was within the follow range, the same result with extra searches),
 * and by {@link #stop()}. The search starts at once, where 1.12.2 first searched after 40 ticks.
 */
public final class JobFollower extends JobInterface {

    private static final int SEARCH_INTERVAL = 10;

    private String name = "";
    @Nullable
    private EntityCustomNpc leader;
    private int nextSearch;

    public JobFollower(EntityCustomNpc npc) {
        super(npc);
    }

    @Override
    public JobType type() {
        return JobType.FOLLOWER;
    }

    /** The name to follow, as written. */
    public String name() {
        return name;
    }

    /** The leader, or null when it is gone, killed or none was found. */
    @Nullable
    public EntityCustomNpc leader() {
        if (leader != null && (leader.isRemoved() || !leader.isAlive() || leader.isKilled())) {
            leader = null;
        }
        return leader;
    }

    @Nullable
    @Override
    public LivingEntity owner() {
        return leader();
    }

    @Override
    public void load(ValueInput in) {
        name = in.getStringOr("FollowingEntityName", "");
        leader = null;
        nextSearch = 0;
    }

    @Override
    public void save(ValueOutput out) {
        out.putString("FollowingEntityName", name);
    }

    @Override
    public boolean aiShouldExecute() {
        if (npc.isAttacking() || npc.tickCount < nextSearch) {
            return false;
        }
        nextSearch = npc.tickCount + SEARCH_INTERVAL;
        EntityCustomNpc current = leader();
        if (current != null) {
            if (npc.distanceTo(current) > EntityCustomNpc.NAV_RANGE) {
                leader = null;
            }
            return false;
        }
        double range = Math.clamp(npc.stats.getAggroRange(), 2, EntityCustomNpc.NAV_RANGE);
        List<EntityCustomNpc> near = npc.level().getEntitiesOfClass(EntityCustomNpc.class,
                npc.getBoundingBox().inflate(range));
        for (EntityCustomNpc other : near) {
            if (other != npc && !other.isKilled() && other.isAlive() && other.display.getName().equalsIgnoreCase(name)) {
                leader = other;
                break;
            }
        }
        return false;
    }

    @Override
    public void stop() {
        leader = null;
    }

    @Override
    public void reset() {
        leader = null;
    }
}
