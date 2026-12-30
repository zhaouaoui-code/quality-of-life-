package qualityoflife.client.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

import qualityoflife.lightning.ShockArcs;

/** Lightning that crawls all over someone who was struck by a charged weapon. */
public class ShockArcsRenderer extends EntityRenderer<ShockArcs, ShockArcsRenderer.State> {
	/** Most mobs stick out of their hitbox a little. */
	private static final float MARGIN = 0.12F;
	private static final int MOST_ARCS = 12;

	public ShockArcsRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	/** The arcs are seen from as far as the mob they are on, no matter how small their own entity is. */
	@Override
	public boolean shouldRender(ShockArcs arcs, Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTick) {
		Entity target = arcs.getTarget();
		return target != null && target.shouldRender(cameraX, cameraY, cameraZ)
				&& frustum.isVisible(target.getBoundingBox().inflate(0.5));
	}

	@Override
	public void extractRenderState(ShockArcs arcs, State state, float partialTick) {
		super.extractRenderState(arcs, state, partialTick);
		Entity target = arcs.getTarget();
		state.onTarget = target != null;

		if (target != null) {
			state.offsetX = (float) (Mth.lerp(partialTick, target.xOld, target.getX()) - state.x);
			state.offsetY = (float) (Mth.lerp(partialTick, target.yOld, target.getY()) - state.y);
			state.offsetZ = (float) (Mth.lerp(partialTick, target.zOld, target.getZ()) - state.z);
			state.width = target.getBbWidth();
			state.height = target.getBbHeight();
			state.target = target.getId();
			state.time = arcs.tickCount;
		}
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.onTarget) {
			pose.pushPose();
			pose.translate(state.offsetX, state.offsetY, state.offsetZ);
			collector.submitCustomGeometry(pose, RenderTypes.lightning(), (last, buffer) -> drawArcs(state, new Arcs(last, buffer)));
			pose.popPose();
		}

		super.submit(state, pose, collector, camera);
	}

	private static void drawArcs(State state, Arcs arcs) {
		int count = Math.min(5 + (int) (state.width * state.height * 2.0F), MOST_ARCS);
		float radius = state.width * 0.55F + MARGIN;
		float thickness = Mth.clamp(state.width * 0.03F, 0.016F, 0.05F);

		for (int arc = 0; arc < count; arc++) {
			int seed = Arcs.seed(state.target, arc, state.time);
			float angle = Mth.PI * Arcs.noise(seed, 50);
			float height = state.height * (0.5F + 0.5F * Arcs.noise(seed, 51));
			// Not too far around the mob, because a straight way there would lead through it.
			float around = Arcs.noise(seed, 52) * 0.7F;
			float endAngle = angle + around + Math.copySign(0.4F, around);
			float climb = state.height * (0.3F + 0.15F * Arcs.noise(seed, 53));
			float endHeight = height < state.height * 0.5F ? height + climb : height - climb;
			arcs.bolt(Mth.cos(angle) * radius, height, Mth.sin(angle) * radius,
					Mth.cos(endAngle) * radius, endHeight, Mth.sin(endAngle) * radius, thickness, 1, seed);
		}
	}

	public static class State extends EntityRenderState {
		public boolean onTarget;
		public float offsetX;
		public float offsetY;
		public float offsetZ;
		public float width;
		public float height;
		public int target;
		public int time;
	}
}
