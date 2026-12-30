package qualityoflife.client.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;

import qualityoflife.lightning.GroundSlam;

/** Lightning that shoots over the ground from the place where a hammer hit it, behind a ring that grows until it is gone. */
public class GroundSlamRenderer extends EntityRenderer<GroundSlam, GroundSlamRenderer.State> {
	private static final int RAYS = 11;
	private static final int RING_PIECES = 16;
	/** After this many ticks the ring has got to the edge. */
	private static final float GROW_TICKS = 6.0F;

	public GroundSlamRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(GroundSlam slam, State state, float partialTick) {
		super.extractRenderState(slam, state, partialTick);
		state.slam = slam.getId();
		state.time = slam.tickCount;
		state.age = slam.tickCount + partialTick;
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.age < GroundSlam.VISIBLE_TICKS) {
			collector.submitCustomGeometry(pose, RenderTypes.lightning(), (last, buffer) -> drawArcs(state, new Arcs(last, buffer)));
		}

		super.submit(state, pose, collector, camera);
	}

	private static void drawArcs(State state, Arcs arcs) {
		float grown = Math.min(state.age / GROW_TICKS, 1.0F);
		float outer = GroundSlam.RADIUS * (1.0F - (1.0F - grown) * (1.0F - grown));
		// The rays leave the middle, and get thinner until nothing is left of them.
		float faded = Mth.clamp((state.age - GROW_TICKS) / (GroundSlam.VISIBLE_TICKS - GROW_TICKS), 0.0F, 1.0F);
		float inner = GroundSlam.RADIUS * 0.75F * faded;

		if (outer < 0.1F) {
			return;
		}

		for (int ray = 0; ray < RAYS; ray++) {
			int seed = Arcs.seed(state.slam, ray, state.time);
			float angle = Mth.TWO_PI * (ray + 0.35F * Arcs.noise(state.slam, ray)) / RAYS;
			float end = outer * (0.85F + 0.15F * Arcs.noise(seed, 70));
			// In two pieces, or the way would look too straight.
			float middle = Mth.lerp(0.5F, inner, end);
			float bend = angle + 0.12F * Arcs.noise(seed, 71);
			float middleHeight = 0.2F + 0.12F * Arcs.noise(seed, 72);
			float thickness = 0.07F * (1.0F - 0.75F * faded);
			arcs.bolt(Mth.cos(angle) * inner, 0.12F, Mth.sin(angle) * inner,
					Mth.cos(bend) * middle, middleHeight, Mth.sin(bend) * middle, thickness, 2, seed);
			arcs.bolt(Mth.cos(bend) * middle, middleHeight, Mth.sin(bend) * middle,
					Mth.cos(angle) * end, 0.1F, Mth.sin(angle) * end, thickness, 2, seed + 1);
		}

		if (grown < 1.0F) {
			for (int piece = 0; piece < RING_PIECES; piece++) {
				float from = Mth.TWO_PI * piece / RING_PIECES;
				float to = Mth.TWO_PI * (piece + 1) / RING_PIECES;
				arcs.bolt(Mth.cos(from) * outer, 0.25F, Mth.sin(from) * outer,
						Mth.cos(to) * outer, 0.25F, Mth.sin(to) * outer, 0.06F, 1, Arcs.seed(state.slam, 100 + piece, state.time));
			}
		}
	}

	public static class State extends EntityRenderState {
		public int slam;
		public int time;
		public float age;
	}
}
