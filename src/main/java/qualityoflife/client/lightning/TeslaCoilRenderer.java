package qualityoflife.client.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.lightning.TeslaCoilBlock;
import qualityoflife.lightning.TeslaCoilBlockEntity;

/** Lets lightning dance around the iron ball of a charged tesla coil. The coil itself is an ordinary block model. */
public class TeslaCoilRenderer implements BlockEntityRenderer<TeslaCoilBlockEntity, TeslaCoilRenderer.State> {
	private static final float BALL_HEIGHT = 14.5F / 16.0F;
	private static final int ARCS = 4;
	/** How many ticks an arc sweeps through the air before it jumps to another place. */
	private static final int SWEEP_TICKS = 13;
	private static final float SWEEP = 1.4F;
	private static final float THICKNESS = 0.022F;

	@Override
	public State createRenderState() {
		return new State();
	}

	/** The arcs reach into the space above, which can be in view while the part of the world that the coil is in is not. */
	@Override
	public boolean shouldRenderOffScreen() {
		return true;
	}

	@Override
	public void extractRenderState(TeslaCoilBlockEntity coil, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(coil, state, partialTick, camera, breakProgress);
		state.charged = coil.getLevel() != null && coil.getBlockState().getValueOrElse(TeslaCoilBlock.LIT, false);

		if (state.charged) {
			state.time = coil.getLevel().getGameTime();
			state.partialTick = partialTick;
		}
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		// The game draws it even behind the camera, so look here whether its arcs are in view.
		if (state.charged && camera.cullFrustum.isVisible(new AABB(state.blockPos).inflate(1.0))) {
			collector.submitCustomGeometry(pose, RenderTypes.lightning(), (last, buffer) -> drawArcs(state, new Arcs(last, buffer)));
		}
	}

	private static void drawArcs(State state, Arcs arcs) {
		int coil = state.blockPos.hashCode();

		for (int arc = 0; arc < ARCS; arc++) {
			long time = state.time + arc * 5;
			int place = Mth.murmurHash3Mixer(coil + arc * 31 + (int) (time / SWEEP_TICKS) * 17);

			if (Arcs.noise(place, 0) < -0.5F) {
				continue; // A short rest now and then.
			}

			float swept = (time % SWEEP_TICKS + state.partialTick) / SWEEP_TICKS;
			float angle = Mth.PI * Arcs.noise(place, 1) + SWEEP * swept * Math.signum(Arcs.noise(place, 2));
			float reach = 0.6F + 0.2F * Arcs.noise(place, 3);
			float height = BALL_HEIGHT + 0.15F + 0.4F * Arcs.noise(place, 4);
			arcs.bolt(0.5F, BALL_HEIGHT, 0.5F, 0.5F + Mth.cos(angle) * reach, height, 0.5F + Mth.sin(angle) * reach,
					THICKNESS, 2, Arcs.seed(coil, arc, state.time));
		}
	}

	public static class State extends BlockEntityRenderState {
		public boolean charged;
		public long time;
		public float partialTick;
	}
}
