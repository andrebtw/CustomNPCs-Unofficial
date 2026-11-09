package noppes.npcs.client.renderer;

import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.resources.Identifier;

/** What {@link ProjectileRenderer} needs of an {@code EntityProjectile}; arrow fields come from the parent. */
public class ProjectileRenderState extends ArrowRenderState {
    public final ItemStackRenderState item = new ItemStackRenderState();
    public float scale = 0.5f;
    public boolean arrow;
    public boolean is3D;
    public Identifier arrowTexture;
}
