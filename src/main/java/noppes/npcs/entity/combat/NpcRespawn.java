package noppes.npcs.entity.combat;

/** 1.12.2 {@code EntityNPCInterface.onDeathUpdate}: when a killed NPC comes back. */
public final class NpcRespawn {

    private NpcRespawn() {}

    /**
     * SpawnCycle 0 respawns once {@code killedTime} has passed, 1 only by day, 2 only by night; 3 (never)
     * and 4 (natural) never do, their body is removed instead.
     */
    public static boolean shouldRespawn(int spawnCycle, long killedTime, long now, boolean day) {
        if (killedTime >= now) {
            return false;
        }
        return spawnCycle == 0 || (spawnCycle == 1 && day) || (spawnCycle == 2 && !day);
    }
}
