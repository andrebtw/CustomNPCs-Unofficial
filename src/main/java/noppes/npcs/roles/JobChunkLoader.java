package noppes.npcs.roles;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.world.NpcChunkTickets;

/**
 * The chunk loader (1.12.2 {@code JobChunkLoader}; "never seen" is -1 where 1.12.2 reset to 0 and read a missing key as 0, which timed out the same). {@code ChunkPlayerLastSeen} is the wall-clock millisecond a
 * player was last within {@link #RANGE} blocks (-1 never). Every 20 ticks a player in range sets it to now; once seen,
 * until {@link #TIMEOUT_MILLIS} after it, the 3x3 chunks around the NPC are forced (ticking) through
 * {@link NpcChunkTickets}, chunks left behind released; after the timeout all are released. Also released when the
 * NPC is reset, killed or removed and when the job is replaced. A saved time later than now reads as now.
 */
public final class JobChunkLoader extends JobInterface {

    public static final int RANGE = 48;
    public static final long TIMEOUT_MILLIS = 600_000L;
    /** Ticks after server start by which an inherited ticket's NPC must have claimed, or it is released. */
    public static final int STALE_TICKS = 600;
    private static final int INTERVAL = 20;

    private long lastSeen = -1L;
    private int ticks = INTERVAL;
    /** True after this job claimed; a fresh job (a loaded NPC) must not release the tickets it inherited. */
    private boolean claimed;
    /** Test seam: only these players count as seen (GameTests share one level, so a neighbour's player is in range). */
    private java.util.function.Predicate<Player> watched = player -> true;

    public JobChunkLoader(EntityCustomNpc npc) {
        super(npc);
    }

    @Override
    public JobType type() {
        return JobType.CHUNK_LOADER;
    }

    /** Test seam: only players matching {@code filter} count as seen; reset by a new job. */
    public void watchOnly(java.util.function.Predicate<Player> filter) {
        watched = filter;
    }

    /** {@code ChunkPlayerLastSeen}: -1 never seen. */
    public long lastSeen() {
        return lastSeen;
    }

    @Override
    public void load(ValueInput in) {
        lastSeen = Math.min(in.getLongOr("ChunkPlayerLastSeen", -1L), System.currentTimeMillis());
    }

    @Override
    public void save(ValueOutput out) {
        out.putLong("ChunkPlayerLastSeen", lastSeen);
    }

    /** The work runs here, as in 1.12.2: never starts the goal. */
    @Override
    public boolean aiShouldExecute() {
        if (--ticks > 0) {
            return false;
        }
        ticks = INTERVAL;
        long now = System.currentTimeMillis();
        List<Player> players = npc.level().getEntitiesOfClass(Player.class, npc.getBoundingBox().inflate(RANGE), watched);
        if (!players.isEmpty()) {
            lastSeen = now;
        }
        if (lastSeen > -1L) {
            if (now > lastSeen + TIMEOUT_MILLIS) {
                release();
                return false;
            }
            ChunkPos centre = npc.chunkPosition();
            Set<ChunkPos> wanted = new HashSet<>();
            for (int u = -1; u <= 1; u++) {
                for (int v = -1; v <= 1; v++) {
                    wanted.add(new ChunkPos(centre.x + u, centre.z + v));
                }
            }
            NpcChunkTickets.claim(npc, wanted);
            claimed = true;
        }
        return false;
    }

    @Override
    public boolean aiContinueExecute() {
        return false;
    }

    @Override
    public void reset() {
        // A job made when the NPC loads is reset too: it has claimed nothing and leaves inherited tickets alone.
        if (claimed) {
            release();
        }
        lastSeen = -1L;
    }

    @Override
    public void killed() {
        release();
    }

    /** Death with AI disabled never reaches {@link #killed()}; the NPC lies there, so it stops loading too. */
    @Override
    public void aiDeathExecute(@javax.annotation.Nullable Entity attacker) {
        release();
    }

    @Override
    public void delete() {
        release();
    }

    private void release() {
        NpcChunkTickets.release(npc);
        claimed = false;
    }
}
