package noppes.npcs.entity.projectile;

/** Pure maths of 1.12.2 {@code EntityProjectile} and {@code EntityNPCInterface.shoot}. */
public final class ProjectileMath {

    /** 1.12.2 {@code EntityThrowable.getGravityVelocity()}. */
    public static final float GRAVITY = 0.03f;

    private ProjectileMath() {}

    /** 1.12.2 {@code EntityProjectile.maxBallisticRange}: how far a shot at {@code speed} carries, 0 for no speed. */
    public static double maxBallisticRange(double speed, double eyeHeight) {
        if (speed <= 0.0d) {
            return 0.0d;
        }
        double g = GRAVITY;
        return speed / g * Math.sqrt(speed * speed + 2.0d * g * eyeHeight) * 0.75d;
    }

    /**
     * 1.12.2 {@code getAngleForXYZ}: the launch pitch (degrees) that reaches {@code dy} up at
     * {@code horizontal} away, the flat ({@code arc} false) or the lobbed solution; 45 when out of reach.
     */
    public static float angleForXYZ(float speed, double dy, double horizontal, boolean arc) {
        float g = GRAVITY;
        float v2 = speed * speed;
        double a = g * horizontal;
        double b = g * horizontal * horizontal + 2.0d * dy * v2;
        double disc = v2 * v2 - g * b;
        if (disc < 0.0d) {
            return 45.0f;
        }
        float y = arc ? (float) (v2 + Math.sqrt(disc)) : (float) (v2 - Math.sqrt(disc));
        return (float) Math.atan2(y, a) * 180.0f / (float) Math.PI;
    }

    /** 1.12.2 {@code shoot}: the spread for an {@code Accuracy} of 1..100. */
    public static float inaccuracy(int accuracy) {
        return 20.0f - (float) Math.floor(accuracy / 5.0f);
    }
}
