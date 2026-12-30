package qualityoflife.client.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

import qualityoflife.lightning.ThrownHammer;

/** Draws a hammer that flies through the air with its head in front. */
public class ThrownHammerRenderer extends EntityRenderer<ThrownHammer, ThrownHammerRenderer.State> {
	private static final float SIZE = 0.95F;

	private final ItemModelResolver itemModels;

	public ThrownHammerRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.itemModels = context.getItemModelResolver();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	/** It starts so close to the thrower's eyes that it would cover a large part of the view, and it comes back there. */
	@Override
	public boolean shouldRender(ThrownHammer hammer, Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTick) {
		double nearest = hammer.tickCount < 2 ? 2.0 : 1.0;
		return hammer.getPosition(partialTick).distanceToSqr(cameraX, cameraY, cameraZ) >= nearest * nearest
				&& super.shouldRender(hammer, frustum, cameraX, cameraY, cameraZ, partialTick);
	}

	@Override
	public void extractRenderState(ThrownHammer hammer, State state, float partialTick) {
		super.extractRenderState(hammer, state, partialTick);
		this.itemModels.updateForNonLiving(state.item, hammer.getHammer(), ItemDisplayContext.NONE, hammer);
		Vec3 heading = hammer.getHeading(partialTick);
		state.yRot = (float) Math.toDegrees(Mth.atan2(heading.x, heading.z));
		state.xRot = (float) Math.toDegrees(Mth.atan2(heading.y, heading.horizontalDistance())) + hammer.getWobble(partialTick);
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		pose.pushPose();
		pose.translate(0.0F, state.boundingBoxHeight / 2.0F, 0.0F);
		pose.rotateDegrees(Axis.YP, state.yRot - 90.0F);
		// The model stands upright, with its head on top.
		pose.rotateDegrees(Axis.ZP, state.xRot - 90.0F);
		pose.scale(SIZE, SIZE, SIZE);
		state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		pose.popPose();
		super.submit(state, pose, collector, camera);
	}

	public static class State extends EntityRenderState {
		public final ItemStackRenderState item = new ItemStackRenderState();
		public float yRot;
		public float xRot;
	}
}
