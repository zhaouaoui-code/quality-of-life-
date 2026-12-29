package qualityoflife.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import qualityoflife.sapling.SaplingerType;

public class SaplingerTest {
	@GameTest
	public void everySaplingerHasAPlantAndAHome(GameTestHelper helper) {
		var registries = helper.getLevel().registryAccess();

		for (SaplingerType type : SaplingerType.values()) {
			helper.assertTrue(type == SaplingerType.CHORUS || registries.lookupOrThrow(Registries.FEATURE).get(type.feature()).isPresent(), type + " has no plant");
			helper.assertTrue(registries.lookupOrThrow(Registries.BIOME).get(type.biomes).map(biomes -> biomes.size() > 0).orElse(false), type + " has no biome");
		}

		helper.succeed();
	}

	@GameTest
	public void saplingersLikeTheRightFood(GameTestHelper helper) {
		ItemStack apple = new ItemStack(Items.APPLE);
		ItemStack carrot = new ItemStack(Items.CARROT);
		ItemStack fungus = new ItemStack(Items.WARPED_FUNGUS);
		ItemStack chorus = new ItemStack(Items.CHORUS_FRUIT);
		helper.assertTrue(SaplingerType.OAK.likes(carrot) && !SaplingerType.OAK.likes(apple) && !SaplingerType.OAK.likes(fungus) && !SaplingerType.OAK.likes(chorus), "Oak");
		helper.assertTrue(SaplingerType.CRIMSON.likes(fungus) && SaplingerType.WARPED.likes(fungus) && !SaplingerType.WARPED.likes(carrot), "Nether");
		helper.assertTrue(SaplingerType.CHORUS.likes(chorus) && !SaplingerType.CHORUS.likes(carrot), "Chorus");
		helper.succeed();
	}
}
