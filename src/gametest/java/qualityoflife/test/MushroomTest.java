package qualityoflife.test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushling;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.mushroom.SlowingRootsBlock;
import qualityoflife.mushroom.SporeEffects;
import qualityoflife.sapling.GrowingPlant;

public class MushroomTest {
	private static final BlockPos CENTER = new BlockPos(3, 1, 3);

	/** One spore from an older world is enough for a ball now, and nothing else can be crafted into one. */
	@GameTest
	public void oldSporesBecomeBalls(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ContextMap context = SlotDisplayContext.fromLevel(level);
		List<Identifier> recipes = level.getServer().getRecipeManager().getRecipes().stream()
				.filter(recipe -> recipe.value().display().stream().anyMatch(display -> Mushrooms.SPORE_BALLS.containsValue(display.result().resolveForFirstStack(context).getItem())))
				.map(recipe -> recipe.id().identifier()).sorted().toList();
		helper.assertTrue(recipes.equals(Stream.of(MushroomType.values()).map(type -> QualityOfLife.id(type.id() + "_spore_ball")).sorted().toList()), "Balls come from " + recipes);

		for (MushroomType type : MushroomType.values()) {
			Item spores = Mushrooms.SPORES.get(type);
			Item ball = Mushrooms.SPORE_BALLS.get(type);
			ItemStack result = craft(helper, new ItemStack(spores));
			helper.assertTrue(result.is(ball) && result.getCount() == 1, "One of the " + type + " spores becomes " + result);

			for (Item other : List.of(Items.COPPER_INGOT, Items.GUNPOWDER, Items.APPLE, spores)) {
				result = craft(helper, new ItemStack(spores), new ItemStack(other));
				helper.assertTrue(result.isEmpty(), type + " spores and " + other + " become " + result);
			}

			// A whole stack, with a real player at the small grid of the inventory.
			CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
			player.inventoryMenu.getSlot(InventoryMenu.CRAFT_SLOT_START).set(new ItemStack(spores, 64));
			player.inventoryMenu.clicked(InventoryMenu.RESULT_SLOT, 0, ContainerInput.QUICK_MOVE, player);
			helper.assertTrue(player.getInventory().countItem(ball) == 64 && player.inventoryMenu.getCraftSlots().isEmpty(), "64 spores became " + player.getInventory().countItem(ball) + " balls");
			CoffeeTest.leave(player);
		}

		helper.succeed();
	}

	/** Only whoever still has spores finds them in the recipe book, and nothing announces it. */
	@GameTest
	public void onlyOldSporesAreInTheRecipeBook(GameTestHelper helper) {
		for (MushroomType type : MushroomType.values()) {
			for (Item item : List.of(Mushrooms.SPORE_BALLS.get(type), Mushrooms.CAPS.get(type), Mushrooms.TISSUE, type.block.asItem(), Items.APPLE, Items.GUNPOWDER, Items.COPPER_INGOT, Mushrooms.SPORES.get(type))) {
				CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
				player.getInventory().setItem(3, new ItemStack(item));
				player.inventoryMenu.broadcastChanges();
				List<MushroomType> known = Stream.of(MushroomType.values()).filter(other -> player.getRecipeBook().contains(ballRecipe(other))).toList();
				CoffeeTest.leave(player);
				helper.assertTrue(known.equals(item == Mushrooms.SPORES.get(type) ? List.of(type) : List.of()), "With " + item + " they know the balls " + known);
			}

			helper.assertFalse(helper.getLevel().getServer().getRecipeManager().byKey(ballRecipe(type)).orElseThrow().value().showNotification(), "Spores are announced");
		}

		helper.succeed();
	}

	private static ResourceKey<Recipe<?>> ballRecipe(MushroomType type) {
		return ResourceKey.create(Registries.RECIPE, QualityOfLife.id(type.id() + "_spore_ball"));
	}

