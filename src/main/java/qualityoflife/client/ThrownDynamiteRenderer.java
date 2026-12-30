package qualityoflife.client;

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
import net.minecraft.world.item.ItemDisplayContext;

import qualityoflife.dynamite.ThrownDynamite;

/** Draws a thrown stick with a burning fuse that tumbles end over end. */
public class ThrownDynamiteRenderer extends EntityRenderer<ThrownDynamite, ThrownDynamiteRenderer.State> {
	private static final float SIZE = 0.7F;
	/** In degrees per tick. */
	private static final float SPIN = 24.0F;

	private final ItemModelResolver itemModels;

	public ThrownDynamiteRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.itemModels = context.getItemModelResolver();
		this.shadowRadius = 0.15F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	/** It starts so close to the thrower's eyes that it would cover a large part of the view. */
	@Override
	public boolean shouldRender(ThrownDynamite dynamite, Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTick) {
		boolean tooClose = dynamite.tickCount < 2 && dynamite.getPosition(partialTick).distanceToSqr(cameraX, cameraY, cameraZ) < 4.0;
		return !tooClose && super.shouldRender(dynamite, frustum, cameraX, cameraY, cameraZ, partialTick);
	}

	@Override
	public void extractRenderState(ThrownDynamite dynamite, State state, float partialTick) {
		super.extractRenderState(dynamite, state, partialTick);
		this.itemModels.updateForNonLiving(state.item, dynamite.getItem(), ItemDisplayContext.NONE, dynamite);
		state.yRot = dynamite.getYRot(partialTick);
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		pose.pushPose();
		pose.translate(0.0F, 0.125F, 0.0F);
		pose.rotateDegrees(Axis.YP, state.yRot);
		pose.rotateDegrees(Axis.XP, state.ageInTicks * SPIN);
		pose.scale(SIZE, SIZE, SIZE);
		state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		pose.popPose();
		super.submit(state, pose, collector, camera);
	}

	public static class State extends EntityRenderState {
		public final ItemStackRenderState item = new ItemStackRenderState();
		public float yRot;
	}
}
