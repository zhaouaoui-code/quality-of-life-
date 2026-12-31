package qualityoflife.client.shroom;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

import qualityoflife.QualityOfLife;
import qualityoflife.client.MushlingModel;
import qualityoflife.client.MushlingRenderState;
import qualityoflife.client.MushlingRenderer;
import qualityoflife.mushroom.Mushling;
import qualityoflife.shroom.AngryMushling;

/** The same as any other mushling, but with an angry look, and it grows and withers. */
public class AngryMushlingRenderer extends MushlingRenderer {
	private static final int WITHERED = 0x7A6A58;

	public AngryMushlingRenderer(EntityRendererProvider.Context context) {
		super(context);
		addLayer(new EyesLayer(this));
	}

	private static class State extends MushlingRenderState {
		/** From 0 to 1, but never quite flat. */
		float grown;
		float withered;
		float swing;
	}

	@Override
	public MushlingRenderState createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Mushling mushling, MushlingRenderState state, float partialTick) {
		super.extractRenderState(mushling, state, partialTick);

		if (mushling instanceof AngryMushling angry && state instanceof State look) {
			float time = angry.getTime(partialTick);
			look.grown = Mth.clamp(time / AngryMushling.GROWTH_TICKS, 0.02F, 1.0F);
			look.withered = Mth.clamp((time - AngryMushling.LIFETIME) / AngryMushling.WITHER_TICKS, 0.0F, 0.98F);
			look.swing = angry.getSwingAnimation(partialTick);
		}
	}

	/** Shoots up a little too high and becomes wide last, bows when it hits somebody, and shrivels in the end. */
	@Override
	protected void scale(MushlingRenderState state, PoseStack pose) {
		super.scale(state, pose);

		if (state instanceof State look) {
			float left = 1.0F - look.withered * look.withered;
			float high = Mth.sin(look.grown * 2.1F) / Mth.sin(2.1F);
			float wide = look.grown * (0.6F + 0.4F * look.grown);
			pose.rotateDegrees(Axis.XP, 8.0F * Math.min(look.walkAnimationSpeed, 1.0F) + 40.0F * Mth.sin(Mth.PI * look.swing));
			pose.scale(wide * (0.4F + 0.6F * left), high * left, wide * (0.4F + 0.6F * left));
		}
	}

	@Override
	protected int getModelTint(MushlingRenderState state) {
		return state instanceof State look ? ARGB.opaque(ARGB.srgbLerp(look.withered, 0xFFFFFF, WITHERED)) : super.getModelTint(state);
	}

	@Override
	protected float getShadowRadius(MushlingRenderState state) {
		return state instanceof State look ? super.getShadowRadius(state) * look.grown * (1.0F - look.withered) : super.getShadowRadius(state);
	}

	/** Eyes that glow with rage, below a dark frown. They go out when it withers. */
	private static class EyesLayer extends RenderLayer<MushlingRenderState, MushlingModel> {
		private static final RenderType EYES = RenderTypes.entityTranslucentEmissive(QualityOfLife.id("textures/entity/mushling/angry.png"));

		EyesLayer(AngryMushlingRenderer renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack pose, SubmitNodeCollector collector, int light, MushlingRenderState state, float yRot, float xRot) {
			if (!state.isInvisible && state instanceof State look) {
				collector.order(1).submitModel(getParentModel(), state, pose, EYES, light, OverlayTexture.NO_OVERLAY, ARGB.white(1.0F - look.withered), null, state.outlineColor);
			}
		}
	}
}
