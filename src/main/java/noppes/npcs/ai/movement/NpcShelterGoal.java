package noppes.npcs.ai.movement;

import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * 1.12.2 {@code EntityAIMoveIndoors} ({@code night}, FindShelter 0) and {@code EntityAIFindShade} (day,
 * FindShelter 1): an exposed NPC walks to a dark covered spot within 10 blocks. Night: at night or in rain,
 * when under open sky or in light 8 or less. Day: by day, when under open sky. "Dark" is 1.12.2
 * {@code getBlockPathWeight} below 0 (the NPC's walk-target value).
 * Not while fighting: 1.12.2 ran it beside the attack goal (different mutex bits); 1.21 MOVE goals exclude each
 * other, and the shelter's priority would cut the fight off.
 * Fix: 1.12.2 also required a dimension without sky light ({@code hasSkyLight} where vanilla's
 * {@code hasNoSky} was meant), so night shelter never ran in the overworld.
 */
public final class NpcShelterGoal extends Goal {

    private final EntityCustomNpc npc;
    private final boolean night;
    @Nullable
    private BlockPos shelter;

    public NpcShelterGoal(EntityCustomNpc npc, boolean night) {
        this.npc = npc;
        this.night = night;
        setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    /**
     * 1.12.2 {@code EntityAIReturn} shelter checks: no return home while the home is exposed (FindShelter 0:
     * at night or in rain, home under open sky or in light 8 or less; 1: by day, home under open sky).
     * Fix: the home block is taken by floor (1.12.2 cast to int, the neighbouring block at negative x/z).
     */
    public static boolean blocksReturn(EntityCustomNpc npc) {
        int findShelter = npc.ai.getFindShelter();
        if (findShelter != 0 && findShelter != 1) {
            return false;
        }
        Level level = npc.level();
        BlockPos home = BlockPos.containing(npc.getHomePoint());
        boolean day = level.isBrightOutside();
        if (findShelter == 0) {
            return (!day || level.isRaining()) && (level.canSeeSky(home) || level.getRawBrightness(home, 0) <= 8);
        }
        return day && level.canSeeSky(home);
    }

    @Override
    public boolean canUse() {
        if (npc.isAttacking() || npc.getTarget() != null) { // 1.12.2 ran it (PASSIVE) beside the attack (PATHING): a fight is never dropped
            return false;
        }
        Level level = npc.level();
        BlockPos pos = BlockPos.containing(npc.getX(), npc.getBoundingBox().minY, npc.getZ());
        boolean day = level.isBrightOutside();
        if (night) {
            if (day && !level.isRaining()) {
                return false;
            }
            if (!level.canSeeSky(pos) && level.getRawBrightness(pos, 0) > 8) {
                return false;
            }
        } else if (!day || !level.canSeeSky(pos)) {
            return false;
        }
        shelter = findShelter(pos);
        return shelter != null;
    }

    @Nullable
    private BlockPos findShelter(BlockPos pos) {
        RandomSource random = npc.getRandom();
        for (int i = 0; i < 10; i++) {
            BlockPos spot = pos.offset(random.nextInt(20) - 10, random.nextInt(6) - 3, random.nextInt(20) - 10);
            if (!npc.level().canSeeSky(spot) && npc.getWalkTargetValue(spot) < 0.0f) {
                return spot;
            }
        }
        return null;
    }

    @Override
    public void start() {
        if (shelter != null) { // onto the block itself, as 1.12.2 tryMoveToXYZ
            npc.getNavigation().moveTo(shelter.getX() + 0.5d, shelter.getY(), shelter.getZ() + 0.5d, 0, 1.0d);
        }
    }

    @Override
    public boolean canContinueToUse() {
        return !npc.isAttacking() && npc.getTarget() == null && !npc.getNavigation().isDone();
    }

    @Override
    public void stop() {
        shelter = null;
    }
}
