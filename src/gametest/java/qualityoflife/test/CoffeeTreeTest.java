package qualityoflife.test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.boat.AbstractChestBoat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;

import qualityoflife.QualityOfLife;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.CoffeeTree;
import qualityoflife.coffee.CoffeeWood;
import qualityoflife.coffee.Roast;
import qualityoflife.test.CoffeeTest.Reader;

public class CoffeeTreeTest {
	private static final BlockPos PLACE = new BlockPos(3, 1, 3);
	private static final Item BERRIES = Coffee.BEANS.get(Roast.BERRY);

	private static boolean grow(GameTestHelper helper, int seed) {
		ServerLevel level = helper.getLevel();
		Feature tree = level.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(CoffeeTree.KEY).value();
		return tree.place(level, level.getChunkSource().getGenerator(), RandomSource.create(seed * 7919L), helper.absolutePos(PLACE));
	}

	private static List<BlockPos> room() {
		return BlockPos.betweenClosedStream(0, 1, 0, 7, 7, 7).map(BlockPos::immutable).toList();
	}

	private static List<BlockPos> find(GameTestHelper helper, Block block) {
		return room().stream().filter(pos -> helper.getBlockState(pos).is(block)).toList();
	}

	private static void clear(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		room().forEach(pos -> level.setBlock(helper.absolutePos(pos), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
	}

	@GameTest
	public void treesLookLikeTrees(GameTestHelper helper) {
		Set<Set<BlockPos>> shapes = new HashSet<>();
		Map<Integer, Integer> sizes = new TreeMap<>();
		Map<Integer, Integer> heights = new TreeMap<>();

		for (int i = 0; i < 300; i++) {
			CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);
			helper.assertTrue(grow(helper, i), "Nothing grew");
			List<BlockPos> logs = find(helper, CoffeeWood.LOG);
			List<BlockPos> leaves = find(helper, CoffeeWood.LEAVES);
			helper.assertTrue(helper.getBlockState(PLACE.below()).is(Blocks.DIRT), "It stands on grass");
			helper.assertTrue(logs.size() == 2 || logs.size() == 3, "There are " + logs.size() + " logs");

			for (int y = 0; y < logs.size(); y++) {
				helper.assertTrue(logs.contains(PLACE.above(y)), "The trunk is not straight: " + logs);
			}

			helper.assertTrue(leaves.size() >= 6 && leaves.size() <= 14, "There are " + leaves.size() + " leaves");
			helper.assertTrue(leaves.contains(PLACE.above(logs.size())), "There is no leaf on top");
			helper.assertTrue(leaves.stream().noneMatch(pos -> pos.getY() == PLACE.getY()), "The lowest log is hidden");
			Direction.Plane.HORIZONTAL.forEach(side -> helper.assertTrue(leaves.contains(PLACE.above().relative(side)), "The crown has a hole"));

			for (BlockPos pos : leaves) {
				BlockState leaf = helper.getBlockState(pos);
				int distance = Direction.stream().mapToInt(side -> LeavesBlock.getOptionalDistanceAt(helper.getBlockState(pos.relative(side))).orElse(7)).min().orElseThrow() + 1;
				helper.assertTrue(leaf.getValue(LeavesBlock.DISTANCE) == distance && distance <= 2, "A leaf counts " + leaf.getValue(LeavesBlock.DISTANCE) + " blocks to the trunk instead of " + distance);
				helper.assertTrue(!leaf.getValue(LeavesBlock.PERSISTENT), "Its leaves stay forever");
				helper.assertTrue(logs.contains(pos.below()) || Direction.stream().anyMatch(side -> leaves.contains(pos.relative(side)) || logs.contains(pos.relative(side))), "A leaf floats");
			}

			shapes.add(new HashSet<>(Stream.concat(logs.stream(), leaves.stream()).toList()));
			sizes.merge(leaves.size(), 1, Integer::sum);
			heights.merge(logs.size() + 1, 1, Integer::sum);
			clear(helper);
		}

		System.out.println("COFFEE 300 trees have " + shapes.size() + " shapes, as many leaves as " + sizes + ", and are as tall as " + heights);
		helper.assertTrue(shapes.size() > 110, "There are only " + shapes.size() + " shapes");
		helper.succeed();
	}

	@GameTest
	public void treesNeedRoom(GameTestHelper helper) {
		for (Block obstacle : List.of(Blocks.STONE, Blocks.WATER, Blocks.COBBLESTONE_WALL)) {
			CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);
			helper.setBlock(PLACE.above().east(), obstacle);
			BlockState before = helper.getBlockState(PLACE.above().east());

			for (int i = 0; i < 20; i++) {
				helper.assertTrue(!grow(helper, i) && find(helper, CoffeeWood.LOG).isEmpty(), "It grew into " + obstacle);
			}

			helper.assertTrue(helper.getBlockState(PLACE.above().east()) == before, "It changed " + obstacle);
			clear(helper);
		}

		// Under a low roof there is only room for a small one.
		for (int i = 0; i < 20; i++) {
			CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);
			BlockPos.betweenClosed(0, 4, 0, 7, 4, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.STONE));
			helper.assertTrue(grow(helper, i) && find(helper, CoffeeWood.LOG).size() == 2, "No small one grew");
			clear(helper);
		}

		// Other trees are no hindrance. They keep what they have, and only the trunk takes the room of leaves.
		for (Block neighbor : List.of(Blocks.OAK_LEAVES, Blocks.OAK_LOG, CoffeeWood.LEAVES, CoffeeWood.LOG)) {
			for (int i = 0; i < 20; i++) {
				CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);
				helper.setBlock(PLACE.above().east(), neighbor);
				BlockState before = helper.getBlockState(PLACE.above().east());
				helper.setBlock(PLACE.above(), Blocks.OAK_LEAVES);
				helper.assertTrue(grow(helper, i), neighbor + " stopped it");
				helper.assertTrue(helper.getBlockState(PLACE.above().east()).is(before.getBlock()), "It took the room of " + neighbor);
				helper.assertBlockPresent(CoffeeWood.LOG, PLACE.above());
				clear(helper);
			}
		}

		// What a tree of the game grows through is no hindrance, and no half of a tall plant is left over.
		for (int i = 0; i < 20; i++) {
			CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);
			helper.setBlock(PLACE, Blocks.SHORT_GRASS);
			DoublePlantBlock.placeAt(helper.getLevel(), Blocks.TALL_GRASS.defaultBlockState(), helper.absolutePos(PLACE.above().east()), Block.UPDATE_CLIENTS);
			DoublePlantBlock.placeAt(helper.getLevel(), Blocks.TALL_GRASS.defaultBlockState(), helper.absolutePos(PLACE.west()), Block.UPDATE_CLIENTS);
			helper.assertTrue(grow(helper, i), "Grass stopped it");
			helper.assertTrue(find(helper, Blocks.TALL_GRASS).isEmpty(), "Half of the grass is left");
			clear(helper);
		}

		helper.succeed();
	}

	/** Planted as close together as possible, and with one free block between them. */
	@GameTest(padding = 12)
	public void wholeFieldsGrow(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();

		for (int distance : new int[] {1, 2}) {
			List<BlockPos> field = BlockPos.betweenClosedStream(0, 0, 0, 5, 0, 5).map(pos -> PLACE.offset((pos.getX() - 2) * distance, 0, (pos.getZ() - 2) * distance)).toList();
			BlockPos.betweenClosed(PLACE.offset(-7, -1, -7), PLACE.offset(9, -1, 9)).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.GRASS_BLOCK));
			field.forEach(pos -> helper.setBlock(pos, CoffeeWood.SAPLING));

			for (int i = 0; i < 100; i++) {
				for (BlockPos pos : field) {
					BlockState state = helper.getBlockState(pos);

					if (state.getBlock() instanceof SaplingBlock sapling) {
						sapling.advanceTree(level, helper.absolutePos(pos), state, level.getRandom());
					}
				}
			}

			long grown = field.stream().filter(pos -> helper.getBlockState(pos).is(CoffeeWood.LOG) && helper.getBlockState(pos.above()).is(CoffeeWood.LOG)).count();
			List<BlockPos> leaves = BlockPos.betweenClosedStream(PLACE.offset(-7, 0, -7), PLACE.offset(9, 5, 9)).map(BlockPos::immutable).filter(pos -> helper.getBlockState(pos).is(CoffeeWood.LEAVES)).toList();
			System.out.println("COFFEE " + grown + " of " + field.size() + " saplings at a distance of " + distance + " have grown, with " + leaves.size() + " leaves");
			helper.assertTrue(grown == field.size(), "Only " + grown + " of " + field.size() + " saplings have grown at a distance of " + distance);
			BlockPos.betweenClosed(PLACE.offset(-7, -1, -7), PLACE.offset(9, 5, 9)).forEach(pos -> level.setBlock(helper.absolutePos(pos), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
		}

		helper.succeed();
	}

	/** Gives bone meal until it has grown. Returns how much that took. */
	private static int fertilize(GameTestHelper helper, Reader player) {
		for (int i = 0; i < 100; i++) {
			if (!helper.getBlockState(PLACE).is(CoffeeWood.SAPLING)) {
				return i;
			}

			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BONE_MEAL));
			CoffeeTest.click(helper, player, PLACE);
		}

		return 100;
	}

	@GameTest
	public void saplingsGrowWithBoneMeal(GameTestHelper helper) {
		Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		int used = 0;

		for (int i = 0; i < 20; i++) {
			for (Block block : List.of(Blocks.GRASS_BLOCK, Blocks.PODZOL)) {
				CoffeeTest.ground(helper, block);
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(CoffeeWood.SAPLING));
				CoffeeTest.click(helper, player, PLACE.below());
				helper.assertBlockPresent(CoffeeWood.SAPLING, PLACE);
				used += fertilize(helper, player);
				helper.assertBlockPresent(CoffeeWood.LOG, PLACE);
				helper.assertTrue(find(helper, CoffeeWood.LEAVES).size() >= 6, "It has too few leaves");
				clear(helper);
			}
		}

		System.out.println("COFFEE a sapling needs " + used / 40.0 + " bone meal");

		// Without room it stays what it is.
		CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);
		helper.setBlock(PLACE, CoffeeWood.SAPLING);
		helper.setBlock(PLACE.above(2), Blocks.STONE);
		helper.assertTrue(fertilize(helper, player) == 100, "It grew into a stone");
		helper.assertBlockPresent(CoffeeWood.SAPLING, PLACE);
		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest(maxTicks = 1200, environment = QualityOfLifeTests.DAY)
	public void saplingsGrowByThemselves(GameTestHelper helper) {
		CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);
		helper.setBlock(PLACE, CoffeeWood.SAPLING);
		helper.setBlock(PLACE.offset(2, 0, 2), Blocks.GLOWSTONE);
		helper.startSequence().thenWaitUntil(() -> {
			int light = helper.getLevel().getMaxLocalRawBrightness(helper.absolutePos(PLACE.above()));
			helper.assertTrue(light >= 9, "The light is only " + light);
			System.out.println("REPEAT light " + light + " on tick " + helper.getTick() + ", of blocks " + helper.getLevel().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, helper.absolutePos(PLACE.above())) + ", at " + helper.getLevel().getDefaultClockTime());
		}).thenExecute(() -> {
			for (int i = 0; i < 600 && helper.getBlockState(PLACE).is(CoffeeWood.SAPLING); i++) {
				helper.randomTick(PLACE);
			}

			helper.assertBlockPresent(CoffeeWood.LOG, PLACE);
		}).thenSucceed();
	}

	@GameTest
	public void saplingsFitIntoPots(GameTestHelper helper) {
		Reader player = CoffeeTest.player(helper, new ItemStack(CoffeeWood.SAPLING));
		CoffeeTest.ground(helper, Blocks.STONE);
		CoffeeTest.click(helper, player, PLACE.below());
		helper.assertBlockPresent(Blocks.AIR, PLACE);
		helper.setBlock(PLACE, Blocks.FLOWER_POT);
		CoffeeTest.click(helper, player, PLACE);
		helper.assertBlockPresent(CoffeeWood.POTTED_SAPLING, PLACE);
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		CoffeeTest.click(helper, player, PLACE);
		helper.assertBlockPresent(Blocks.FLOWER_POT, PLACE);
		CoffeeTest.leave(player);
		helper.succeed();
	}

	private static ItemStack enchanted(GameTestHelper helper, Item item, ResourceKey<Enchantment> enchantment, int level) {
		ItemStack stack = new ItemStack(item);
		stack.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), level);
		return stack;
	}

	private static List<ItemStack> drops(GameTestHelper helper, ItemStack tool) {
		return Block.getDrops(CoffeeWood.LEAVES.defaultBlockState(), helper.getLevel(), helper.absolutePos(PLACE), null, null, tool);
	}

	@GameTest
	public void leavesDropBerriesOrThemselves(GameTestHelper helper) {
		int tries = 4000;
		Map<String, Double> averages = new TreeMap<>();

		for (ItemStack tool : List.of(ItemStack.EMPTY, enchanted(helper, Items.IRON_HOE, Enchantments.FORTUNE, 3))) {
			int berries = 0;
			int two = 0;
			int saplings = 0;
			int sticks = 0;

			for (int i = 0; i < tries; i++) {
				List<ItemStack> drops = drops(helper, tool);
				int count = drops.stream().filter(stack -> stack.is(BERRIES)).mapToInt(ItemStack::getCount).sum();
				helper.assertTrue(count >= 1 && (count <= 2 || !tool.isEmpty() && count <= 5), tool + " gave " + drops);
				berries += count;
				two += count == 2 ? 1 : 0;
				saplings += drops.stream().filter(stack -> stack.is(CoffeeWood.SAPLING.asItem())).mapToInt(ItemStack::getCount).sum();
				sticks += drops.stream().filter(stack -> stack.is(Items.STICK)).mapToInt(ItemStack::getCount).sum();
				helper.assertTrue(drops.stream().noneMatch(stack -> stack.is(CoffeeWood.LEAVES.asItem())), tool + " gave the whole leaves");
			}

			String name = tool.isEmpty() ? "by hand " : "with Fortune III ";
			averages.put(name + "berries", berries / (double) tries);
			averages.put(name + "two of them", two / (double) tries);
			averages.put(name + "saplings", saplings / (double) tries);
			averages.put(name + "sticks", sticks / (double) tries);
		}

		System.out.println("COFFEE leaves drop " + averages);
		helper.assertTrue(Math.abs(averages.get("by hand two of them") - 1.0 / 3.0) < 0.04, "Two berries are too rare or too common: " + averages);
		helper.assertTrue(Math.abs(averages.get("by hand saplings") - 0.2) < 0.03, "Saplings are too rare or too common: " + averages);
		helper.assertTrue(averages.get("by hand sticks") > 0.01, "There are no sticks: " + averages);
		helper.assertTrue(averages.get("with Fortune III berries") > averages.get("by hand berries") + 0.5, "Fortune is no use: " + averages);

		for (ItemStack tool : List.of(new ItemStack(Items.SHEARS), enchanted(helper, Items.IRON_HOE, Enchantments.SILK_TOUCH, 1))) {
			List<ItemStack> drops = drops(helper, tool);
			helper.assertTrue(drops.size() == 1 && drops.getFirst().is(CoffeeWood.LEAVES.asItem()) && drops.getFirst().getCount() == 1, tool + " gave " + drops);
		}

		BlockState leaves = CoffeeWood.LEAVES.defaultBlockState();

		for (Item tool : List.of(Items.SHEARS, Items.IRON_HOE)) {
			helper.assertTrue(new ItemStack(tool).getDestroySpeed(leaves) == new ItemStack(tool).getDestroySpeed(Blocks.OAK_LEAVES.defaultBlockState()), tool + " is not as fast as with other leaves");
		}

		helper.succeed();
	}

	/** The leaves don't get new berries, so every harvest needs a new tree. */
	@GameTest
	public void treesGiveBackTheirSaplings(GameTestHelper helper) {
		int trees = 400;
		int saplings = 0;
		int without = 0;

		for (int i = 0; i < trees; i++) {
			CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);
			helper.assertTrue(grow(helper, i), "Nothing grew");
			int found = find(helper, CoffeeWood.LEAVES).stream().flatMap(pos -> drops(helper, ItemStack.EMPTY).stream()).filter(stack -> stack.is(CoffeeWood.SAPLING.asItem())).mapToInt(ItemStack::getCount).sum();
			saplings += found;
			without += found == 0 ? 1 : 0;
			clear(helper);
		}

		System.out.println("COFFEE a tree gives back " + saplings / (double) trees + " saplings, and " + without + " of " + trees + " trees give none");
		helper.assertTrue(saplings > trees * 1.5 && saplings < trees * 3, trees + " trees gave " + saplings + " saplings");
		helper.assertTrue(without < trees / 5, without + " of " + trees + " trees gave no sapling");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void leavesDecayWithoutTheirTrunk(GameTestHelper helper) {
		CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);
		helper.assertTrue(grow(helper, 5), "Nothing grew");
		List<BlockPos> leaves = find(helper, CoffeeWood.LEAVES);
		leaves.forEach(helper::randomTick);
		helper.assertTrue(find(helper, CoffeeWood.LEAVES).size() == leaves.size(), "Leaves beside their trunk decay");
		BlockPos placed = new BlockPos(7, 1, 7);
		helper.setBlock(placed, CoffeeWood.LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
		find(helper, CoffeeWood.LOG).forEach(log -> helper.setBlock(log, Blocks.AIR));
		helper.runAfterDelay(40, () -> {
			leaves.forEach(helper::randomTick);
			helper.randomTick(placed);
			helper.assertTrue(find(helper, CoffeeWood.LEAVES).equals(List.of(placed)), "These are left: " + find(helper, CoffeeWood.LEAVES));
			int berries = CoffeeTest.items(helper).getOrDefault(BERRIES, 0);
			helper.assertTrue(berries >= leaves.size() && berries <= leaves.size() * 2, leaves.size() + " leaves left " + berries + " berries");
			helper.succeed();
		});
	}

	@GameTest
	public void playersPlaceLeavesThatStay(GameTestHelper helper) {
		Reader player = CoffeeTest.player(helper, new ItemStack(CoffeeWood.LEAVES));
		CoffeeTest.ground(helper, Blocks.STONE);
		CoffeeTest.click(helper, player, PLACE.below());
		helper.assertBlockProperty(PLACE, LeavesBlock.PERSISTENT, true);
		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest
	public void axesStripIt(GameTestHelper helper) {
		Reader player = CoffeeTest.player(helper, new ItemStack(Items.IRON_AXE));
		CoffeeTest.ground(helper, Blocks.STONE);

		for (Map.Entry<Block, Block> entry : Map.of(CoffeeWood.LOG, CoffeeWood.STRIPPED_LOG, CoffeeWood.WOOD, CoffeeWood.STRIPPED_WOOD).entrySet()) {
			for (Direction.Axis axis : Direction.Axis.values()) {
				helper.setBlock(PLACE, entry.getKey().defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis));
				CoffeeTest.click(helper, player, PLACE);
				helper.assertTrue(helper.getBlockState(PLACE) == entry.getValue().defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis), entry.getKey() + " became " + helper.getBlockState(PLACE));
			}
		}

		helper.assertTrue(player.getMainHandItem().getDamageValue() == 6, "The axe lost " + player.getMainHandItem().getDamageValue());
		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** In every recipe that takes more woods than poplar. */
	@GameTest
	public void recipesTakeItLikeOtherWoods(GameTestHelper helper) {
		List<Item> poplar = BuiltInRegistries.ITEM.stream().filter(item -> BuiltInRegistries.ITEM.getKey(item).getPath().contains("poplar") && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(Identifier.DEFAULT_NAMESPACE)).toList();
		List<String> missing = new ArrayList<>();
		int checked = 0;

		for (RecipeHolder<?> recipe : helper.getLevel().recipeAccess().getRecipes()) {
			for (Ingredient ingredient : recipe.value().placementInfo().ingredients()) {
				for (Item item : poplar) {
					if (ingredient.test(new ItemStack(item)) && ingredient.test(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(BuiltInRegistries.ITEM.getKey(item).getPath().replaceAll("(red|orange|yellow)_", "").replace("poplar", "oak")))))) {
						Item coffee = BuiltInRegistries.ITEM.getValue(QualityOfLife.id(BuiltInRegistries.ITEM.getKey(item).getPath().replaceAll("(red|orange|yellow)_", "").replace("poplar", "coffee")));
						checked++;

						if (!ingredient.test(new ItemStack(coffee))) {
							missing.add(coffee + " in " + recipe.id().identifier());
						}
					}
				}
			}
		}

		System.out.println("COFFEE wood fits " + checked + " times into recipes for any wood");
		helper.assertTrue(checked > 20 && missing.isEmpty(), checked + " checked, and these do not take it: " + missing);

		for (Block log : List.of(CoffeeWood.LOG, CoffeeWood.STRIPPED_WOOD)) {
			RecipeHolder<? extends AbstractCookingRecipe> charcoal = helper.getLevel().recipeAccess().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(new ItemStack(log)), helper.getLevel()).orElseThrow();
			helper.assertTrue(charcoal.value().assemble(new SingleRecipeInput(new ItemStack(log))).is(Items.CHARCOAL), log + " does not become charcoal");
		}

		helper.succeed();
	}

	@GameTest
	public void boatsAreBoats(GameTestHelper helper) {
		for (Map.Entry<EntityType<? extends AbstractBoat>, Item> entry : Map.<EntityType<? extends AbstractBoat>, Item>of(CoffeeWood.BOAT, CoffeeWood.BOAT_ITEM, CoffeeWood.CHEST_BOAT, CoffeeWood.CHEST_BOAT_ITEM).entrySet()) {
			AbstractBoat boat = helper.spawn(entry.getKey(), PLACE);
			EntityType<?> poplar = entry.getValue() == CoffeeWood.BOAT_ITEM ? EntityTypes.POPLAR_BOAT : EntityTypes.POPLAR_CHEST_BOAT;
			helper.assertTrue(boat.getPickResult().is(entry.getValue()), "It is a " + boat.getPickResult());
			EntityDimensions size = boat.getType().getDimensions();
			EntityDimensions expected = poplar.getDimensions();
			helper.assertTrue(size.width() == expected.width() && size.height() == expected.height() && size.eyeHeight() == expected.eyeHeight(), size + " is not as big as others with " + expected);
			helper.assertTrue(boat.getType().clientTrackingRange() == poplar.clientTrackingRange() && boat.getType().updateInterval() == poplar.updateInterval(), "It is seen from " + boat.getType().clientTrackingRange() + " chunks");

			if (boat instanceof AbstractChestBoat chest) {
				chest.setItem(3, new ItemStack(BERRIES, 5));
			}

			boat.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 100.0F);
			helper.assertTrue(boat.isRemoved(), "It does not break");
			helper.assertTrue(CoffeeTest.items(helper).getOrDefault(entry.getValue(), 0) == 1, "It left " + CoffeeTest.items(helper));
			helper.assertTrue(entry.getValue() == CoffeeWood.BOAT_ITEM || CoffeeTest.items(helper).getOrDefault(BERRIES, 0) == 5, "What was in it is gone: " + CoffeeTest.items(helper));
			CoffeeTest.clearItems(helper);
		}

		helper.succeed();
	}
}
