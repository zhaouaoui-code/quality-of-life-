package qualityoflife.client.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.lightning.ThorsHammerBlock;
import qualityoflife.lightning.ThorsHammerBlockEntity;

/** Lets lightning crawl over the head of a charged hammer that stands on the ground. The hammer itself is an ordinary block model. */
public class ThorsHammerRenderer implements BlockEntityRenderer<ThorsHammerBlockEntity, ThorsHammerRenderer.State> {
	private static final int ARCS = 6;
	private static final float THICKNESS = 0.02F;
	/** Half the size of the head, with a little air around it. */
	private static final float HALF_LENGTH = 0.36F;
	private static final float HALF_DEPTH = 0.25F;
	private static final float TOP = 0.46F;

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(ThorsHammerBlockEntity hammer, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(hammer, state, partialTick, camera, breakProgress);
		state.charged = hammer.getLevel() != null && hammer.getBlockState().getValueOrElse(ThorsHammerBlock.LIT, false);

		if (state.charged) {
			state.time = hammer.getLevel().getGameTime();
			state.alongX = hammer.getBlockState().getValue(ThorsHammerBlock.FACING).getAxis() == Direction.Axis.Z;
		}
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.charged) {
			collector.submitCustomGeometry(pose, RenderTypes.lightning(), (last, buffer) -> drawArcs(state, new Arcs(last, buffer)));
		}
	}

	private static void drawArcs(State state, Arcs arcs) {
		float halfX = state.alongX ? HALF_LENGTH : HALF_DEPTH;
		float halfZ = state.alongX ? HALF_DEPTH : HALF_LENGTH;

		for (int arc = 0; arc < ARCS; arc++) {
			int seed = Arcs.seed(state.blockPos.hashCode(), arc, state.time);
			// From somewhere on the outline of the head to a place a little further around it.
			float around = Mth.PI * Arcs.noise(seed, 60);
			float end = around + Math.copySign(0.5F, Arcs.noise(seed, 61)) + 0.5F * Arcs.noise(seed, 61);
			float height = TOP * (0.5F + 0.5F * Arcs.noise(seed, 62));
			float endHeight = Mth.clamp(height + TOP * 0.8F * Arcs.noise(seed, 63), 0.04F, TOP);
			arcs.bolt(0.5F + onEdge(Mth.cos(around)) * halfX, height, 0.5F + onEdge(Mth.sin(around)) * halfZ,
					0.5F + onEdge(Mth.cos(end)) * halfX, endHeight, 0.5F + onEdge(Mth.sin(end)) * halfZ, THICKNESS, 1, seed);
		}
	}

	/** Makes a circle nearly square, like the head. */
	private static float onEdge(float value) {
		return Mth.clamp(value * 1.3F, -1.0F, 1.0F);
	}

	public static class State extends BlockEntityRenderState {
		public boolean charged;
		public boolean alongX;
		public long time;
	}
}
