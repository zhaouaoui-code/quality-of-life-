package qualityoflife.client;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

import qualityoflife.QualityOfLife;
import qualityoflife.sapling.Saplinger;
import qualityoflife.sapling.SaplingerType;

public class SaplingerRenderer extends MobRenderer<Saplinger, SaplingerRenderState, SaplingerModel> {
	private final Identifier texture;

	public SaplingerRenderer(EntityRendererProvider.Context context, SaplingerType type) {
		super(context, new SaplingerModel(context.bakeLayer(SaplingerModel.layer(type))), 0.35F);
		this.texture = QualityOfLife.id("textures/entity/saplinger/" + type.id() + ".png");
	}

	@Override
	public SaplingerRenderState createRenderState() {
		return new SaplingerRenderState();
	}

	@Override
	public void extractRenderState(Saplinger saplinger, SaplingerRenderState state, float partialTick) {
		super.extractRenderState(saplinger, state, partialTick);
		state.resting = saplinger.isResting();
	}

	@Override
	public Identifier getTextureLocation(SaplingerRenderState state) {
		return this.texture;
	}
}
