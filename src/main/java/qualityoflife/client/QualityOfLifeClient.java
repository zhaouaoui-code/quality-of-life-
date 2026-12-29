package qualityoflife.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.renderer.entity.EntityRenderers;

import qualityoflife.mushroom.Mushrooms;

public final class QualityOfLifeClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ModelLayerRegistry.registerModelLayer(MushlingModel.LAYER, MushlingModel::createLayer);
		Mushrooms.MUSHLINGS.values().forEach(type ->
				EntityRenderers.register(type, MushlingRenderer::new));
		EntityRenderers.register(Mushrooms.SPORE_BALL, SporeBallRenderer::new);
	}
}
