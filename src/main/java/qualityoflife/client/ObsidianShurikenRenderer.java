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
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import qualityoflife.obsidian.ObsidianShuriken;

/** Draws a shuriken that whirls through the air, and stays wedged with a short wobble where it hits a block. */
public class ObsidianShurikenRenderer extends EntityRenderer<ObsidianShuriken, ObsidianShurikenRenderer.State> {
	private static final float SIZE = 0.7F;
	/** Tilted towards the thrower, who would otherwise only see its edge. */
	private static final float TILT = 25.0F;

	private final ItemModelResolver itemModels;

	public ObsidianShurikenRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.itemModels = context.getItemModelResolver();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	/** It starts so close to the thrower's eyes that it would cover a large part of the view. */
	@Override
	public boolean shouldRender(ObsidianShuriken shuriken, Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTick) {
		boolean tooClose = shuriken.tickCount < 2 && shuriken.getPosition(partialTick).distanceToSqr(cameraX, cameraY, cameraZ) < 4.0;
		return !tooClose && super.shouldRender(shuriken, frustum, cameraX, cameraY, cameraZ, partialTick);
	}

	@Override
	public void extractRenderState(ObsidianShuriken shuriken, State state, float partialTick) {
		super.extractRenderState(shuriken, state, partialTick);
		ItemStack stack = shuriken.getPickupItemStackOrigin();

		if (shuriken.gleams()) {
			stack = stack.copy();
			stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		}

		this.itemModels.updateForNonLiving(state.item, stack, ItemDisplayContext.NONE, shuriken);
		state.yRot = shuriken.getYRot(partialTick);
		state.xRot = shuriken.getXRot(partialTick);
		state.spin = shuriken.getSpin(partialTick);
		float shake = shuriken.shakeTime - partialTick;
		state.wobble = shake > 0.0F ? -Mth.sin(shake * 3.0F) * shake * 1.5F : 0.0F;
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		pose.pushPose();
		pose.rotateDegrees(Axis.YP, state.yRot - 90.0F);
		pose.rotateDegrees(Axis.ZP, state.xRot - TILT + state.wobble);
		// Lay the star flat, leaning a little to one side.
		pose.rotateDegrees(Axis.XP, 90.0F - TILT);
		pose.rotateDegrees(Axis.ZP, state.spin);
		pose.scale(SIZE, SIZE, SIZE);
		state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		pose.popPose();
		super.submit(state, pose, collector, camera);
	}

	public static class State extends EntityRenderState {
		public final ItemStackRenderState item = new ItemStackRenderState();
		public float yRot;
		public float xRot;
		public float spin;
		public float wobble;
	}
}
