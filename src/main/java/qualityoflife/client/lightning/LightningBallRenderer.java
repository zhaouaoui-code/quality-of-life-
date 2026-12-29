package qualityoflife.client.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;

import qualityoflife.lightning.LightningBall;

/** A thrown lightning ball: its picture like a snowball, bright in the dark, with short arcs around it. */
public class LightningBallRenderer extends ThrownItemRenderer<LightningBall> {
	private static final float CENTER = 0.125F;
	private static final float REACH = 0.4F;
	private static final float THICKNESS = 0.015F;
	private static final int ARCS = 5;

	public LightningBallRenderer(EntityRendererProvider.Context context) {
		super(context, 1.0F, true);
	}

	/** It starts so close to the thrower's eyes that it would cover a large part of the view. */
	@Override
	public boolean shouldRender(LightningBall ball, Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTick) {
		boolean tooClose = ball.tickCount < 2 && ball.getPosition(partialTick).distanceToSqr(cameraX, cameraY, cameraZ) < 4.0;
		return !tooClose && super.shouldRender(ball, frustum, cameraX, cameraY, cameraZ, partialTick);
	}

	@Override
	public void submit(ThrownItemRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		super.submit(state, pose, collector, camera);
		pose.pushPose();
		// Turned like the picture, which faces the camera and floats a little above the ball's own position.
		pose.rotate(camera.orientation);
		pose.translate(0.0F, CENTER, 0.0F);
		collector.submitCustomGeometry(pose, RenderTypes.lightning(), (last, buffer) -> drawArcs((long) state.ageInTicks, new Arcs(last, buffer)));
		pose.popPose();
	}

	private static void drawArcs(long age, Arcs arcs) {
		for (int arc = 0; arc < ARCS; arc++) {
			int seed = Arcs.seed(0, arc, age);
			float angle = Mth.PI * Arcs.noise(seed, 50);
			float rise = Arcs.noise(seed, 51);
			float around = REACH * Mth.sqrt(1.0F - rise * rise);
			arcs.bolt(0.0F, 0.0F, 0.0F, Mth.cos(angle) * around, rise * REACH, Mth.sin(angle) * around, THICKNESS, 0, seed);
		}
	}
}