	@GameTest
	public void creativeTabsHaveBallsButNoSpores(GameTestHelper helper) {
		CreativeModeTabs.tryRebuildTabContents(helper.getLevel().enabledFeatures(), true, helper.getLevel().registryAccess());
		Set<Item> items = new HashSet<>();
		CreativeModeTabs.allTabs().forEach(tab -> tab.getDisplayItems().forEach(stack -> items.add(stack.getItem())));
		helper.assertTrue(items.containsAll(Mushrooms.SPORE_BALLS.values()) && items.containsAll(Mushrooms.CAPS.values()) && items.contains(Mushrooms.TISSUE), "Something is missing");
		helper.assertTrue(Collections.disjoint(items, Mushrooms.SPORES.values()), "There are still spores");
		helper.succeed();
	}

	private static ItemStack craft(GameTestHelper helper, ItemStack... stacks) {
		CraftingInput input = CraftingInput.of(stacks.length, 1, List.of(stacks));
		return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
				.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	@GameTest
	public void aboutOneInFiveMushroomsBecomesMushling(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		BlockPos pos = helper.absolutePos(CENTER);
		player.setPos(Vec3.atBottomCenterOf(pos.offset(0, 0, 1)));
		helper.setBlock(CENTER.below(), Blocks.MYCELIUM);
		Map<MushroomType, Integer> counts = new EnumMap<>(MushroomType.class);

		for (MushroomType type : MushroomType.values()) {
			int mushlings = 0;

			for (int i = 0; i < 300; i++) {
				helper.setBlock(CENTER, type.block);
				player.gameMode.destroyBlock(pos);
				helper.assertBlockPresent(Blocks.AIR, CENTER);
				List<Mushling> found = helper.getEntities(Mushrooms.MUSHLINGS.get(type));
				int items = helper.getEntities(EntityTypes.ITEM).size();
				helper.assertTrue(found.size() + items == 1, type + " gave " + found.size() + " mushlings and " + items + " items");
				mushlings += found.size();
				found.forEach(Mushling::discard);
				helper.getEntities(EntityTypes.ITEM).forEach(net.minecraft.world.entity.Entity::discard);
			}

			counts.put(type, mushlings);
		}

		System.out.println("MEASURED mushlings out of 300 broken mushrooms of each kind: " + counts);
		helper.assertTrue(counts.values().stream().allMatch(count -> count >= 30 && count <= 95), "Of 300 each became mushlings: " + counts);
		helper.succeed();
	}

	@GameTest
	public void mushlingsMatchChickens(GameTestHelper helper) {
		Chicken chicken = helper.spawnWithNoFreeWill(EntityTypes.CHICKEN, new BlockPos(6, 1, 6));

		for (MushroomType type : MushroomType.values()) {
			Mushling mushling = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER);
			helper.assertTrue(mushling.getMaxHealth() == chicken.getMaxHealth(), "Health differs from a chicken");
			helper.assertTrue(mushling.getAttributeValue(Attributes.MOVEMENT_SPEED) == chicken.getAttributeValue(Attributes.MOVEMENT_SPEED), "Speed differs from a chicken");
			mushling.discard();
		}

		helper.succeed();
	}

	/** One ball, and up to one more for each level of Looting. Caps and tissue are as rare as ever. */
	@GameTest
	public void mushlingsDropTheirBall(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);

		for (MushroomType type : MushroomType.values()) {
			for (int looting : new int[] {0, 1, 3}) {
				ItemStack sword = new ItemStack(Items.IRON_SWORD);

				if (looting > 0) {
					sword.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING), looting);
				}

				player.setItemInHand(InteractionHand.MAIN_HAND, sword);
				Map<Integer, Integer> balls = new TreeMap<>();
				Map<Item, Integer> others = new HashMap<>();

				for (int i = 0; i < 300; i++) {
					Mushling mushling = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER);
					mushling.hurtServer(level, level.damageSources().playerAttack(player), 100.0F);
					int count = 0;

					for (ItemEntity drop : helper.getEntities(EntityTypes.ITEM)) {
						if (drop.getItem().is(Mushrooms.SPORE_BALLS.get(type))) {
							count += drop.getItem().getCount();
						} else {
							others.merge(drop.getItem().getItem(), drop.getItem().getCount(), Integer::sum);
						}

						drop.discard();
					}

