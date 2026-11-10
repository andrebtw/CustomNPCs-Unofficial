package noppes.npcs.ai.control;

import net.minecraft.world.entity.ai.control.BodyRotationControl;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * Vanilla body rotation, except while the NPC's look goal holds its body at {@code Orientation}
 * (StandingState 1, 3, 4; ruling 4). The fixed yaw is synced, so both sides hold it.
 */
public final class NpcBodyRotationControl extends BodyRotationControl {

    private final EntityCustomNpc npc;

    public NpcBodyRotationControl(EntityCustomNpc npc) {
        super(npc);
        this.npc = npc;
    }

    @Override
    public void clientTick() {
        float fixed = npc.getFixedBodyYaw();
        if (Float.isNaN(fixed)) {
            super.clientTick();
        } else {
            npc.yBodyRot = fixed;
        }
    }
}
