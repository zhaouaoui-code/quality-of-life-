package qualityoflife.client;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

import qualityoflife.QualityOfLife;
import qualityoflife.sapling.Saplinger;
import qualityoflife.sapling.SaplingerType;

public class SaplingerRenderer extends MobRenderer<Saplinger, LivingEntityRenderState, SaplingerModel> {
	private final Identifier texture;

	public SaplingerRenderer(EntityRendererProvider.Context context, SaplingerType type) {
		super(context, new SaplingerModel(context.bakeLayer(SaplingerModel.layer(type))), 0.35F);
		this.texture = QualityOfLife.id("textures/entity/saplinger/" + type.id() + ".png");
	}

	@Override
	public LivingEntityRenderState createRenderState() {
		return new LivingEntityRenderState();
	}

	@Override
	public Identifier getTextureLocation(LivingEntityRenderState state) {
		return this.texture;
	}
}