					balls.merge(count, 1, Integer::sum);
					mushling.discard();
				}

				System.out.println("MEASURED 300 " + type + " mushlings with Looting " + looting + ": balls " + balls + ", others " + others);
				helper.assertTrue(balls.keySet().equals(IntStream.rangeClosed(1, 1 + looting).boxed().collect(Collectors.toSet())), type + " with Looting " + looting + " drops balls: " + balls);
				helper.assertTrue(others.keySet().equals(Set.of(Mushrooms.CAPS.get(type), Mushrooms.TISSUE)) && others.values().stream().allMatch(count -> count >= 10 && count <= 55), type + " drops " + others);
			}

			helper.killAllEntitiesOfClass(ExperienceOrb.class);
		}

		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** They can't be fed, bred or led around with beetroot, which stays in the hand. */
	@GameTest
	public void beetrootDoesNothing(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(4.5, 1.0, 6.5)));
		ItemStack beetroot = new ItemStack(Items.BEETROOT, 8);
		player.setItemInHand(InteractionHand.MAIN_HAND, beetroot);

		for (MushroomType type : MushroomType.values()) {
			Mushling mushling = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER);
			Mushling other = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER.east());
			mushling.mobInteract(player, InteractionHand.MAIN_HAND);
			helper.assertTrue(!mushling.isInLove() && !mushling.isFood(beetroot) && beetroot.getCount() == 8, type + " ate beetroot");
			// Two that were fed just before the update.
			List.of(mushling, other).forEach(one -> one.setInLove(null));
			helper.assertFalse(mushling.canMate(other), type + " should not breed");
			mushling.discard();
			other.discard();
		}

		helper.succeed();
	}

	private static int count(GameTestHelper helper, Block block) {
		return (int) BlockPos.betweenClosedStream(0, 0, 0, 7, 7, 7).filter(pos -> helper.getBlockState(pos).is(block)).count();
	}

	/** Thirteen roots like those of a brown one, but these hurt. Nobody is moved any more. */
	@GameTest(maxTicks = 60)
	public void warpedBallsGrowThorns(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);
		// Zombies burn in the sun.
		Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.HUSK, CENTER);
		Vec3 before = zombie.position();
		SporeEffects.burst(MushroomType.WARPED, helper.getLevel(), before, zombie.blockPosition(), null);
		helper.assertTrue(count(helper, Mushrooms.THORNY_ROOTS) == 13 && zombie.position().equals(before), count(helper, Mushrooms.THORNY_ROOTS) + " roots, and the zombie is at " + zombie.position());
		helper.runAfterDelay(41, () -> {
			float lost = zombie.getMaxHealth() - zombie.getHealth();
			// Zombies wear a little armor of their own.
			helper.assertTrue(lost > 2.5F && lost <= 5.0F * SlowingRootsBlock.THORN_DAMAGE, "It lost " + lost + " in two seconds");
			helper.assertTrue(zombie.position().distanceTo(before) < 0.1, "It was pushed to " + zombie.position());
			helper.assertTrue(zombie.getLastHurtByMob() == null, "It blames somebody");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void brownBallsHaveNoThorns(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);
		// Zombies burn in the sun.
		Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.HUSK, CENTER);
		SporeEffects.burst(MushroomType.BROWN, helper.getLevel(), zombie.position(), zombie.blockPosition(), null);
		helper.assertTrue(count(helper, Mushrooms.SLOWING_ROOTS) == 13, count(helper, Mushrooms.SLOWING_ROOTS) + " roots");
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(zombie.getHealth() == zombie.getMaxHealth(), "It lost " + (zombie.getMaxHealth() - zombie.getHealth()) + (zombie.isOnFire() ? " and burns" : ""));
			helper.succeed();
		});
	}

	/** Thirteen new ones take the place of old ones, and get the whole time from then on. */
	@GameTest(maxTicks = 720)
	public void anotherBallRenewsTheRoots(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);
		Vec3 spot = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5));
		SporeEffects.burst(MushroomType.WARPED, helper.getLevel(), spot, helper.absolutePos(CENTER), null);
		helper.runAfterDelay(300, () -> {
			// One was broken in the meantime.
			helper.setBlock(CENTER, Blocks.AIR);
			SporeEffects.burst(MushroomType.WARPED, helper.getLevel(), spot, helper.absolutePos(CENTER), null);
		});
		helper.runAfterDelay(690, () -> {
			helper.assertTrue(count(helper, Mushrooms.THORNY_ROOTS) == 13, "Only " + count(helper, Mushrooms.THORNY_ROOTS) + " are left");
			helper.succeed();
		});
	}

	/** Under a ceiling there is only a fungus that fits, and nothing of it above. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void giantFungiStayBelowTheCeiling(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(120);
		List<BlockPos> room = BlockPos.betweenClosedStream(corner.offset(-6, 0, -6), corner.offset(18, 36, 18)).map(BlockPos::immutable).toList();
		int grown = 0;

		for (int i = 0; i < 12; i++) {
			room.forEach(pos -> level.setBlock(pos, (pos.getY() == corner.getY() ? Blocks.STONE : pos.getY() == corner.getY() + 7 ? Blocks.OAK_PLANKS : Blocks.AIR).defaultBlockState(),
					Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
			BlockPos middle = corner.offset(6, 1, 6);
			SporeEffects.burst(MushroomType.CRIMSON, level, Vec3.atBottomCenterOf(middle), middle, null);
			GrowingPlant.finishAll();
			helper.assertTrue(room.stream().filter(pos -> pos.getY() > corner.getY() + 7).allMatch(pos -> level.getBlockState(pos).isAir()), "Something grew above the ceiling");
			grown += room.stream().anyMatch(pos -> level.getBlockState(pos).is(Blocks.CRIMSON_STEM)) ? 1 : 0;
		}

		room.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
		helper.assertTrue(grown > 0, "Nothing fits in there");
		helper.succeed();
	}

	/** Paths and soul sand are lower than the nylium that takes their place. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void nobodySinksIntoTheGround(GameTestHelper helper) {
		int raised = 0;

		for (Block ground : List.of(Blocks.DIRT_PATH, Blocks.SOUL_SAND)) {
			for (int i = 0; i < 12; i++) {
				BlockPos.betweenClosed(0, 1, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
				fillFloor(helper, ground);
				Pig pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 1, 3));
				double height = helper.getBlockState(new BlockPos(3, 0, 3)).getCollisionShape(helper.getLevel(), helper.absolutePos(new BlockPos(3, 0, 3))).max(net.minecraft.core.Direction.Axis.Y);
				pig.setPos(helper.absoluteVec(new Vec3(3.5, height, 3.5)));
				SporeEffects.burst(MushroomType.CRIMSON, helper.getLevel(), pig.position(), pig.blockPosition(), null);
				GrowingPlant.finishAll();

				if (!helper.getBlockState(new BlockPos(3, 0, 3)).is(ground)) {
					raised++;
					helper.assertTrue(helper.getLevel().noCollision(pig), "The pig is in the ground");
				}

				pig.discard();
			}
		}

		helper.assertTrue(raised > 0, "The ground below it never changed");
		helper.succeed();
	}

	/** They are neither slowed down nor hurt by thorns. */
	@GameTest(maxTicks = 60)
	public void thornsLeaveBossesAlone(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);
		BlockPos.betweenClosed(0, 1, 0, 7, 1, 7).forEach(pos -> helper.setBlock(pos.immutable(), Mushrooms.THORNY_ROOTS));
		List<Mob> bosses = new ArrayList<>();

		for (EntityType<? extends Mob> type : List.of(EntityTypes.WARDEN, EntityTypes.RAVAGER, EntityTypes.BREEZE)) {
			bosses.add(helper.spawnWithNoFreeWill(type, CENTER));
		}

		helper.runAfterDelay(25, () -> {
			bosses.forEach(boss -> helper.assertTrue(boss.getHealth() == boss.getMaxHealth(), boss + " was hurt"));
			Mob ravager = bosses.get(1);
			ravager.setPos(helper.absoluteVec(new Vec3(3.5, 1.0, 2.5)));
			Vec3 before = ravager.position();
			// The first step of whoever is stuck in something is short.
			ravager.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0.0, 0.0, 0.2));
			helper.assertTrue(ravager.position().distanceTo(before) > 0.19, "It only moved " + ravager.position().distanceTo(before));
			bosses.forEach(Entity::discard);
			helper.assertTrue(EntityTypes.ENDER_DRAGON.builtInRegistryHolder().is(SporeEffects.WARP_IMMUNE), "The dragon should be immune");
			helper.succeed();
		});
	}

	/** It is the same for all tools, and only the fists of creative mode are faster. */
	@GameTest
	public void rootsTakeLongToBreak(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);
		ServerPlayer player = AngryMushlingTest.player(helper, new Vec3(1.5, 1.0, 1.5));
		player.setOnGround(true);
		BlockPos pos = helper.absolutePos(CENTER);

		for (Block roots : List.of(Mushrooms.SLOWING_ROOTS, Mushrooms.THORNY_ROOTS)) {
			helper.setBlock(CENTER, roots);

			for (Item tool : List.of(Items.AIR, Items.SHEARS, Items.NETHERITE_SWORD, Items.NETHERITE_AXE, Items.NETHERITE_HOE, Items.NETHERITE_PICKAXE, Items.NETHERITE_SHOVEL)) {
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
				float ticks = 1.0F / helper.getBlockState(CENTER).getDestroyProgress(player, helper.getLevel(), pos);
				helper.assertTrue(ticks > 70.0F && ticks < 100.0F, roots + " take " + ticks + " ticks with " + tool);
			}
		}

		player.discard();
		helper.succeed();
	}

	/** Without that a second ball in the same place would do nothing. */
	@GameTest
	public void newRootsReplaceOldOnes(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);
		Vec3 spot = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5));
		SporeEffects.burst(MushroomType.BROWN, helper.getLevel(), spot, helper.absolutePos(CENTER), null);
		SporeEffects.burst(MushroomType.WARPED, helper.getLevel(), spot, helper.absolutePos(CENTER), null);
		helper.assertTrue(count(helper, Mushrooms.THORNY_ROOTS) == 13 && count(helper, Mushrooms.SLOWING_ROOTS) == 0, count(helper, Mushrooms.THORNY_ROOTS) + " have thorns");
		SporeEffects.burst(MushroomType.BROWN, helper.getLevel(), spot, helper.absolutePos(CENTER), null);
		helper.assertTrue(count(helper, Mushrooms.THORNY_ROOTS) == 0 && count(helper, Mushrooms.SLOWING_ROOTS) == 13, "The brown ones did not come back");
		helper.succeed();
	}

	private static final List<Block> NETHER_PLANTS = List.of(Blocks.CRIMSON_ROOTS, Blocks.CRIMSON_FUNGUS, Blocks.NETHER_SPROUTS, Blocks.WARPED_ROOTS, Blocks.WARPED_FUNGUS, Blocks.NETHER_WART);

	/** Plants of the Nether on all kinds of natural ground, with only a little fire. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void crimsonBallsGrowTheNether(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// Far above all other tests, because the fungus gets big.
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(180);
		BlockPos middle = corner.offset(6, 1, 6);
		List<BlockPos> room = BlockPos.betweenClosedStream(corner.offset(-6, 0, -6), corner.offset(18, 40, 18)).map(BlockPos::immutable).toList();
		Set<Block> seen = new HashSet<>();

		for (Block ground : List.of(Blocks.GRASS_BLOCK, Blocks.STONE, Blocks.SAND, Blocks.NETHERRACK, Blocks.CRIMSON_NYLIUM, Blocks.END_STONE, Blocks.OAK_PLANKS, Blocks.STONE_BRICKS)) {
			boolean natural = ground != Blocks.OAK_PLANKS && ground != Blocks.STONE_BRICKS;
			int fungi = 0;

			for (int i = 0; i < 6; i++) {
				room.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
				// On something else, or sand would fall.
				BlockPos.betweenClosed(corner, corner.offset(12, 0, 12)).forEach(pos -> {
					level.setBlockAndUpdate(pos.below(), Blocks.BEDROCK.defaultBlockState());
					level.setBlockAndUpdate(pos, ground.defaultBlockState());
				});
				SporeEffects.burst(MushroomType.CRIMSON, level, Vec3.atBottomCenterOf(middle), middle, null);
				GrowingPlant.finishAll();
				int plants = 0;
				int flames = 0;
				boolean stem = false;

				for (BlockPos pos : room) {
					BlockState state = level.getBlockState(pos);

					if (NETHER_PLANTS.contains(state.getBlock())) {
						plants++;
						seen.add(state.getBlock());
						helper.assertTrue(state.canSurvive(level, pos), state + " can't stay there");
					}

					flames += state.getBlock() instanceof BaseFireBlock ? 1 : 0;
					stem |= state.is(Blocks.CRIMSON_STEM);
				}

				fungi += stem ? 1 : 0;
				helper.assertTrue(flames >= 3 && flames <= 5, flames + " flames on " + ground);
				helper.assertTrue(natural ? plants >= 10 && plants <= 20 : plants == 0 && !stem, plants + " plants on " + ground);

				if (!natural) {
					helper.assertTrue(BlockPos.betweenClosedStream(corner, corner.offset(12, 0, 12)).allMatch(pos -> level.getBlockState(pos).is(ground)), "It changed " + ground);
				}
			}

			helper.assertTrue(!natural || fungi >= 5, "Only " + fungi + " of 6 balls grew a giant fungus on " + ground);
		}

		helper.assertTrue(seen.size() == NETHER_PLANTS.size(), "It only grows " + seen);
		BlockPos.betweenClosed(corner.offset(-6, -1, -6), corner.offset(18, 40, 18)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
		helper.succeed();
	}

	@GameTest
	public void aboutOneInTenDropsAWearableCapOrTissue(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		for (MushroomType type : MushroomType.values()) {
			int caps = 0;
			int tissue = 0;

			for (int i = 0; i < 200; i++) {
				helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER).kill(helper.getLevel());

				for (ItemEntity item : helper.getEntities(EntityTypes.ITEM)) {
					caps += item.getItem().is(Mushrooms.CAPS.get(type)) ? 1 : 0;
					tissue += item.getItem().is(Mushrooms.TISSUE) ? 1 : 0;
					item.discard();
				}
			}

			helper.assertTrue(caps >= 4 && caps <= 45, caps + " caps from 200 mushlings of " + type);
			helper.assertTrue(tissue >= 4 && tissue <= 45, tissue + " pieces of tissue from 200 mushlings of " + type);
			helper.assertTrue(player.getEquipmentSlotForItem(new ItemStack(Mushrooms.CAPS.get(type))) == EquipmentSlot.HEAD, "Caps should go on the head");
		}

		helper.succeed();
	}

	/** Whether there is a cap says nothing about the tissue, so one in a hundred drops both. Nobody has to kill them for that. */
	@GameTest
	public void tissueIsAsRareAsCaps(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int rolls = 10000;

		for (MushroomType type : MushroomType.values()) {
			Mushling mushling = helper.spawnWithNoFreeWill(Mushrooms.MUSHLINGS.get(type), CENTER);
			LootTable table = level.getServer().reloadableRegistries().getLootTable(mushling.getType().getDefaultLootTable().orElseThrow());
			LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mushling).withParameter(LootContextParams.ORIGIN, mushling.position())
					.withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().fall()).create(LootContextParamSets.ENTITY);
			RandomSource random = RandomSource.create(type.ordinal());
			int caps = 0;
			int tissue = 0;
			int both = 0;

			for (int i = 0; i < rolls; i++) {
				List<ItemStack> drops = table.getRandomItems(params, random);
				boolean hasCap = drops.stream().anyMatch(stack -> stack.is(Mushrooms.CAPS.get(type)));
				boolean hasTissue = drops.stream().anyMatch(stack -> stack.is(Mushrooms.TISSUE));
				helper.assertTrue(drops.stream().allMatch(stack -> stack.getCount() == 1) && drops.size() == 1 + (hasCap ? 1 : 0) + (hasTissue ? 1 : 0), type + " drops " + drops);
				caps += hasCap ? 1 : 0;
				tissue += hasTissue ? 1 : 0;
				both += hasCap && hasTissue ? 1 : 0;
			}

			String counts = type + " dropped " + caps + " caps, " + tissue + " pieces of tissue, and " + both + " times both, of " + rolls;
			helper.assertTrue(Math.abs(caps - rolls / 10) < 150 && Math.abs(tissue - rolls / 10) < 150 && Math.abs(both - rolls / 100) < 50, counts);
			mushling.discard();
		}

		helper.assertTrue(new ItemStack(Mushrooms.TISSUE).getMaxStackSize() == 64, "It should stack");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void rootsSlowMobs(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);

		for (int z = 0; z < 8; z++) {
			helper.setBlock(new BlockPos(2, 1, z), Mushrooms.SLOWING_ROOTS);
		}

		Zombie rooted = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(2, 1, 0));
		Zombie free = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(5, 1, 0));
		Vec3 rootedStart = rooted.position();
		Vec3 freeStart = free.position();
		helper.onEachTick(() -> List.of(rooted, free).forEach(zombie ->
				zombie.move(net.minecraft.world.entity.MoverType.SELF, helper.absoluteVec(new Vec3(0, 0, 0.1)).subtract(helper.absoluteVec(Vec3.ZERO)))));
		helper.runAfterDelay(30, () -> {
			double slow = rooted.position().distanceTo(rootedStart);
			double fast = free.position().distanceTo(freeStart);
			helper.assertTrue(slow < fast * 0.7, "Roots moved " + slow + ", open ground " + fast);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 640)
	public void rootsWitherAfterAWhile(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);

		for (int x = 0; x < 8; x++) {
			helper.setBlock(new BlockPos(x, 1, 3), Mushrooms.SLOWING_ROOTS);
		}

		helper.runAfterDelay(395, () -> {
			for (int x = 0; x < 8; x++) {
				helper.assertBlockPresent(Mushrooms.SLOWING_ROOTS, new BlockPos(x, 1, 3));
			}
		});
		helper.runAfterDelay(610, () -> {
			for (int x = 0; x < 8; x++) {
				helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 1, 3));
			}

			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void rootsBreakWithoutGround(GameTestHelper helper) {
		helper.setBlock(CENTER.below(), Blocks.STONE);
		helper.setBlock(CENTER, Mushrooms.SLOWING_ROOTS);
		helper.assertBlockPresent(Mushrooms.SLOWING_ROOTS, CENTER);
		helper.setBlock(CENTER.below(), Blocks.AIR);
		helper.succeedWhen(() -> helper.assertBlockPresent(Blocks.AIR, CENTER));
	}

	private static void fillFloor(GameTestHelper helper, Block block) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), block);
			}
		}
	}

	/** Trees can stand on four blocks, and all of them turn to dirt. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void treesLeaveBuiltFloorsAlone(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// Far above all other tests, because the trees get big.
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(180);
		List<BlockPos> built = new ArrayList<>();

		for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(8, 0, 8))) {
			boolean isNatural = (pos.getX() - corner.getX()) % 2 == 0;
			level.setBlockAndUpdate(pos, (isNatural ? Blocks.STONE : pos.getZ() % 2 == 0 ? Blocks.OAK_PLANKS : Blocks.BARREL).defaultBlockState());

			if (!isNatural) {
				built.add(pos.immutable());

				if (level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) {
					barrel.setItem(0, new ItemStack(Items.DIAMOND, 7));
				}
			}
		}

		// Something that hides an item.
		BlockPos hidden = corner.offset(4, 0, 4);
		int trees = 0;

		for (int i = 0; i < 40; i++) {
			level.setBlockAndUpdate(hidden, Blocks.SUSPICIOUS_SAND.defaultBlockState());
			SporeEffects.burst(MushroomType.RED, level, Vec3.atBottomCenterOf(corner.offset(4, 1, 4)), corner.offset(4, 1, 4), null);
			GrowingPlant.finishAll();
			helper.assertTrue(level.getBlockState(hidden).is(Blocks.SUSPICIOUS_SAND), "The suspicious sand became " + level.getBlockState(hidden));

			for (BlockPos pos : built) {
				BlockState state = level.getBlockState(pos);
				helper.assertTrue(state.is(Blocks.OAK_PLANKS) || state.is(Blocks.BARREL), "Burst " + i + " made " + state + " out of a built floor");
				helper.assertTrue(!(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) || barrel.getItem(0).getCount() == 7, "Burst " + i + " emptied a barrel");
			}

			trees += (int) BlockPos.betweenClosedStream(corner.above(), corner.offset(8, 1, 8)).filter(pos -> level.getBlockState(pos).is(BlockTags.LOGS)).count();
			clearAbove(level, corner);

			for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(8, 0, 8))) {
				if ((pos.getX() - corner.getX()) % 2 == 0) {
					level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
				}
			}
		}

		BlockPos.betweenClosed(corner, corner.offset(8, 0, 8)).forEach(pos -> level.removeBlock(pos, false));
		level.getEntitiesOfClass(ItemEntity.class, new AABB(corner).inflate(20.0)).forEach(Entity::discard);
		helper.assertTrue(trees > 20, "Only " + trees + " trees grew");
		helper.succeed();
	}

	/** On open ground a red ball still makes giant spruces now and then. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void giantTreesStillGrow(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(180);
		int giants = 0;
		int trees = 0;

		for (int i = 0; i < 40; i++) {
			BlockPos.betweenClosed(corner, corner.offset(8, 0, 8)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
			SporeEffects.burst(MushroomType.RED, level, Vec3.atBottomCenterOf(corner.offset(4, 1, 4)), corner.offset(4, 1, 4), null);
			GrowingPlant.finishAll();

			for (BlockPos pos : BlockPos.betweenClosed(corner.above(), corner.offset(8, 1, 8))) {
				if (level.getBlockState(pos).is(BlockTags.LOGS)) {
					trees++;
					giants += level.getBlockState(pos).is(Blocks.SPRUCE_LOG) && level.getBlockState(pos.east()).is(Blocks.SPRUCE_LOG)
							&& level.getBlockState(pos.south()).is(Blocks.SPRUCE_LOG) && level.getBlockState(pos.east().south()).is(Blocks.SPRUCE_LOG) ? 1 : 0;
				}
			}

			helper.assertTrue(BlockPos.betweenClosedStream(corner.above(), corner.offset(8, 1, 8)).noneMatch(pos -> level.getBlockState(pos).is(BlockTags.SAPLINGS)), "A sapling stayed behind");
			clearAbove(level, corner);
		}

		BlockPos.betweenClosed(corner, corner.offset(8, 0, 8)).forEach(pos -> level.removeBlock(pos, false));
		level.getEntitiesOfClass(ItemEntity.class, new AABB(corner).inflate(20.0)).forEach(Entity::discard);
		System.out.println("MEASURED " + giants + " giant spruces, and " + trees + " logs on the ground from 40 red balls");
		helper.assertTrue(giants > 0 && trees > 40, "Only " + giants + " giants and " + trees + " logs");
		helper.succeed();
	}

	private static void clearAbove(ServerLevel level, BlockPos corner) {
		for (BlockPos pos : BlockPos.betweenClosed(corner.offset(-10, 1, -10), corner.offset(18, 45, 18))) {
			if (!level.getBlockState(pos).isAir()) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
			}
		}
	}

	@GameTest(maxTicks = 60)
	public void waterWashesRootsAway(GameTestHelper helper) {
		fillFloor(helper, Blocks.STONE);
		helper.setBlock(CENTER, Mushrooms.SLOWING_ROOTS);
		helper.setBlock(CENTER.west(2), Mushrooms.THORNY_ROOTS);
		helper.setBlock(CENTER.west(), Blocks.WATER);
		helper.runAfterDelay(20, () -> {
			helper.assertBlockPresent(Blocks.WATER, CENTER);
			helper.assertBlockPresent(Blocks.WATER, CENTER.west(2));
			helper.setBlock(CENTER.west(), Blocks.AIR);
			helper.succeed();
		});
	}

	/** Mods that protect land are often loaded later than this one, and have to be asked first anyway. */
	@GameTest
	public void protectedMushroomsStay(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		helper.setBlock(CENTER.below(), Blocks.DIRT);
		BlockPos pos = helper.absolutePos(CENTER);
		int[] asked = {0};
		PlayerBlockBreakEvents.BEFORE.register((world, breaker, there, state, blockEntity) -> {
			if (world != level || !there.equals(pos)) {
				return true;
			}

			asked[0]++;
			return false;
		});
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		helper.setBlock(CENTER, Blocks.RED_MUSHROOM);

		for (int i = 1; i <= 200; i++) {
			boolean allowed = PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, level.getBlockState(pos), null);
			helper.assertTrue(!allowed && asked[0] == i && level.getBlockState(pos).is(Blocks.RED_MUSHROOM), "The mushroom turned into a mushling before attempt " + i + " was refused");
		}

		player.discard();
		helper.succeed();
	}
}
