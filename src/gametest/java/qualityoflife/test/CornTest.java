package qualityoflife.test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import qualityoflife.QualityOfLife;
import qualityoflife.corn.Corn;

/** Corn, butter and popcorn as things: what they are made of, and what eating them does. */
public class CornTest {
	private static final BlockPos PLACE = new BlockPos(3, 1, 3);
	private static final List<String> RECIPES = List.of("corn_kernels", "butter", "unpopped_popcorn_bag", "unpopped_buttered_popcorn_bag", "buttered_popcorn_bag",
			"popcorn_bag_from_smelting", "popcorn_bag_from_smoking", "popcorn_bag_from_campfire_cooking", "buttered_popcorn_bag_from_smelting", "buttered_popcorn_bag_from_smoking", "buttered_popcorn_bag_from_campfire_cooking");

	private static RecipeHolder<?> recipe(GameTestHelper helper, String name) {
		return helper.getLevel().recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, QualityOfLife.id(name))).orElseThrow();
	}

	/** Kernels around what is in the middle. */
	private static ItemStack[] around(ItemStack middle) {
		ItemStack[] grid = new ItemStack[9];
		Arrays.setAll(grid, i -> i == 4 ? middle : new ItemStack(Corn.KERNELS));
		return grid;
	}

	private static ItemStack filled(Item bundle) {
		ItemStack stack = new ItemStack(bundle);
		stack.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(ItemStackTemplate.fromNonEmptyStack(new ItemStack(Items.DIAMOND, 3)))));
		return stack;
	}

	/** One that has been filled and emptied again. */
	private static ItemStack emptied() {
		ItemStack stack = new ItemStack(Items.BUNDLE);
		BundleContents.Mutable contents = stack.get(DataComponents.BUNDLE_CONTENTS).asMutable();
		contents.tryInsert(new ItemStack(Items.DIAMOND, 3));
		contents.removeOne();
		stack.set(DataComponents.BUNDLE_CONTENTS, contents.toImmutable());
		return stack;
	}

	private static void assertIs(GameTestHelper helper, String what, ItemStack stack, Item item, int count) {
		helper.assertTrue(stack.is(item) && stack.getCount() == count, what + " is " + stack + " and not " + count + " " + item);
	}

	/** What someone carries, by its name. */
	private static Map<Item, Integer> carried(Player player) {
		Map<Item, Integer> items = new HashMap<>();
		IntStream.range(0, player.getInventory().getContainerSize()).mapToObj(player.getInventory()::getItem).filter(stack -> !stack.isEmpty())
				.forEach(stack -> items.merge(stack.getItem(), stack.getCount(), Integer::sum));
		return items;
	}

	// Crafting

	@GameTest
	public void craftsEverything(GameTestHelper helper) {
		ItemStack butter = new ItemStack(Corn.BUTTER);
		assertIs(helper, "Corn", CoffeeTest.craft(helper, 1, 1, new ItemStack(Corn.CORN)), Corn.KERNELS, 12);
		assertIs(helper, "Milk", CoffeeTest.craft(helper, 1, 1, new ItemStack(Items.MILK_BUCKET)), Corn.BUTTER, 4);
		assertIs(helper, "A bundle in kernels", CoffeeTest.craft(helper, 3, 3, around(new ItemStack(Items.BUNDLE))), Corn.UNPOPPED_BAG, 1);
		assertIs(helper, "An emptied bundle in kernels", CoffeeTest.craft(helper, 3, 3, around(emptied())), Corn.UNPOPPED_BAG, 1);
		assertIs(helper, "An unpopped bag with butter", CoffeeTest.craft(helper, 2, 1, new ItemStack(Corn.UNPOPPED_BAG), butter), Corn.UNPOPPED_BUTTERED_BAG, 1);
		assertIs(helper, "A bag with butter", CoffeeTest.craft(helper, 1, 2, butter, new ItemStack(Corn.BAG)), Corn.BUTTERED_BAG, 1);

		for (DyeColor color : DyeColor.values()) {
			assertIs(helper, "A " + color + " bundle in kernels", CoffeeTest.craft(helper, 3, 3, around(new ItemStack(Items.DYED_BUNDLE.pick(color)))), Corn.UNPOPPED_BAG, 1);
			helper.assertTrue(CoffeeTest.craft(helper, 3, 3, around(filled(Items.DYED_BUNDLE.pick(color)))).isEmpty(), "It takes a full " + color + " bundle");
		}

		ItemStack[] grid = around(new ItemStack(Items.BUNDLE));
		grid[8] = ItemStack.EMPTY;
		helper.assertTrue(CoffeeTest.craft(helper, 3, 3, grid).isEmpty(), "7 kernels are enough");
		helper.assertTrue(CoffeeTest.craft(helper, 3, 3, around(new ItemStack(Corn.KERNELS))).isEmpty(), "It works without a bundle");
		helper.assertTrue(CoffeeTest.craft(helper, 2, 1, new ItemStack(Corn.BUTTERED_BAG), butter).isEmpty(), "More butter does something");
		helper.succeed();
	}

	/** In a table and in the crafter a bundle with something in it stays what it is. */
	@GameTest(maxTicks = 100)
	public void fullBundlesAreSafe(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		helper.assertTrue(CoffeeTest.craft(helper, 3, 3, around(filled(Items.BUNDLE))).isEmpty(), "The table takes a full bundle");
		helper.assertTrue(CrafterBlock.getPotentialResults(level, CraftingInput.of(3, 3, List.of(around(filled(Items.BUNDLE))))).isEmpty(), "The crafter takes a full bundle");
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		CraftingMenu menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, helper.absolutePos(PLACE)));
		ItemStack[] grid = around(filled(Items.BUNDLE));

		for (int i = 0; i < 9; i++) {
			menu.getInputGridSlots().get(i).set(grid[i]);
		}

		helper.assertTrue(menu.getResultSlot().getItem().isEmpty(), "The table offers " + menu.getResultSlot().getItem());
		menu.getInputGridSlots().get(4).set(new ItemStack(Items.BUNDLE));
		assertIs(helper, "With an empty one it", menu.getResultSlot().getItem(), Corn.UNPOPPED_BAG, 1);
		CoffeeTest.leave(player);

		// A crafter that gets a signal spits out what it makes, or keeps everything.
		helper.setBlock(PLACE, Blocks.CRAFTER);
		CrafterBlockEntity crafter = helper.getBlockEntity(PLACE, CrafterBlockEntity.class);

		ItemStack[] kernels = around(filled(Items.BUNDLE));

		for (int i = 0; i < 9; i++) {
			crafter.setItem(i, kernels[i]);
		}

		helper.startSequence().thenExecute(() -> helper.pulseRedstone(PLACE.above(), 4)).thenExecuteAfter(20, () -> {
			helper.assertTrue(ItemStack.isSameItemSameComponents(crafter.getItem(4), filled(Items.BUNDLE)) && crafter.getItem(0).is(Corn.KERNELS), "The crafter took the bundle with diamonds");
			helper.assertTrue(CoffeeTest.items(helper).isEmpty(), "It made " + CoffeeTest.items(helper));
			crafter.setItem(4, emptied());
			helper.pulseRedstone(PLACE.above(), 4);
		}).thenExecuteAfter(20, () -> {
			helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Corn.UNPOPPED_BAG, 1)), "With an empty bundle it made " + CoffeeTest.items(helper));
			helper.assertTrue(crafter.isEmpty(), "Something is still in it");
			CoffeeTest.clearItems(helper);
		}).thenSucceed();
	}

	/** The bucket comes back, in the own grid, in the table and in a crafter. */
	@GameTest(maxTicks = 60)
	public void butterLeavesTheBucket(GameTestHelper helper) {
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		List<AbstractCraftingMenu> menus = List.of(player.inventoryMenu, new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(PLACE))));

		for (AbstractCraftingMenu menu : menus) {
			for (ContainerInput click : List.of(ContainerInput.PICKUP, ContainerInput.QUICK_MOVE)) {
				player.getInventory().clearContent();
				menu.setCarried(ItemStack.EMPTY);
				menu.getInputGridSlots().get(1).set(new ItemStack(Items.MILK_BUCKET));
				assertIs(helper, "The result", menu.getResultSlot().getItem(), Corn.BUTTER, 4);
				menu.clicked(menu.getResultSlot().index, 0, click, player);
				assertIs(helper, "In the grid there", menu.getInputGridSlots().get(1).getItem(), Items.BUCKET, 1);
				helper.assertTrue(menu.getResultSlot().getItem().isEmpty(), "There is more butter");
				Map<Item, Integer> got = carried(player);
				got.merge(menu.getCarried().getItem(), menu.getCarried().getCount(), Integer::sum);
				helper.assertTrue(got.getOrDefault(Corn.BUTTER, 0) == 4 && !got.containsKey(Items.BUCKET), "They have " + got);
				menu.getInputGridSlots().get(1).set(ItemStack.EMPTY);
			}
		}

		menus.getFirst().setCarried(ItemStack.EMPTY);
		CoffeeTest.leave(player);
		helper.setBlock(PLACE, Blocks.CRAFTER);
		helper.getBlockEntity(PLACE, CrafterBlockEntity.class).setItem(3, new ItemStack(Items.MILK_BUCKET));
		helper.startSequence().thenExecute(() -> helper.pulseRedstone(PLACE.above(), 4)).thenExecuteAfter(20, () -> {
			Map<Item, Integer> all = new HashMap<>(CoffeeTest.items(helper));
			CrafterBlockEntity crafter = helper.getBlockEntity(PLACE, CrafterBlockEntity.class);
			crafter.getItems().stream().filter(stack -> !stack.isEmpty()).forEach(stack -> all.merge(stack.getItem(), stack.getCount(), Integer::sum));
			helper.assertTrue(all.equals(Map.of(Corn.BUTTER, 4, Items.BUCKET, 1)), "From the crafter there is " + all);
			CoffeeTest.clearItems(helper);
		}).thenSucceed();
	}

	/** The recipe book puts the right things into the grid, and leaves a full bundle where it is. */
	@GameTest
	public void recipeBookPlacesIt(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		Inventory inventory = player.getInventory();

		for (Item bundle : List.of(Items.BUNDLE, Items.DYED_BUNDLE.pick(DyeColor.LIME))) {
			for (boolean empty : new boolean[] {false, true}) {
				inventory.clearContent();
				inventory.setItem(0, filled(bundle));
				inventory.setItem(1, new ItemStack(Corn.KERNELS, 20));

				if (empty) {
					inventory.setItem(2, new ItemStack(bundle));
				}

				CraftingMenu menu = new CraftingMenu(1, inventory, ContainerLevelAccess.create(level, helper.absolutePos(PLACE)));
				RecipeBookMenu.PostPlaceAction action = menu.handlePlacement(false, false, recipe(helper, "unpopped_popcorn_bag"), level, inventory);
				helper.assertTrue((action == RecipeBookMenu.PostPlaceAction.PLACE_GHOST_RECIPE) != empty, "With " + (empty ? "an" : "no") + " empty " + bundle + ": " + action);
				helper.assertTrue(menu.getResultSlot().getItem().is(Corn.UNPOPPED_BAG) == empty, "The table offers " + menu.getResultSlot().getItem());
				helper.assertTrue(ItemStack.isSameItemSameComponents(inventory.getItem(0), filled(bundle)), "The full bundle is " + inventory.getItem(0));
			}
		}

		Map<String, List<Item>> needs = Map.of("butter", List.of(Items.MILK_BUCKET), "corn_kernels", List.of(Corn.CORN),
				"unpopped_buttered_popcorn_bag", List.of(Corn.UNPOPPED_BAG, Corn.BUTTER), "buttered_popcorn_bag", List.of(Corn.BAG, Corn.BUTTER));
		needs.forEach((name, items) -> {
			inventory.clearContent();
			items.forEach(item -> inventory.add(new ItemStack(item)));
			RecipeBookMenu.PostPlaceAction action = player.inventoryMenu.handlePlacement(false, false, recipe(helper, name), level, inventory);
			ItemStack offered = player.inventoryMenu.getResultSlot().getItem();
			helper.assertTrue(action == RecipeBookMenu.PostPlaceAction.NOTHING && !offered.isEmpty(), "For " + name + " it says " + action + " and offers " + offered);
			player.inventoryMenu.getInputGridSlots().forEach(slot -> slot.set(ItemStack.EMPTY));
		});
		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest
	public void recipesUnlock(GameTestHelper helper) {
		Map<Item, List<String>> known = Map.of(
				Corn.CORN, RECIPES.subList(0, 1),
				Items.MILK_BUCKET, RECIPES.subList(1, 2),
				Corn.KERNELS, RECIPES.subList(2, 3),
				Corn.UNPOPPED_BAG, List.of(RECIPES.get(3), RECIPES.get(5), RECIPES.get(6), RECIPES.get(7)),
				Corn.BAG, List.of(RECIPES.get(4), RECIPES.get(8), RECIPES.get(9), RECIPES.get(10)),
				Items.BUNDLE, List.of());

		known.forEach((item, recipes) -> {
			ServerPlayer player = CoffeeTest.player(helper, ItemStack.EMPTY);
			player.getInventory().setItem(3, new ItemStack(item));
			player.inventoryMenu.broadcastChanges();
			List<String> learned = RECIPES.stream().filter(name -> player.getRecipeBook().contains(ResourceKey.create(Registries.RECIPE, QualityOfLife.id(name)))).toList();
			CoffeeTest.leave(player);
			helper.assertTrue(learned.equals(recipes), "With " + item + " they know " + learned);
		});
		helper.succeed();
	}

	// Cooking

	/** In a furnace, a smoker and on a campfire, with the time and the experience that other food has. */
	@GameTest(maxTicks = 700)
	public void popsOnAnyFire(GameTestHelper helper) {
		Map<BlockPos, Block> ovens = new LinkedHashMap<>();
		ovens.put(new BlockPos(1, 1, 1), Blocks.FURNACE);
		ovens.put(new BlockPos(1, 1, 5), Blocks.SMOKER);
		BlockPos fire = new BlockPos(5, 1, 3);
		CoffeeTest.Reader player = CoffeeTest.player(helper, new ItemStack(Corn.UNPOPPED_BAG, 2));
		Map<BlockPos, Long> done = new HashMap<>();
		helper.setBlock(fire, Blocks.CAMPFIRE);
		CoffeeTest.click(helper, player, fire);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Corn.UNPOPPED_BUTTERED_BAG, 2));
		CoffeeTest.click(helper, player, fire);
		assertIs(helper, "In the hand there", player.getMainHandItem(), Corn.UNPOPPED_BUTTERED_BAG, 1);

		ovens.forEach((pos, block) -> {
			helper.setBlock(pos, block);
			AbstractFurnaceBlockEntity oven = helper.getBlockEntity(pos, AbstractFurnaceBlockEntity.class);
			oven.setItem(0, new ItemStack(Corn.UNPOPPED_BAG));
			oven.setItem(1, new ItemStack(Items.COAL));
		});

		long start = helper.getTick();
		helper.onEachTick(() -> ovens.keySet().stream().filter(pos -> !done.containsKey(pos)).forEach(pos -> {
			if (helper.getBlockEntity(pos, AbstractFurnaceBlockEntity.class).getItem(2).is(Corn.BAG)) {
				done.put(pos, helper.getTick() - start);
			}
		}));
		helper.startSequence().thenExecuteAfter(220, () -> {
			System.out.println("CORN popping took " + done);
			helper.assertTrue(Math.abs(done.getOrDefault(new BlockPos(1, 1, 1), 0L) - 200) <= 3 && Math.abs(done.getOrDefault(new BlockPos(1, 1, 5), 0L) - 100) <= 3, "It took " + done);
			ovens.keySet().forEach(pos -> {
				AbstractFurnaceBlockEntity oven = helper.getBlockEntity(pos, AbstractFurnaceBlockEntity.class);
				assertIs(helper, "In the oven there", oven.getItem(2), Corn.BAG, 1);
				oven.setItem(2, ItemStack.EMPTY);
				oven.setItem(0, new ItemStack(Corn.UNPOPPED_BUTTERED_BAG, 2));
			});
			helper.assertTrue(CoffeeTest.items(helper).isEmpty(), "The campfire is done too early");
		}).thenExecuteAfter(385, () -> {
			helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Corn.BAG, 1, Corn.BUTTERED_BAG, 1)), "On the campfire there was " + CoffeeTest.items(helper));
			assertIs(helper, "In the smoker there", helper.getBlockEntity(new BlockPos(1, 1, 5), AbstractFurnaceBlockEntity.class).getItem(2), Corn.BUTTERED_BAG, 2);
			assertIs(helper, "In the furnace there", helper.getBlockEntity(new BlockPos(1, 1, 1), AbstractFurnaceBlockEntity.class).getItem(2), Corn.BUTTERED_BAG, 1);
			CoffeeTest.leave(player);
			CoffeeTest.clearItems(helper);
		}).thenSucceed();
	}

	@GameTest
	public void cooksLikeABakedPotato(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// A smoker halves them by itself.
		Map<String, Integer> times = Map.of("smelting", 200, "smoking", 200, "campfire_cooking", 600);

		for (String bag : List.of("popcorn_bag", "buttered_popcorn_bag")) {
			times.forEach((way, ticks) -> {
				var recipe = (AbstractCookingRecipe) recipe(helper, bag + "_from_" + way).value();
				var potato = (AbstractCookingRecipe) level.recipeAccess().byKey(ResourceKey.create(Registries.RECIPE,
						Identifier.withDefaultNamespace(way.equals("smelting") ? "baked_potato" : "baked_potato_from_" + way))).orElseThrow().value();
				helper.assertTrue(recipe.cookingTime() == ticks && recipe.cookingTime() == potato.cookingTime() && recipe.experience() == potato.experience(),
						bag + " takes " + recipe.cookingTime() + " for " + recipe.experience() + ", a potato " + potato.cookingTime() + " for " + potato.experience());
			});
		}

		helper.succeed();
	}

	/** Bags go in from above, coal from the side, and out come popped ones. */
	@GameTest(maxTicks = 300)
	public void hoppersFeedTheFurnace(GameTestHelper helper) {
		BlockPos furnace = PLACE.above(2);
		helper.setBlock(PLACE, Blocks.CHEST);
		helper.setBlock(PLACE.above(), Blocks.HOPPER);
		helper.setBlock(furnace, Blocks.FURNACE);
		helper.setBlock(furnace.above(), Blocks.HOPPER);
		helper.setBlock(furnace.east(), Blocks.HOPPER.defaultBlockState().setValue(BlockStateProperties.FACING_HOPPER, Direction.WEST));
		helper.getBlockEntity(furnace.above(), HopperBlockEntity.class).setItem(0, new ItemStack(Corn.UNPOPPED_BAG));
		helper.getBlockEntity(furnace.east(), HopperBlockEntity.class).setItem(0, new ItemStack(Items.COAL));
		helper.succeedWhen(() -> assertIs(helper, "In the chest there", helper.getBlockEntity(PLACE, ChestBlockEntity.class).getItem(0), Corn.BAG, 1));
	}

	// Eating

	private static CoffeeTest.Reader hungry(GameTestHelper helper, ItemStack food) {
		CoffeeTest.Reader player = CoffeeTest.player(helper, food);
		player.getFoodData().setFoodLevel(6);
		player.getFoodData().setSaturation(0.0F);
		return player;
	}

	private static void eat(GameTestHelper helper, CoffeeTest.Reader player) {
		player.setItemInHand(InteractionHand.MAIN_HAND, player.getMainHandItem().finishUsingItem(helper.getLevel(), player));
	}

	@GameTest
	public void fillsAsMuchAsItShould(GameTestHelper helper) {
		Map<Item, List<Number>> foods = new LinkedHashMap<>();
		foods.put(Corn.CORN, List.of(2, 2.4F));
		foods.put(Corn.BUTTER, List.of(1, 0.6F));
		foods.put(Corn.BAG, List.of(4, 2.4F));
		foods.put(Corn.BUTTERED_BAG, List.of(6, 7.2F));
		int potato = new ItemStack(Items.BAKED_POTATO).get(DataComponents.FOOD).nutrition();
		helper.assertTrue(potato == 5, "A baked potato gives " + potato);

		foods.forEach((item, values) -> {
			ItemStack stack = new ItemStack(item);
			CoffeeTest.Reader player = hungry(helper, stack);
			helper.assertTrue(stack.getUseDuration(player) == new ItemStack(Items.BREAD).getUseDuration(player), item + " takes " + stack.getUseDuration(player) + " ticks");
			eat(helper, player);
			helper.assertTrue(player.getFoodData().getFoodLevel() == 6 + values.get(0).intValue(), item + " filled to " + player.getFoodData().getFoodLevel());
			helper.assertTrue(Math.abs(player.getFoodData().getSaturationLevel() - values.get(1).floatValue()) < 0.01F, item + " gave a saturation of " + player.getFoodData().getSaturationLevel());
			CoffeeTest.leave(player);
		});

		for (Item item : List.of(Corn.KERNELS, Corn.UNPOPPED_BAG, Corn.UNPOPPED_BUTTERED_BAG, Corn.STALKS_ITEM)) {
			helper.assertTrue(!new ItemStack(item).has(DataComponents.FOOD) && !new ItemStack(item).has(DataComponents.CONSUMABLE), item + " can be eaten");
		}

		for (Item item : List.of(Corn.UNPOPPED_BAG, Corn.UNPOPPED_BUTTERED_BAG, Corn.BAG, Corn.BUTTERED_BAG)) {
			helper.assertTrue(new ItemStack(item).getMaxStackSize() == 16, item + " stacks to " + new ItemStack(item).getMaxStackSize());
		}

		helper.succeed();
	}

	/** The bundle stays in the hand, goes where there is room, or falls down. */
	@GameTest
	public void givesTheBundleBack(GameTestHelper helper) {
		for (Item bag : List.of(Corn.BAG, Corn.BUTTERED_BAG)) {
			CoffeeTest.Reader player = hungry(helper, new ItemStack(bag));
			eat(helper, player);
			helper.assertTrue(carried(player).equals(Map.of(Items.BUNDLE, 1)) && player.getMainHandItem().is(Items.BUNDLE), "From one there is " + carried(player));
			helper.assertTrue(player.getMainHandItem().get(DataComponents.BUNDLE_CONTENTS).isEmpty(), "The bundle is not empty");

			player.getInventory().clearContent();
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(bag, 16));
			eat(helper, player);
			helper.assertTrue(carried(player).equals(Map.of(Items.BUNDLE, 1, bag, 15)) && player.getMainHandItem().is(bag), "From a stack there is " + carried(player));

			Collections.fill(player.getInventory().getNonEquipmentItems(), new ItemStack(Items.DIRT, 64));
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(bag, 3));
			helper.assertTrue(CoffeeTest.items(helper).isEmpty(), "Something lies there: " + CoffeeTest.items(helper));
			eat(helper, player);
			helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Items.BUNDLE, 1)) && player.getMainHandItem().getCount() == 2, "With full pockets there is " + CoffeeTest.items(helper));
			CoffeeTest.clearItems(helper);

			// From the other hand.
			player.getInventory().clearContent();
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(bag));
			player.setItemInHand(InteractionHand.OFF_HAND, player.getOffhandItem().finishUsingItem(helper.getLevel(), player));
			helper.assertTrue(player.getOffhandItem().is(Items.BUNDLE) && carried(player).equals(Map.of(Items.BUNDLE, 1)), "In the other hand there is " + player.getOffhandItem());

			// In creative mode nothing is used up, as with soup.
			player.getInventory().clearContent();
			player.setGameMode(GameType.CREATIVE);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(bag, 2));
			eat(helper, player);
			Map<Item, Integer> creative = carried(player);
			player.getInventory().clearContent();
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.MUSHROOM_STEW));
			eat(helper, player);
			System.out.println("CORN creative mode has " + creative + ", and with a stew " + carried(player));
			helper.assertTrue(creative.getOrDefault(bag, 0) == 2 && creative.containsKey(Items.BUNDLE) == carried(player).containsKey(Items.BOWL), "In creative mode there is " + creative);
			CoffeeTest.leave(player);
		}

		helper.succeed();
	}

	/** Given by a command, with a button that is really held. */
	@GameTest(maxTicks = 80)
	public void eatsForReal(GameTestHelper helper) {
		CoffeeTest.Reader player = hungry(helper, ItemStack.EMPTY);
		player.getInventory().clearContent();
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		helper.getLevel().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(LevelBasedPermissionSet.OWNER).withSuppressedOutput(), "give @s quality_of_life:buttered_popcorn_bag 2");
		helper.assertTrue(player.getMainHandItem().is(Corn.BUTTERED_BAG), "They got " + carried(player));
		player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
		helper.assertTrue(player.isUsingItem(), "They don't eat");

		for (int i = 0; i < 31; i++) {
			player.doTick();
		}

		helper.assertTrue(player.getFoodData().getFoodLevel() == 6, "It went too fast");

		for (int i = 0; i < 3; i++) {
			player.doTick();
		}

		helper.assertTrue(player.getFoodData().getFoodLevel() == 12 && carried(player).equals(Map.of(Items.BUNDLE, 1, Corn.BUTTERED_BAG, 1)), "After eating they are at " + player.getFoodData().getFoodLevel() + " with " + carried(player));
		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest
	public void rotsLikeSeedsAndCarrots(GameTestHelper helper) {
		Map<Item, Item> alike = Map.of(Corn.KERNELS, Items.WHEAT_SEEDS, Corn.STALKS_ITEM, Items.WHEAT_SEEDS, Corn.CORN, Items.CARROT);
		Map<Item, Double> rotted = new HashMap<>();
		alike.forEach((item, other) -> {
			for (Item each : List.of(item, other)) {
				int grown = 0;

				for (int i = 0; i < 400; i++) {
					helper.setBlock(PLACE, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 1));
					ComposterBlock.insertItem(null, helper.getBlockState(PLACE), helper.getLevel(), new ItemStack(each), helper.absolutePos(PLACE));
					grown += helper.getBlockState(PLACE).getValue(ComposterBlock.LEVEL) - 1;
				}

				rotted.put(each, grown / 400.0);
			}

			helper.assertTrue(Math.abs(rotted.get(item) - rotted.get(other)) < 0.15, item + " rots with " + rotted.get(item) + " and " + other + " with " + rotted.get(other));
		});
		System.out.println("CORN rots: " + rotted);

		for (Item item : List.of(Corn.BUTTER, Corn.UNPOPPED_BAG, Corn.BAG, Corn.UNPOPPED_BUTTERED_BAG, Corn.BUTTERED_BAG)) {
			helper.setBlock(PLACE, Blocks.COMPOSTER);
			ItemStack stack = new ItemStack(item, 16);
			ComposterBlock.insertItem(null, helper.getBlockState(PLACE), helper.getLevel(), stack, helper.absolutePos(PLACE));
			helper.assertTrue(stack.getCount() == 16, item + " rots");
		}

		helper.succeed();
	}
}
