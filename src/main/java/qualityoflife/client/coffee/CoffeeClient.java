package qualityoflife.client.coffee;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

import qualityoflife.coffee.Coffee;

public final class CoffeeClient {
	private CoffeeClient() {
	}

	public static void initialize() {
		PanRenderer.loadModels();
		BlockEntityRenderers.register(Coffee.PAN_ENTITY, context -> new PanRenderer());
		FrenchPressRenderer.loadModels();
		BlockEntityRenderers.register(Coffee.FRENCH_PRESS_ENTITY, context -> new FrenchPressRenderer());
		ParticleProviderRegistry.getInstance().register(Coffee.STEAM, SteamParticle::provider);
		CoffeeWoodClient.initialize();
	}
}
