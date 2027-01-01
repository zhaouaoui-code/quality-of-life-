package qualityoflife.client.coffee;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.client.renderer.item.properties.select.SelectItemModelProperties;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.Coffee;

public final class CoffeeClient {
	private CoffeeClient() {
	}

	public static void initialize() {
		PanRenderer.loadModels();
		SandModel.loadModels();
		ItemModels.ID_MAPPER.put(QualityOfLife.id("pan_sand"), SandModel.Unbaked.CODEC);
		SelectItemModelProperties.ID_MAPPER.put(QualityOfLife.id("pan_place"), PanPlace.TYPE);
		BlockEntityRenderers.register(Coffee.PAN_ENTITY, context -> new PanRenderer());
		FrenchPressRenderer.loadModels();
		BlockEntityRenderers.register(Coffee.FRENCH_PRESS_ENTITY, context -> new FrenchPressRenderer());
		ParticleProviderRegistry.getInstance().register(Coffee.STEAM, SteamParticle::provider);
		ParticleProviderRegistry.getInstance().register(Coffee.PAN_DROP, PanDropParticle::water);
		ParticleProviderRegistry.getInstance().register(Coffee.PAN_GRAIN, PanDropParticle::sand);
		ParticleProviderRegistry.getInstance().register(Coffee.PAN_RIPPLE, PanRippleParticle::provider);
		ParticleProviderRegistry.getInstance().register(Coffee.GOLD_GLINT, RiverGlintParticle::provider);
		ParticleProviderRegistry.getInstance().register(Coffee.IRON_GLINT, RiverGlintParticle::provider);
		Sifting.initialize();
		CoffeeWoodClient.initialize();
	}
}
