package qualityoflife.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.renderer.entity.EntityRenderers;

import qualityoflife.client.lightning.LightningClient;
import qualityoflife.dynamite.Dynamite;
import qualityoflife.gremlin.Gremlins;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.obsidian.Obsidian;
import qualityoflife.sapling.Saplingers;

public final class QualityOfLifeClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ModelLayerRegistry.registerModelLayer(MushlingModel.LAYER, MushlingModel::createLayer);
		Mushrooms.MUSHLINGS.values().forEach(type ->
				EntityRenderers.register(type, MushlingRenderer::new));
		EntityRenderers.register(Dynamite.THROWN_DYNAMITE, ThrownDynamiteRenderer::new);
		EntityRenderers.register(Obsidian.THROWN_SHURIKEN, ObsidianShurikenRenderer::new);
		Gremlins.TYPES.forEach((type, entity) -> {
			ModelLayerRegistry.registerModelLayer(GremlinModel.layer(type), () -> GremlinModel.createLayer(type));
			EntityRenderers.register(entity, context -> new GremlinRenderer(context, type));
		});
		Saplingers.TYPES.forEach((type, entity) -> {
			ModelLayerRegistry.registerModelLayer(SaplingerModel.layer(type), () -> SaplingerModel.createLayer(type));
			EntityRenderers.register(entity, context -> new SaplingerRenderer(context, type));
		});
		EntityRenderers.register(Mushrooms.SPORE_BALL, SporeBallRenderer::new);
		LightningClient.initialize();
	}
}
