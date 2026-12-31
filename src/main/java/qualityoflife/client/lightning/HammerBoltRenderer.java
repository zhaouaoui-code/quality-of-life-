package qualityoflife.client.lightning;

import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import qualityoflife.lightning.HammerBolt;

/** A long bolt of lightning, and thin ones from its end to those that it jumped to. */
public class HammerBoltRenderer extends EntityRenderer<HammerBolt, HammerBoltRenderer.State> {
	/** How long the pieces of the bolt are, in blocks. */
	private static final float PIECE = 5.0F;
	private static final float THICKNESS = 0.09F;
	/** The farther away it is from the hammer, the thicker, or nobody could see where it hits. */
	private static final float THICKER_PER_BLOCK = 0.0025F;
	private static final float ARC_THICKNESS = 0.045F;
	/** How far it is off the straight line. */
	private static final float SWAY = 0.35F;
	/** After this many ticks it gets thinner. */
	private static final float BRIGHT_TICKS = 4.0F;

	public HammerBoltRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	/** It is much longer than its own entity, and only there for a moment. */
	@Override
	public boolean shouldRender(HammerBolt bolt, Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTick) {
		return true;
	}

	@Override
	protected boolean affectedByCulling(HammerBolt bolt) {
		return false;
	}

	@Override
	public void extractRenderState(HammerBolt bolt, State state, float partialTick) {
		super.extractRenderState(bolt, state, partialTick);
		state.bolt = bolt.getId();
		state.time = bolt.tickCount;
		state.age = bolt.tickCount + partialTick;
		state.way = bolt.getWay();
		state.arcs = bolt.getArcs();
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.age < HammerBolt.VISIBLE_TICKS) {
			collector.submitCustomGeometry(pose, RenderTypes.lightning(), (last, buffer) -> drawArcs(state, new Arcs(last, buffer)));
		}

		super.submit(state, pose, collector, camera);
	}

	private static void drawArcs(State state, Arcs arcs) {
		float left = 1.0F - Mth.clamp((state.age - BRIGHT_TICKS) / (HammerBolt.VISIBLE_TICKS - BRIGHT_TICKS), 0.0F, 1.0F);
		Vector3f end = new Vector3f(state.way);
		float length = end.length();
		int pieces = Math.max(Math.round(length / PIECE), 1);
		Vector3f from = new Vector3f();

		for (int piece = 1; piece <= pieces; piece++) {
			int seed = Arcs.seed(state.bolt, piece, state.time);
			Vector3f to = new Vector3f(state.way).mul((float) piece / pieces);

			if (piece < pieces) {
				// The next piece starts here too, so this must not depend on anything else. Close to the hammer it stays in front of the hand.
				float sway = SWAY * Math.min(piece / 3.0F, 1.0F);
				to.add(sway * Arcs.noise(seed, 80), sway * Arcs.noise(seed, 81), sway * Arcs.noise(seed, 82));
			}

			float thickness = (THICKNESS + THICKER_PER_BLOCK * length * piece / pieces) * left;
			arcs.piece(from.x, from.y, from.z, to.x, to.y, to.z, thickness, 1, seed);
			from = to;
		}

		for (int arc = 0; arc < state.arcs.size(); arc++) {
			Vector3fc target = state.arcs.get(arc);
			// From far away they have to be thick too.
			arcs.bolt(end.x, end.y, end.z, target.x(), target.y(), target.z(), (ARC_THICKNESS + THICKER_PER_BLOCK * length * 0.5F) * left, 2, Arcs.seed(state.bolt, 200 + arc, state.time));
		}
	}

	public static class State extends EntityRenderState {
		public int bolt;
		public int time;
		public float age;
		public Vector3fc way = new Vector3f();
		public List<Vector3fc> arcs = List.of();
	}
}
