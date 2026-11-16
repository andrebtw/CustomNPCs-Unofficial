package noppes.npcs.ai.control;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Port of 1.12.2 {@code FlyingMoveHelper}: every fifth tick the NPC gets an impulse of {@code MOVEMENT_SPEED / 2.5}
 * (at most 0.1 within 3 blocks) towards the wanted position, and turns to face its motion. It never sets the
 * walk inputs and ignores the speed modifier, as 1.12.2 did. Used by flying and swimming NPCs.
 */
public class NpcFlyingMoveControl extends MoveControl {

    private int courseChangeCooldown;

    public NpcFlyingMoveControl(Mob mob) {
        super(mob);
    }

    /** The impulse added to the motion every course change. */
    public static double impulse(double distance, double moveSpeed) {
        double speed = moveSpeed / 2.5;
        if (distance < 3.0 && speed > 0.1) {
            speed = 0.1;
        }
        return speed;
    }

    @Override
    public void tick() {
        if (operation != Operation.MOVE_TO || courseChangeCooldown-- > 0) {
            return;
        }
        courseChangeCooldown = 4;
        double dx = wantedX - mob.getX();
        double dy = wantedY - mob.getY();
        double dz = wantedZ - mob.getZ();
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist > 0.5 && pathIsClear(dx, dy, dz, dist)) {
            double speed = impulse(dist, mob.getAttributeValue(Attributes.MOVEMENT_SPEED));
            Vec3 motion = mob.getDeltaMovement().add(dx / dist * speed, dy / dist * speed, dz / dist * speed);
            mob.setDeltaMovement(motion);
            float yaw = (float) (-Math.atan2(motion.x, motion.z) * 180.0 / Math.PI);
            mob.setYRot(yaw);
            mob.yBodyRot = yaw;
        } else {
            operation = Operation.WAIT;
        }
    }

    private boolean pathIsClear(double dx, double dy, double dz, double dist) {
        double sx = dx / dist;
        double sy = dy / dist;
        double sz = dz / dist;
        AABB box = mob.getBoundingBox();
        for (int i = 1; i < dist; i++) {
            box = box.move(sx, sy, sz);
            if (!mob.level().noCollision(mob, box)) {
                return false;
            }
        }
        return true;
    }
}
