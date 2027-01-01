package qualityoflife.client.coffee;

import java.util.List;

import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.object.boat.BoatModel;
import net.minecraft.client.renderer.entity.BoatRenderer;
import net.minecraft.client.renderer.entity.EntityRenderers;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.CoffeeWood;

final class CoffeeWoodClient {
	/** The renderer takes the picture of a boat from the name of its layer. */
	private static final ModelLayerLocation BOAT = new ModelLayerLocation(QualityOfLife.id("boat/coffee"), "main");
	private static final ModelLayerLocation CHEST_BOAT = new ModelLayerLocation(QualityOfLife.id("chest_boat/coffee"), "main");
	private static final int FALLING_LEAF = 0xFF3F7D2C;

	private CoffeeWoodClient() {
	}

	static void initialize() {
		ModelLayerRegistry.registerModelLayer(BOAT, BoatModel::createBoatModel);
		ModelLayerRegistry.registerModelLayer(CHEST_BOAT, BoatModel::createChestBoatModel);
		EntityRenderers.register(CoffeeWood.BOAT, context -> new BoatRenderer(context, BOAT));
		EntityRenderers.register(CoffeeWood.CHEST_BOAT, context -> new BoatRenderer(context, CHEST_BOAT));
		// The model has its colors already. Only the leaves that fall from it need one.
		BlockColorRegistry.register(List.of(BlockTintSources.constant(FALLING_LEAF)), CoffeeWood.LEAVES);
	}
}
