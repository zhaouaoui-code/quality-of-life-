package qualityoflife.client;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import qualityoflife.QualityOfLife;
import qualityoflife.elemental.Wave;

public class WaveRenderer extends MobRenderer<Wave, WaveRenderer.State, WaveModel> {
	private static final Identifier TEXTURE = QualityOfLife.id("textures/entity/elemental/wave.png");
	private static final RenderType GLOW = RenderTypes.eyes(QualityOfLife.id("textures/entity/elemental/wave_glow.png"));

	public WaveRenderer(EntityRendererProvider.Context context) {
		super(context, new WaveModel(context.bakeLayer(WaveModel.LAYER)), 0.5F);
		// It shines a little, or nobody would see it deep down.
		addLayer(new EyesLayer<>(this) {
			@Override
			public RenderType renderType() {
				return GLOW;
			}
		});
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Wave wave, State state, float partialTick) {
		super.extractRenderState(wave, state, partialTick);
		state.charge = wave.getCharge(partialTick);
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return TEXTURE;
	}

	public static class State extends LivingEntityRenderState {
		/** How far it is about to shoot, from 0 to 1. */
		public float charge;
	}
}
