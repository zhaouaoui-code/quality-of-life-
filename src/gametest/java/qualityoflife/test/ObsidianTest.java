package qualityoflife.test;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import qualityoflife.obsidian.ChippedObsidianBlock;
import qualityoflife.obsidian.Obsidian;

public class ObsidianTest {
	private static ItemStack craft(GameTestHelper helper, CraftingInput input) {
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	@GameTest
	public void craftsChipperAndShuriken(GameTestHelper helper) {
		ItemStack iron = new ItemStack(Items.IRON_INGOT);
		ItemStack rod = new ItemStack(Items.BLAZE_ROD);
		ItemStack chip = new ItemStack(Obsidian.CHIP);
		helper.assertTrue(craft(helper, CraftingInput.of(1, 2, List.of(iron, rod))).is(Obsidian.CHIPPER), "Iron over a blaze rod");
		helper.assertFalse(craft(helper, CraftingInput.of(1, 2, List.of(rod, iron))).is(Obsidian.CHIPPER), "Upside down");
		ItemStack shuriken = craft(helper, CraftingInput.of(3, 1, List.of(chip, chip, chip)));
		helper.assertTrue(shuriken.is(Obsidian.SHURIKEN) && shuriken.getCount() == 1, "Three chips");
		helper.assertTrue(craft(helper, CraftingInput.of(2, 2, List.of(chip, chip, chip, ItemStack.EMPTY))).is(Obsidian.SHURIKEN), "Three chips in the inventory");
		helper.assertTrue(craft(helper, CraftingInput.of(2, 1, List.of(chip, chip))).isEmpty(), "Two chips");
		helper.succeed();
	}

	/** Every length from 9 to 12 chips comes up about equally often. */
	@GameTest
	public void obsidianLastsNineToTwelveChips(GameTestHelper helper) {
		RandomSource random = RandomSource.create(1);
		int[] counts = new int[20];

		for (int i = 0; i < 4000; i++) {
			BlockState state = Blocks.OBSIDIAN.defaultBlockState();
			int chips = 0;

			while (!state.isAir()) {
				state = ChippedObsidianBlock.afterChip(state, random);
				chips++;
			}

			counts[chips]++;
		}

		int total = 0;

		for (int chips = 9; chips <= 12; chips++) {
			helper.assertTrue(counts[chips] > 850 && counts[chips] < 1150, chips + " chips came up " + counts[chips] + " times");
			total += counts[chips];
		}

		helper.assertTrue(total == 4000, "Only 9 to 12 chips");
		helper.succeed();
	}

	/** Mining a chipped block never gives more than chipping it would have. */
	@GameTest
	public void miningGivesTheRest(GameTestHelper helper) {
		for (int chips = 1; chips <= 11; chips++) {
			BlockState state = Obsidian.CHIPPED_OBSIDIAN.defaultBlockState().setValue(ChippedObsidianBlock.CHIPS, chips);
			int count = Block.getDrops(state, helper.getLevel(), helper.absolutePos(BlockPos.ZERO), null).stream()
					.filter(stack -> stack.is(Obsidian.CHIP)).mapToInt(ItemStack::getCount).sum();
			helper.assertTrue(count == Math.max(0, 9 - chips), count + " chips after " + chips);
			helper.assertTrue(state.requiresCorrectToolForDrops() && new ItemStack(Items.DIAMOND_PICKAXE).isCorrectToolForDrops(state)
					&& !new ItemStack(Items.IRON_PICKAXE).isCorrectToolForDrops(state), "Needs a diamond pickaxe");
			helper.assertFalse(state.getCollisionShape(helper.getLevel(), BlockPos.ZERO).isEmpty(), "Nothing left after " + chips);
		}

		helper.succeed();
	}
}
