package qualityoflife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

import qualityoflife.QualityOfLife;
import qualityoflife.mushroom.Mushling;

public class MushlingRenderer extends MobRenderer<Mushling, MushlingRenderState, MushlingModel> {
	public MushlingRenderer(EntityRendererProvider.Context context) {
		super(context, new MushlingModel(context.bakeLayer(MushlingModel.LAYER)), 0.3F);
	}

	@Override
	public MushlingRenderState createRenderState() {
		return new MushlingRenderState();
	}

	@Override
	public void extractRenderState(Mushling mushling, MushlingRenderState state, float partialTick) {
		super.extractRenderState(mushling, state, partialTick);
		state.mushroom = mushling.mushroom;
	}

	@Override
	protected void scale(MushlingRenderState state, PoseStack pose) {
		if (state.isBaby) {
			pose.scale(0.5F, 0.5F, 0.5F);
		}
	}

	@Override
	public Identifier getTextureLocation(MushlingRenderState state) {
		return QualityOfLife.id("textures/entity/mushling/" + state.mushroom.id() + ".png");
	}
}
