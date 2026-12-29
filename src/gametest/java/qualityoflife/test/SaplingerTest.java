package qualityoflife.test;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LeavesBlock;

import qualityoflife.sapling.GrowingPlant;
import qualityoflife.sapling.SaplingerType;

public class SaplingerTest {
	/** Many drawings of each plant high up in the air, where nothing is in the way. */
	@GameTest
	public void plantsHaveTheRightSize(GameTestHelper helper) {
		BlockPos base = helper.absolutePos(BlockPos.ZERO).atY(240);

		for (SaplingerType type : SaplingerType.values()) {
			for (int i = 0; i < 40; i++) {
				List<GrowingPlant.Growth> plan = type.plan(helper.getLevel(), base);
				helper.assertTrue(plan != null, type + " does not fit into the open air");
				helper.assertTrue(plan.stream().anyMatch(growth -> growth.pos().equals(base) && SaplingerType.isTrunk(growth.after())), type + " has no trunk where it was planted");
				int top = 0;

				for (GrowingPlant.Growth growth : plan) {
					BlockPos pos = growth.pos().subtract(base);
					top = Math.max(top, pos.getY() + 1);
					helper.assertTrue(Math.abs(pos.getX()) <= 14 && Math.abs(pos.getZ()) <= 14 && pos.getY() >= -5, type + " reaches " + pos);
					helper.assertTrue(growth.after().getValueOrElse(LeavesBlock.DISTANCE, 1) < LeavesBlock.DECAY_DISTANCE, type + " has leaves that decay");
				}

				helper.assertTrue(top >= 11 && top <= 44, type + " is " + top + " blocks high");
				helper.assertTrue(plan.stream().map(GrowingPlant.Growth::pos).distinct().count() == plan.size(), type + " changes a block twice");
			}
		}

		helper.succeed();
	}

	@GameTest
	public void everySaplingerHasAHome(GameTestHelper helper) {
		var registries = helper.getLevel().registryAccess();

		for (SaplingerType type : SaplingerType.values()) {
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
