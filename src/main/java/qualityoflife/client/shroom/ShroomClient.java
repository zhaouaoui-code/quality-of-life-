package qualityoflife.client.shroom;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.renderer.entity.EntityRenderers;

import qualityoflife.shroom.Shrooms;

public final class ShroomClient {
	private ShroomClient() {
	}

	public static void initialize() {
		ModelLayerRegistry.registerModelLayer(ShroomlordModel.LAYER, ShroomlordModel::createLayer);
		ModelLayerRegistry.registerModelLayer(ShroomlordSporeModel.SPORE, ShroomlordSporeModel::createSpore);
		ModelLayerRegistry.registerModelLayer(ShroomlordSporeModel.MIST, ShroomlordSporeModel::createMist);
		EntityRenderers.register(Shrooms.SHROOMLORD, ShroomlordRenderer::new);
		EntityRenderers.register(Shrooms.SHROOMLORD_SPORE, ShroomlordSporeRenderer::new);
		Shrooms.ANGRY_MUSHLINGS.values().forEach(type -> EntityRenderers.register(type, AngryMushlingRenderer::new));
		ModelLayerRegistry.registerModelLayer(SporeChestplateLayer.LAYER, SporeChestplateLayer::createLayer);
		ModelLayerRegistry.registerModelLayer(SporeChestplateLayer.BROKEN_LAYER, SporeChestplateLayer::createBrokenLayer);
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> SporeChestplateLayer.addTo(renderer, helper, context));
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> TornLeatherTexture.addTo(client.getTextureManager()));
	}
}
