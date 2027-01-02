package qualityoflife.test;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.corn.Corn;
import qualityoflife.corn.CornCropBlock;
import qualityoflife.corn.CornStalksBlock;

/** Corn on a field, from the kernel to the harvest, and the tall stalks of the mazes. */
public class CornPlantTest {
	private static final BlockPos PLACE = new BlockPos(3, 1, 3);
	private static final BlockState FIELD = Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, FarmlandBlock.MAX_MOISTURE);

	private static void field(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 0, 0, 7, 0, 7).forEach(pos -> helper.setBlock(pos.immutable(), FIELD));
	}

	private static BlockState crop(int age) {
		return Corn.CROP.defaultBlockState().setValue(CornCropBlock.AGE, age);
	}

	/** One that grew until it was this old. */
	private static void plant(GameTestHelper helper, int age) {
		helper.setBlock(PLACE.above(), Blocks.AIR);
		helper.setBlock(PLACE, Blocks.AIR);
		field(helper);
		helper.setBlock(PLACE, crop(0));

		if (age > 0) {
			helper.assertTrue(CornCropBlock.grow(helper.getLevel(), helper.absolutePos(PLACE), age), "It does not grow to " + age);
		}

		assertAge(helper, PLACE, age);
		CoffeeTest.clearItems(helper);
	}

	/** Both halves have to fit to each other. */
	private static void assertAge(GameTestHelper helper, BlockPos foot, int age) {
		helper.assertTrue(helper.getBlockState(foot).equals(crop(age)), "At the bottom there is " + helper.getBlockState(foot) + " and not step " + age);
		BlockState above = helper.getBlockState(foot.above());
		BlockState expected = crop(age).setValue(CornCropBlock.HALF, DoubleBlockHalf.UPPER);
		helper.assertTrue(age >= CornCropBlock.TALL_AGE ? above.equals(expected) : !above.is(Corn.CROP), "At step " + age + " there is " + above + " above it");
	}

	private static void assertGone(GameTestHelper helper, String when) {
		helper.assertTrue(!helper.getBlockState(PLACE).is(Corn.CROP) && !helper.getBlockState(PLACE.above()).is(Corn.CROP), when + " there is " + helper.getBlockState(PLACE) + " under " + helper.getBlockState(PLACE.above()));
	}

	/** One harvest and not two. */
	private static void assertHarvest(GameTestHelper helper, String when, int age) {
		Map<Item, Integer> items = CoffeeTest.items(helper);
		boolean right = age < CornCropBlock.MAX_AGE ? items.equals(Map.of(Corn.KERNELS, 1)) : items.size() == 1 && items.getOrDefault(Corn.CORN, 0) >= 1 && items.get(Corn.CORN) <= 2;
		helper.assertTrue(right, when + " at step " + age + " there is " + items);
		CoffeeTest.clearItems(helper);
	}

	// Planting and growing

	@GameTest
	public void kernelsGoIntoFields(GameTestHelper helper) {
		CoffeeTest.Reader player = CoffeeTest.player(helper, new ItemStack(Corn.KERNELS, 5));
		field(helper);
		CoffeeTest.click(helper, player, PLACE.below());
		assertAge(helper, PLACE, 0);
		helper.assertTrue(player.getMainHandItem().getCount() == 4, "It took " + player.getMainHandItem());
		// Also where there is something right above.
		helper.setBlock(PLACE.east().above(), Blocks.STONE);
		CoffeeTest.click(helper, player, PLACE.east().below());
		assertAge(helper, PLACE.east(), 0);

		for (Block ground : List.of(Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.SAND)) {
			helper.setBlock(PLACE.west(2).below(), ground);
			CoffeeTest.click(helper, player, PLACE.west(2).below());
			helper.assertTrue(helper.getBlockState(PLACE.west(2)).isAir(), "It grows on " + ground);
		}

		helper.assertTrue(player.getMainHandItem().getCount() == 3, "It took " + player.getMainHandItem());
		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** Each step of corn takes as long as one of wheat, in a dense field and for a single plant. */
	@GameTest
	public void growsLikeWheat(GameTestHelper helper) {
		for (boolean dense : new boolean[] {true, false}) {
			Map<Block, Double> ticks = new LinkedHashMap<>();

			for (Block block : List.of(Blocks.WHEAT, Corn.CROP)) {
				int steps = 0;
				int all = 0;

				for (int round = 0; round < (dense ? 6 : 60); round++) {
					BlockPos.betweenClosed(0, 1, 0, 7, 2, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
					field(helper);
					List<BlockPos> plants = dense ? BlockPos.betweenClosedStream(1, 1, 1, 6, 1, 6).map(BlockPos::immutable).toList() : List.of(PLACE);
					plants.forEach(pos -> helper.setBlock(pos, block));

					for (BlockPos pos : plants) {
						while (helper.getBlockState(pos).isRandomlyTicking()) {
							helper.randomTick(pos);
							helper.assertTrue(++all < 1000000, "It does not grow");
						}

						steps += block == Blocks.WHEAT ? CropBlock.MAX_AGE : CornCropBlock.MAX_AGE;
					}
				}

				ticks.put(block, (double) all / steps);
			}

			System.out.println("CORN ticks for a step " + (dense ? "in a field" : "alone") + ": " + ticks);
			helper.assertTrue(Math.abs(ticks.get(Corn.CROP) / ticks.get(Blocks.WHEAT) - 1.0) < 0.25, "Corn and wheat take " + ticks);
		}

		assertAge(helper, PLACE, CornCropBlock.MAX_AGE);
		helper.succeed();
	}

	/** It stays small where something is above it, and goes on as soon as there is room. */
	@GameTest
	public void needsRoomAbove(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(PLACE);

		for (Block block : List.of(Blocks.STONE, Blocks.GLASS, Blocks.TORCH)) {
			plant(helper, 0);

			if (block == Blocks.TORCH) {
				helper.setBlock(PLACE.north().above(), Blocks.STONE);
				helper.setBlock(PLACE.above(), Blocks.WALL_TORCH.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
			} else {
				helper.setBlock(PLACE.above(), block);
			}

			BlockState above = helper.getBlockState(PLACE.above());

			for (int i = 0; i < 2000; i++) {
				helper.randomTick(PLACE);
			}

			assertAge(helper, PLACE, CornCropBlock.TALL_AGE - 1);
			helper.assertTrue(helper.getBlockState(PLACE.above()).equals(above), "It grew into " + above);
			helper.assertTrue(!CornCropBlock.grow(level, pos, 3) && !((CornCropBlock) Corn.CROP).isValidBonemealTarget(level, pos, helper.getBlockState(PLACE), null), "Bone meal helps under " + above);
			helper.setBlock(PLACE.above(), Blocks.AIR);

			for (int i = 0; i < 2000; i++) {
				helper.randomTick(PLACE);
			}

			assertAge(helper, PLACE, CornCropBlock.MAX_AGE);
			helper.setBlock(PLACE.north().above(), Blocks.AIR);
		}

		CoffeeTest.clearItems(helper);
		helper.succeed();
	}

	/** Without light it stops and falls, like other crops. */
	@GameTest(maxTicks = 100)
	public void needsLight(GameTestHelper helper) {
		plant(helper, 1);
		BlockPos.betweenClosed(PLACE.offset(-1, 0, -1), PLACE.offset(1, 2, 1)).forEach(pos -> {
			if (!pos.equals(PLACE) && !pos.equals(PLACE.above())) {
				helper.setBlock(pos.immutable(), Blocks.STONE);
			}
		});
		helper.startSequence().thenExecuteAfter(20, () -> {
			for (int i = 0; i < 1000; i++) {
				if (helper.getBlockState(PLACE).is(Corn.CROP)) {
					helper.randomTick(PLACE);
				}
			}

			helper.assertTrue(!helper.getBlockState(PLACE).is(Corn.CROP) || helper.getBlockState(PLACE).getValue(CornCropBlock.AGE) == 1, "It grows in the dark");
			helper.setBlock(PLACE.below(), FIELD.setValue(FarmlandBlock.MOISTURE, 3));
			System.out.println("CORN in the dark there is " + helper.getBlockState(PLACE));
			helper.setBlock(PLACE.above(), Blocks.TORCH);
			CoffeeTest.clearItems(helper);
		}).thenSucceed();
	}

	/** On either half, until it is ripe. */
	@GameTest
	public void boneMealHelps(GameTestHelper helper) {
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		int used = 0;

		for (int i = 0; i < 40; i++) {
			plant(helper, 0);

			while (helper.getBlockState(PLACE).getValue(CornCropBlock.AGE) < CornCropBlock.MAX_AGE) {
				int age = helper.getBlockState(PLACE).getValue(CornCropBlock.AGE);
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BONE_MEAL, 2));
				CoffeeTest.click(helper, player, i % 2 == 0 && age >= CornCropBlock.TALL_AGE ? PLACE.above() : PLACE);
				helper.assertTrue(player.getMainHandItem().getCount() == 1 && helper.getBlockState(PLACE).getValue(CornCropBlock.AGE) > age, "Bone meal did nothing at step " + age);
				assertAge(helper, PLACE, helper.getBlockState(PLACE).getValue(CornCropBlock.AGE));
				used++;
			}

			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BONE_MEAL, 2));
			CoffeeTest.click(helper, player, PLACE);
			CoffeeTest.click(helper, player, PLACE.above());
			helper.assertTrue(player.getMainHandItem().getCount() == 2, "A ripe one takes bone meal");
		}

		System.out.println("CORN needs " + used / 40.0 + " bone meal");
		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** A bee with pollen that flies over it, the same way as the game does it for wheat. */
	@GameTest
	public void beesHelp(GameTestHelper helper) throws ReflectiveOperationException {
		Constructor<?> constructor = Class.forName("net.minecraft.world.entity.animal.bee.Bee$BeeGrowCropGoal").getDeclaredConstructor(Bee.class);
		constructor.setAccessible(true);
		plant(helper, 0);
		helper.setBlock(PLACE.east(2), Blocks.WHEAT);
		Map<BlockPos, Integer> needed = new HashMap<>();

		for (BlockPos plant : List.of(PLACE, PLACE.east(2))) {
			Bee bee = helper.spawnWithNoFreeWill(EntityTypes.BEE, plant.above());
			bee.setNoGravity(true);
			Goal goal = (Goal) constructor.newInstance(bee);

			for (int i = 0; i < 5000 && helper.getBlockState(plant).isRandomlyTicking(); i++) {
				// It flies as low as it can.
				int height = helper.getBlockState(plant.above()).is(Corn.CROP) ? 2 : 1;
				bee.snapTo(helper.absoluteVec(Vec3.atBottomCenterOf(plant.above(height)).add(0.0, 0.2, 0.0)));
				BlockState before = helper.getBlockState(plant);
				goal.tick();

				if (before.is(Corn.CROP)) {
					int age = helper.getBlockState(plant).getValue(CornCropBlock.AGE);
					helper.assertTrue(age - before.getValue(CornCropBlock.AGE) <= 1, "It jumped to " + age);
					assertAge(helper, plant, age);
				}

				needed.merge(plant, 1, Integer::sum);
			}

			helper.assertTrue(!helper.getBlockState(plant).isRandomlyTicking(), "Bees don't help " + helper.getBlockState(plant));
			bee.discard();
		}

		System.out.println("CORN a bee needs " + needed.get(PLACE) + " ticks for corn and " + needed.get(PLACE.east(2)) + " for wheat");
		helper.succeed();
	}

	// The end of it

	/** Whichever half goes, and however, the other goes with it and there is one harvest. */
	@GameTest
	public void givesOneHarvest(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);

		for (int age = 0; age <= CornCropBlock.MAX_AGE; age++) {
			for (int half = 0; half <= (age >= CornCropBlock.TALL_AGE ? 1 : 0); half++) {
				BlockPos pos = helper.absolutePos(PLACE.above(half));
				plant(helper, age);
				helper.assertTrue(helper.getBlockState(PLACE.above(half)).getDestroyProgress(player, level, pos) >= 1.0F, "It does not break at once");
				player.gameMode.destroyBlock(pos);
				assertGone(helper, "Without the half " + half);
				assertHarvest(helper, "By hand, half " + half, age);

				plant(helper, age);
				level.destroyBlock(pos, true);
				assertGone(helper, "Without the half " + half);
				assertHarvest(helper, "By the game, half " + half, age);

				plant(helper, age);
				CoffeeTest.command(helper, "setblock %d %d %d air destroy".formatted(pos.getX(), pos.getY(), pos.getZ()));
				assertGone(helper, "By a command without the half " + half);
				assertHarvest(helper, "By a command, half " + half, age);

				plant(helper, age);
				player.setGameMode(GameType.CREATIVE);
				player.gameMode.destroyBlock(pos);
				player.setGameMode(GameType.SURVIVAL);
				assertGone(helper, "In creative mode without the half " + half);
				helper.assertTrue(CoffeeTest.items(helper).isEmpty(), "Creative mode dropped " + CoffeeTest.items(helper));
			}

			plant(helper, age);
			helper.setBlock(PLACE.below(), Blocks.DIRT);
			assertGone(helper, "Without a field");
			assertHarvest(helper, "Without a field", age);
		}

		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** 1 corn, a second one from every third plant, and more with Fortune. */
	@GameTest
	public void countsTheHarvest(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		Holder<Enchantment> fortune = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE);
		Map<String, Double> averages = new LinkedHashMap<>();

		for (int luck : new int[] {0, 3}) {
			for (int half : new int[] {0, 1}) {
				ItemStack tool = new ItemStack(Items.DIAMOND_HOE);

				if (luck > 0) {
					tool.enchant(fortune, luck);
				}

				player.setItemInHand(InteractionHand.MAIN_HAND, tool);
				int corn = 0;

				for (int i = 0; i < 300; i++) {
					plant(helper, CornCropBlock.MAX_AGE);
					player.gameMode.destroyBlock(helper.absolutePos(PLACE.above(half)));
					int found = CoffeeTest.items(helper).getOrDefault(Corn.CORN, 0);
					helper.assertTrue(found >= 1 && found <= 2 + luck && CoffeeTest.items(helper).size() == 1, "There is " + CoffeeTest.items(helper));
					corn += found;
				}

				double average = corn / 300.0;
				averages.put("fortune " + luck + " half " + half, average);
				helper.assertTrue(Math.abs(average - (1.0 + (1 + luck) / 3.0)) < 0.2, "With Fortune " + luck + " there is " + average + " corn from half " + half);
			}
		}

		System.out.println("CORN harvests: " + averages);
		CoffeeTest.clearItems(helper);
		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void waterPistonsAndBlastsHarvestIt(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(PLACE);
		var sequence = helper.startSequence();

		for (int height : new int[] {0, 1}) {
			BlockPos beside = PLACE.west().above(height);
			sequence = sequence.thenExecute(() -> {
				plant(helper, CornCropBlock.MAX_AGE);
				helper.setBlock(beside.below(), height == 0 ? FIELD : Blocks.STONE.defaultBlockState());
				helper.setBlock(beside, Blocks.WATER);
			}).thenExecuteAfter(12, () -> {
				assertGone(helper, "With water at the height " + height);
				assertHarvest(helper, "With water at the height " + height, CornCropBlock.MAX_AGE);
				helper.setBlock(beside, Blocks.AIR);
				BlockPos.betweenClosed(0, 1, 0, 7, 3, 7).forEach(place -> helper.setBlock(place.immutable(), Blocks.AIR));
			}).thenExecuteAfter(5, () -> {
				plant(helper, CornCropBlock.MAX_AGE);
				helper.setBlock(beside, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
				helper.setBlock(beside.west(), Blocks.REDSTONE_BLOCK);
			}).thenExecuteAfter(6, () -> {
				assertGone(helper, "With a piston at the height " + height);
				assertHarvest(helper, "With a piston at the height " + height, CornCropBlock.MAX_AGE);
				BlockPos.betweenClosed(0, 1, 0, 7, 3, 7).forEach(place -> helper.setBlock(place.immutable(), Blocks.AIR));
			});
		}

		sequence.thenExecuteAfter(5, () -> {
			Map<Integer, Integer> counts = new HashMap<>();

			for (int i = 0; i < 20; i++) {
				plant(helper, CornCropBlock.MAX_AGE);
				level.explode(null, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 1.5, 1.0F, Level.ExplosionInteraction.TNT);
				assertGone(helper, "After a blast");
				counts.merge(CoffeeTest.items(helper).getOrDefault(Corn.CORN, 0), 1, Integer::sum);
				CoffeeTest.clearItems(helper);
			}

			System.out.println("CORN blasts leave " + counts);
			helper.assertTrue(counts.keySet().stream().allMatch(count -> count <= 2), "A blast doubled it: " + counts);
		}).thenSucceed();
	}

	/** Players, and everything else that falls onto the field. */
	@GameTest
	public void isTrampledLikeWheat(GameTestHelper helper) {
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);

		for (int age : new int[] {0, 2, 5}) {
			plant(helper, age);
			helper.assertTrue(helper.getBlockState(PLACE).getCollisionShape(helper.getLevel(), helper.absolutePos(PLACE)).isEmpty() && (age < 3 || helper.getBlockState(PLACE.above()).getCollisionShape(helper.getLevel(), helper.absolutePos(PLACE.above())).isEmpty()), "One can't walk through it");

			for (int i = 0; i < 200 && helper.getBlockState(PLACE).is(Corn.CROP); i++) {
				BlockPos field = helper.absolutePos(PLACE.below());
				Blocks.FARMLAND.fallOn(helper.getLevel(), helper.getBlockState(PLACE.below()), field, player, 3.0);
			}

			helper.assertBlockPresent(Blocks.DIRT, PLACE.below());
			assertGone(helper, "On dirt");
			assertHarvest(helper, "After trampling", age);
		}

		CoffeeTest.leave(player);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void ravagersBreakIt(GameTestHelper helper) {
		plant(helper, CornCropBlock.MAX_AGE);
		Ravager ravager = helper.spawnWithNoFreeWill(EntityTypes.RAVAGER, PLACE);
		helper.startSequence().thenExecuteAfter(10, () -> {
			assertGone(helper, "Under a ravager");
			assertHarvest(helper, "Under a ravager", CornCropBlock.MAX_AGE);
			ravager.discard();
		}).thenSucceed();
	}

	/** Farmers keep to what they know. */
	@GameTest(maxTicks = 60)
	public void villagersDoNotWantIt(GameTestHelper helper) {
		Villager villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, PLACE);

		for (Item item : List.of(Corn.CORN, Corn.KERNELS, Corn.BUTTER, Corn.BUTTERED_BAG)) {
			helper.assertTrue(!villager.wantsToPickUp(helper.getLevel(), new ItemStack(item)), "They want " + item);
		}

		villager.discard();
		helper.succeed();
	}

	/** In a field of both, at the time of day when they work: they harvest the wheat and plant it again, and the corn beside it stays as it is. */
	@GameTest(maxTicks = 8000, environment = QualityOfLifeTests.WORK)
	public void farmersOnlyHarvestTheWheat(GameTestHelper helper) {
		List<BlockPos> wheat = new ArrayList<>();
		List<BlockPos> corn = new ArrayList<>();
		field(helper);

		for (BlockPos pos : BlockPos.betweenClosedStream(0, 1, 0, 7, 1, 7).map(BlockPos::immutable).toList()) {
			if (Math.min(pos.getX(), pos.getZ()) == 0 || Math.max(pos.getX(), pos.getZ()) == 7) {
				// Not on the field, because whoever jumps down from a composter tramples what is there.
				helper.setBlock(pos, pos.getX() == 3 ? Blocks.COMPOSTER : Blocks.GLASS);
				helper.setBlock(pos.above(), Blocks.GLASS);
			} else if ((pos.getX() + pos.getZ()) % 2 == 0) {
				helper.setBlock(pos, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, CropBlock.MAX_AGE));
				wheat.add(pos);
			} else {
				helper.setBlock(pos, crop(0));
				CornCropBlock.grow(helper.getLevel(), helper.absolutePos(pos), CornCropBlock.MAX_AGE);
				corn.add(pos);
			}
		}

		// Somebody has lost something there.
		helper.spawnItem(Corn.CORN, PLACE);
		helper.spawnItem(Corn.KERNELS, PLACE);
		List<Villager> farmers = List.of(helper.spawn(EntityTypes.VILLAGER, PLACE.north()), helper.spawn(EntityTypes.VILLAGER, PLACE.south()));
		Set<BlockPos> harvested = new HashSet<>();
		Set<BlockPos> reached = new HashSet<>();
		Map<BlockPos, String> gone = new LinkedHashMap<>();
		int[] ticks = {0};
		helper.onEachTick(() -> {
			wheat.stream().filter(pos -> !helper.getBlockState(pos).is(Blocks.WHEAT) || helper.getBlockState(pos).getValue(CropBlock.AGE) < CropBlock.MAX_AGE).forEach(harvested::add);
			corn.stream().filter(pos -> !gone.containsKey(pos) && !helper.getBlockState(pos).equals(crop(CornCropBlock.MAX_AGE))).forEach(pos -> gone.put(pos, "after " + helper.getTick() + " ticks there is " + helper.getBlockState(pos) + " on "
					+ helper.getBlockState(pos.below()) + ", and the farmers are at " + farmers.stream().map(farmer -> helper.relativeVec(farmer.position())).toList()));

			for (Villager farmer : farmers) {
				if (farmer.getVillagerData().profession().is(VillagerProfession.FARMER) && farmer.getBrain().isActive(Activity.WORK)) {
					// They harvest what is beside them.
					List<BlockPos> beside = corn.stream().filter(pos -> helper.absolutePos(pos).distChessboard(farmer.blockPosition()) <= 1).toList();
					reached.addAll(beside);
					ticks[0] += beside.isEmpty() ? 0 : 1;
				}
			}
		});
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!gone.isEmpty() || harvested.size() >= wheat.size() / 2 && reached.size() >= corn.size() / 2 && ticks[0] >= 4000,
				"They harvested " + harvested.size() + " of " + wheat.size() + " plants of wheat, and were beside " + reached.size() + " of " + corn.size() + " of corn for " + ticks[0] + " ticks")).thenExecute(() -> {
			System.out.println("CORN farmers harvested " + harvested.size() + " of " + wheat.size() + " plants of wheat after " + helper.getTick() + " ticks, and were beside " + reached.size() + " of " + corn.size() + " of corn for " + ticks[0] + " ticks");
			Map<Item, Integer> items = CoffeeTest.items(helper);
			farmers.forEach(Villager::discard);
			CoffeeTest.clearItems(helper);
			helper.assertTrue(gone.isEmpty(), "Corn is gone: " + gone + ", and on the field there is " + items);
			helper.assertTrue(items.getOrDefault(Corn.CORN, 0) == 1 && items.getOrDefault(Corn.KERNELS, 0) == 1, "On the field there is " + items);
		}).thenSucceed();
	}

	// Stalks

	private static BlockState stalks(boolean ears) {
		return Corn.STALKS.defaultBlockState().setValue(CornStalksBlock.EARS, ears);
	}

	/** Three on top of each other on grass. */
	private static void tower(GameTestHelper helper, BlockPos foot, boolean ears) {
		for (int i = 0; i < 3; i++) {
			helper.setBlock(foot.above(i), stalks(ears && i == 1));
		}

		CoffeeTest.clearItems(helper);
	}

	private static String parts(GameTestHelper helper, BlockPos foot) {
		StringBuilder parts = new StringBuilder();

		for (int i = 0; i < 4; i++) {
			BlockState state = helper.getBlockState(foot.above(i));
			parts.append(state.is(Corn.STALKS) ? state.getValue(CornStalksBlock.PART).getSerializedName().charAt(0) : '-').append(state.is(Corn.STALKS) && state.getValue(CornStalksBlock.EARS) ? "e" : "");
		}

		return parts.toString();
	}

	private static void assertParts(GameTestHelper helper, String when, String expected) {
		helper.assertTrue(parts(helper, PLACE).equals(expected), when + " there is " + parts(helper, PLACE) + " and not " + expected);
	}

	@GameTest(maxTicks = 60)
	public void stalksStandOnSoil(GameTestHelper helper) {
		CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);
		CoffeeTest.Reader player = CoffeeTest.player(helper, new ItemStack(Corn.STALKS_ITEM, 64));
		String[] expected = {"t---", "bt--", "bmt-", "bmt-"};

		for (int i = 0; i < 4; i++) {
			CoffeeTest.click(helper, player, PLACE.below().above(i));
			assertParts(helper, "After " + (i + 1), expected[i]);
		}

		helper.assertTrue(player.getMainHandItem().getCount() == 61, "It took " + player.getMainHandItem());

		for (Block block : List.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.PODZOL, Blocks.ROOTED_DIRT, Blocks.FARMLAND, Blocks.MOSS_BLOCK, Blocks.MUD)) {
			helper.setBlock(PLACE.west(2), Blocks.AIR);
			helper.setBlock(PLACE.west(2).below(), block);
			CoffeeTest.click(helper, player, PLACE.west(2).below());
			helper.assertTrue(helper.getBlockState(PLACE.west(2)).is(Corn.STALKS), "They don't stand on " + block);
		}

		for (Block block : List.of(Blocks.STONE, Blocks.SAND, Blocks.OAK_PLANKS, Blocks.DIRT_PATH)) {
			helper.setBlock(PLACE.west(2), Blocks.AIR);
			helper.setBlock(PLACE.west(2).below(), block);
			CoffeeTest.click(helper, player, PLACE.west(2).below());
			helper.assertTrue(helper.getBlockState(PLACE.west(2)).isAir(), "They stand on " + block);
		}

		// Stacking from above or from the side doesn't make them any higher.
		helper.setBlock(PLACE.north().above(3), Blocks.STONE);
		player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(PLACE.north().above(3))), Direction.SOUTH, helper.absolutePos(PLACE.north().above(3)), false));
		assertParts(helper, "From the side", "bmt-");
		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** The lower ones carry the upper ones. */
	@GameTest(maxTicks = 100)
	public void stalksFallTogether(GameTestHelper helper) {
		CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);
		ServerLevel level = helper.getLevel();
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		String[] left = {"----", "t---", "bt--"};
		var sequence = helper.startSequence();

		for (int i = 0; i < 3; i++) {
			int height = i;
			BlockPos pos = helper.absolutePos(PLACE.above(height));
			sequence = sequence.thenExecute(() -> {
				tower(helper, PLACE, true);
				assertParts(helper, "First", "bmet-");
				helper.assertTrue(helper.getBlockState(PLACE.above(height)).getDestroyProgress(player, level, pos) >= 1.0F, "They don't break at once");
				player.gameMode.destroyBlock(pos);
				assertParts(helper, "By hand at " + height, height == 2 ? "bte--" : left[height]);
				helper.assertTrue(CoffeeTest.items(helper).equals(height < 2 ? Map.of(Corn.CORN, 1) : Map.of()), "By hand at " + height + " there is " + CoffeeTest.items(helper));

				tower(helper, PLACE, true);
				level.destroyBlock(pos, true);
			}).thenExecuteAfter(5, () -> {
				assertParts(helper, "By the game at " + height, height == 2 ? "bte--" : left[height]);
				helper.assertTrue(CoffeeTest.items(helper).equals(height < 2 ? Map.of(Corn.CORN, 1) : Map.of()), "By the game at " + height + " there is " + CoffeeTest.items(helper));
				CoffeeTest.clearItems(helper);
			});
		}

		sequence.thenExecute(() -> {
			tower(helper, PLACE, true);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
			player.gameMode.destroyBlock(helper.absolutePos(PLACE));
			helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Corn.STALKS_ITEM, 3)), "With shears there is " + CoffeeTest.items(helper));
			ItemStack silk = new ItemStack(Items.DIAMOND_HOE);
			silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
			tower(helper, PLACE, true);
			player.setItemInHand(InteractionHand.MAIN_HAND, silk);
			player.gameMode.destroyBlock(helper.absolutePos(PLACE));
			helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Corn.STALKS_ITEM, 3)), "With silk touch there is " + CoffeeTest.items(helper));
			tower(helper, PLACE, true);
			helper.setBlock(PLACE.below(), Blocks.STONE);
		}).thenExecuteAfter(8, () -> {
			assertParts(helper, "On stone", "----");
			helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Corn.CORN, 1)), "On stone there is " + CoffeeTest.items(helper));
			helper.setBlock(PLACE.below(), Blocks.GRASS_BLOCK);
			tower(helper, PLACE, true);
			helper.setBlock(PLACE.west(), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
			helper.setBlock(PLACE.west(2), Blocks.REDSTONE_BLOCK);
		}).thenExecuteAfter(10, () -> {
			helper.assertTrue(!parts(helper, PLACE).contains("m") && !parts(helper, PLACE).contains("t"), "A piston left " + parts(helper, PLACE));
			helper.assertTrue(CoffeeTest.items(helper).equals(Map.of(Corn.CORN, 1)), "With a piston there is " + CoffeeTest.items(helper));
			helper.setBlock(PLACE.west(2), Blocks.AIR);
			helper.setBlock(PLACE.west(), Blocks.AIR);
			helper.setBlock(PLACE, Blocks.AIR);
			tower(helper, PLACE, true);
			level.explode(null, helper.absoluteVec(Vec3.atCenterOf(PLACE)).x, helper.absolutePos(PLACE).getY() + 0.5, helper.absoluteVec(Vec3.atCenterOf(PLACE)).z + 1.0, 1.0F, Level.ExplosionInteraction.TNT);
		}).thenExecuteAfter(8, () -> {
			assertParts(helper, "After a blast", "----");
			helper.assertTrue(CoffeeTest.items(helper).getOrDefault(Corn.CORN, 0) <= 1, "After a blast there is " + CoffeeTest.items(helper));
			CoffeeTest.clearItems(helper);
			CoffeeTest.leave(player);
		}).thenSucceed();
	}

	/** Neither on foot nor by a path, and nobody suffocates in it or comes into the world on it. */
	@GameTest
	public void nobodyGetsThroughStalks(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);

		for (int x = 0; x < 8; x++) {
			tower(helper, new BlockPos(x, 1, 3), x % 2 == 0);
		}

		BlockPos pos = helper.absolutePos(PLACE);
		BlockState state = helper.getBlockState(PLACE);
		AABB wall = state.getCollisionShape(level, pos).bounds();
		helper.assertTrue(wall.getXsize() == 1.0 && wall.getZsize() == 1.0 && wall.getYsize() > 0.99 && !state.isPathfindable(PathComputationType.LAND), "One can walk through it");
		helper.assertTrue(!state.isCollisionShapeFullBlock(level, pos), "The leaves are black in front of a full block");
		helper.assertTrue(!state.isSuffocating(level, pos) && !state.isRedstoneConductor(level, pos) && !state.isValidSpawn(level, pos, EntityTypes.ZOMBIE), "It is like a wall of stone");
		helper.assertTrue(!state.isFaceSturdy(level, pos, Direction.UP) && !state.isFaceSturdy(level, pos, Direction.NORTH), "Torches stick to it");
		Villager villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(3, 1, 1));
		villager.setOnGround(true);
		Path path = villager.getNavigation().createPath(helper.absolutePos(new BlockPos(3, 1, 6)), 0);
		helper.assertTrue(path == null || !path.canReach(), "A villager finds a way through it");
		helper.setBlock(new BlockPos(5, 1, 3), Blocks.AIR);
		helper.setBlock(new BlockPos(5, 2, 3), Blocks.AIR);
		path = villager.getNavigation().createPath(helper.absolutePos(new BlockPos(3, 1, 6)), 0);
		helper.assertTrue(path != null && path.canReach(), "A villager doesn't find the gap");
		villager.discard();

		// Against the wall, for real.
		CoffeeTest.Reader player = CoffeeTest.player(helper, ItemStack.EMPTY);
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 1.0, 2.0)), 0.0F, 0.0F);

		for (int i = 0; i < 20; i++) {
			player.move(MoverType.SELF, new Vec3(0.0, 0.0, 0.3));
		}

		helper.assertTrue(helper.relativeVec(player.position()).z < 2.8, "They walked into it, to " + helper.relativeVec(player.position()));
		CoffeeTest.leave(player);
		helper.succeed();
	}

	/** Water stops at it, and fire eats it like leaves. */
	@GameTest(maxTicks = 1200, environment = QualityOfLifeTests.ALONE)
	public void waterAndFireAtStalks(GameTestHelper helper) {
		CoffeeTest.ground(helper, Blocks.GRASS_BLOCK);

		for (int x = 0; x < 8; x++) {
			tower(helper, new BlockPos(x, 1, 3), false);
		}

		helper.setBlock(new BlockPos(3, 1, 1), Blocks.WATER);
		helper.startSequence().thenExecuteAfter(60, () -> {
			helper.assertBlockPresent(Blocks.WATER, new BlockPos(3, 1, 2));
			assertParts(helper, "Beside water", "bmt-");
			helper.assertTrue(helper.getBlockState(new BlockPos(3, 1, 4)).isAir(), "Water came through");
			helper.setBlock(new BlockPos(3, 1, 1), Blocks.AIR);
			BlockPos.betweenClosed(0, 1, 0, 7, 1, 2).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
			BlockPos.betweenClosed(0, 1, 5, 7, 1, 5).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.FIRE));
			BlockPos.betweenClosed(0, 1, 4, 7, 1, 4).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.FIRE));
		}).thenWaitUntil(() -> {
			long burned = BlockPos.betweenClosedStream(0, 1, 3, 7, 3, 3).filter(pos -> !helper.getBlockState(pos).is(Corn.STALKS)).count();
			helper.assertTrue(burned >= 8, "Only " + burned + " burned");
		}).thenExecute(() -> {
			System.out.println("CORN fire took " + helper.getTick() + " ticks");
			BlockPos.betweenClosed(-1, 1, -1, 8, 7, 8).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
			CoffeeTest.clearItems(helper);
		}).thenSucceed();
	}
}
