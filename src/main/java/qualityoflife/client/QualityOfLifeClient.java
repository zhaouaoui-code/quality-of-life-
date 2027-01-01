package qualityoflife.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.world.item.ItemStack;

import qualityoflife.client.apple.SilverHungerBar;
import qualityoflife.client.coffee.CoffeeClient;
import qualityoflife.client.katana.BloodDropParticle;
import qualityoflife.client.katana.DashCutParticle;
import qualityoflife.client.katana.DashKey;
import qualityoflife.client.katana.DashPose;
import qualityoflife.client.katana.GuardKey;
import qualityoflife.client.katana.GuardPose;
import qualityoflife.client.katana.KatanaClicks;
import qualityoflife.client.katana.SparkParticle;
import qualityoflife.client.katana.StreakParticle;
import qualityoflife.client.katana.WaterJumper;
import qualityoflife.client.lightning.LightningClient;
import qualityoflife.client.shroom.ShroomClient;
import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.ThrownGasBomb;
import qualityoflife.elemental.Elementals;
import qualityoflife.elemental.GrazeBall;
import qualityoflife.gremlin.Gremlins;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.mushroom.SporeBall;
import qualityoflife.obsidian.Obsidian;
import qualityoflife.sapling.Saplingers;
import qualityoflife.shulker.ShulkerBullets;

public final class QualityOfLifeClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ModelLayerRegistry.registerModelLayer(MushlingModel.LAYER, MushlingModel::createLayer);
		Mushrooms.MUSHLINGS.values().forEach(type ->
				EntityRenderers.register(type, MushlingRenderer::new));
		EntityRenderers.register(Dynamite.THROWN_DYNAMITE, ThrownDynamiteRenderer::new);
		EntityRenderers.register(Dynamite.THROWN_GAS_BOMB, context -> new BallRenderer<>(context, ThrownGasBomb::getItem));
		GasClouds.initialize();
		EntityRenderers.register(Obsidian.THROWN_SHURIKEN, ObsidianShurikenRenderer::new);
		Gremlins.TYPES.forEach((type, entity) -> {
			ModelLayerRegistry.registerModelLayer(GremlinModel.layer(type), () -> GremlinModel.createLayer(type));
			EntityRenderers.register(entity, context -> new GremlinRenderer(context, type));
		});
		Gremlins.JOCKS.forEach((type, entity) -> {
			ModelLayerRegistry.registerModelLayer(JockModel.layer(type), () -> JockModel.createLayer(type));
			EntityRenderers.register(entity, context -> new JockRenderer(context, type));
		});
		Saplingers.TYPES.forEach((type, entity) -> {
			ModelLayerRegistry.registerModelLayer(SaplingerModel.layer(type), () -> SaplingerModel.createLayer(type));
			EntityRenderers.register(entity, context -> new SaplingerRenderer(context, type));
		});
		EntityRenderers.register(Mushrooms.SPORE_BALL, context -> new BallRenderer<>(context, SporeBall::getItem));
		ModelLayerRegistry.registerModelLayer(GrazeModel.LAYER, GrazeModel::createLayer);
		EntityRenderers.register(Elementals.GRAZE, GrazeRenderer::new);
		ModelLayerRegistry.registerModelLayer(WaveModel.LAYER, WaveModel::createLayer);
		EntityRenderers.register(Elementals.WAVE, WaveRenderer::new);
		EntityRenderers.register(Elementals.THROWN_GRAZE_BALL, context -> new BallRenderer<>(context, GrazeBall::getItem));
		EntityRenderers.register(Elementals.THROWN_WAVE_BALL, context -> new BallRenderer<>(context, ball -> new ItemStack(Elementals.WAVE_BALL), 15));
		EntityRenderers.register(Elementals.WAVE_SPLASH, WaveSplashRenderer::new);
		EntityRenderers.register(Elementals.EARTHQUAKE, EarthquakeRenderer::new);
		EntityRenderers.register(ShulkerBullets.THROWN_BULLET, ThrownShulkerBulletRenderer::new);
		CoffeeClient.initialize();
		LightningClient.initialize();
		ShroomClient.initialize();
		WaterJumper.initialize();
		KatanaClicks.initialize();
		SparkParticle.initialize();
		GuardKey.initialize();
		GuardPose.initialize();
		DashKey.initialize();
		DashPose.initialize();
		DashCutParticle.initialize();
		StreakParticle.initialize();
		BloodDropParticle.initialize();
		SilverHungerBar.initialize();
	}
}
