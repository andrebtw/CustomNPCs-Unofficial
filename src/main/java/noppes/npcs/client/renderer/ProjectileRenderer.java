package noppes.npcs.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.projectile.ArrowModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.SpectralArrowRenderer;
import net.minecraft.client.renderer.entity.TippableArrowRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import noppes.npcs.entity.projectile.EntityProjectile;

/**
 * 1.12.2 {@code RenderProjectile}: scaled by {@code size / 10}; arrows as the vanilla arrow model (twice as
 * big, with the arrow's texture and the stuck wobble); 3D shots as the item model turned along the flight;
 * flat shots as a sprite facing the camera. Glowing shots are full bright.
 */
public class ProjectileRenderer extends EntityRenderer<EntityProjectile, ProjectileRenderState> {

    private final ArrowModel arrowModel;
    private final ItemModelResolver itemModelResolver;

    public ProjectileRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.arrowModel = new ArrowModel(context.bakeLayer(ModelLayers.ARROW));
        this.itemModelResolver = context.getItemModelResolver();
    }

    @Override
    protected int getBlockLightLevel(EntityProjectile entity, BlockPos pos) {
        return entity.glows() ? 15 : super.getBlockLightLevel(entity, pos);
    }

    @Override
    public ProjectileRenderState createRenderState() {
        return new ProjectileRenderState();
    }

    @Override
    public void extractRenderState(EntityProjectile entity, ProjectileRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.xRot = entity.getXRot(partialTick);
        state.yRot = entity.getYRot(partialTick);
        state.shake = entity.arrowShake - partialTick;
        state.scale = entity.getSize() / 10.0f;
        state.arrow = entity.isArrow();
        state.is3D = entity.is3D();
        ItemStack item = entity.getItem();
        state.arrowTexture = item.is(Items.SPECTRAL_ARROW) ? SpectralArrowRenderer.SPECTRAL_ARROW_LOCATION
                : item.is(Items.TIPPED_ARROW) ? TippableArrowRenderer.TIPPED_ARROW_LOCATION
                : TippableArrowRenderer.NORMAL_ARROW_LOCATION;
        if (!state.arrow) {
            itemModelResolver.updateForNonLiving(state.item, item,
                    state.is3D ? ItemDisplayContext.FIXED : ItemDisplayContext.GROUND, entity);
        }
    }

    @Override
    public void submit(ProjectileRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.scale(state.scale, state.scale, state.scale);
        if (state.arrow) {
            poseStack.scale(2.0f, 2.0f, 2.0f);
            poseStack.mulPose(Axis.YP.rotationDegrees(state.yRot - 90.0f));
            poseStack.mulPose(Axis.ZP.rotationDegrees(state.xRot));
            collector.submitModel(arrowModel, state, poseStack, RenderTypes.entityCutout(state.arrowTexture),
                    state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor, null);
        } else if (state.is3D) {
            poseStack.mulPose(Axis.YP.rotationDegrees(state.yRot - 180.0f));
            poseStack.mulPose(Axis.XP.rotationDegrees(state.xRot));
            state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        } else {
            poseStack.mulPose(camera.orientation);
            state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        }
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }
}
