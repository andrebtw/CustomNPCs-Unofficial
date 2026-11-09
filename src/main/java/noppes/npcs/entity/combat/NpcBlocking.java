package noppes.npcs.entity.combat;

import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import noppes.npcs.ai.NpcMath;

/** 1.12.2 {@code EntityNPCInterface.canBlockDamageSource}: which side a hit comes from and the chance to block it. */
public final class NpcBlocking {

    /** What a hand holds, for {@link #chance}. */
    public static final int NONE = 0, SWORD = 1, SHIELD = 2;

    private NpcBlocking() {}

    /**
     * 0 behind, 1 front right, 2 front left. As 1.12.2: the source is in front when the horizontal
     * direction from the source to the NPC points against the look; then {@code yaw(npc→source) - yRot}
     * (not normalised) below 180 is the right side.
     */
    public static int side(Vec3 npcPos, float npcYRot, Vec3 npcLook, Vec3 sourcePos) {
        Vec3 fromSource = new Vec3(npcPos.x - sourcePos.x, 0.0d, npcPos.z - sourcePos.z).normalize();
        if (fromSource.dot(npcLook) >= 0.0d) {
            return 0;
        }
        double yaw = NpcMath.yawPitch(new Vec3(npcPos.x, 0.0d, npcPos.z), new Vec3(sourcePos.x, 0.0d, sourcePos.z))[0];
        return (float) yaw - npcYRot < 180.0f ? 1 : 2;
    }

    /** The 1.12.2 block chance (0..1) for {@code ChanceBlockDamage} {@code pct} and the hands on that side. */
    public static float chance(float pct, int side, boolean hasProjectile, int right, int left) {
        float c = pct / 100.0f;
        if (c <= 0.0f || side <= 0) {
            return 0.0f;
        }
        if (hasProjectile) {
            return c / 3.0f;
        }
        if (side == 1) {
            if (right == SWORD) { return Math.max(c * 1.3333f, 0.25f); }
            if (right == SHIELD) { return Math.max(c * 2.0f, 0.75f); }
        } else {
            if (left == SWORD) { return Math.max(c * 1.1667f, 0.1f); }
            if (left == SHIELD) { return Math.max(c * 1.75f, 0.5f); }
        }
        return c;
    }

    /** Swords by tag; anything that blocks attacks (the shield) counts as a shield. */
    public static int kind(ItemStack stack) {
        if (stack.has(DataComponents.BLOCKS_ATTACKS)) { return SHIELD; }
        if (stack.is(ItemTags.SWORDS)) { return SWORD; }
        return NONE;
    }
}
