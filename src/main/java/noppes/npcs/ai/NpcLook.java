package noppes.npcs.ai;

/** Look maths from 1.12.2 {@code EntityAILook}. */
public final class NpcLook {

    private NpcLook() {}

    /** Minecraft yaw (degrees in [-180, 180), 0 = south, 90 = west) of the horizontal direction (lookX, lookZ). */
    public static float yawOf(double lookX, double lookZ) {
        double yaw = Math.toDegrees(Math.atan2(lookZ, lookX)) - 90.0d;
        return (float) (((yaw % 360.0d) + 540.0d) % 360.0d - 180.0d);
    }

    /**
     * 1.12.2 random look angle (radians, for {@code lookX = cos}, {@code lookZ = sin}): StandingState 3 picks
     * {@code orientation + 36..144} degrees in that convention, i.e. a yaw within 54 degrees of the
     * orientation; the other types pick any direction. {@code r} is a random number in [0, 1).
     */
    public static double randomAngle(int standingType, int orientation, double r) {
        if (standingType == 3) {
            return Math.toRadians(orientation) + Math.PI / 5.0d + Math.PI * 3.0d / 5.0d * r;
        }
        return Math.PI * 2.0d * r;
    }
}
