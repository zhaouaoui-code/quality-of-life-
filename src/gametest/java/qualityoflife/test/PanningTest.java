package qualityoflife.test;

import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.PanItem;

/** Sifting sand and gravel for gold. */
public class PanningTest {
	private static final BlockPos BLOCK = new BlockPos(3, 1, 3);
	private static final BlockPos NEXT = new BlockPos(5, 1, 3);

	/** A hill of this block on stone, and someone who looks at it. */
	private static CoffeeTest.Reader start(GameTestHelper helper, ResourceKey<Biome> biome, Block block) {
		CoffeeTest.setBiome(helper, biome);
		CoffeeTest.ground(helper, Blocks.STONE);
		helper.setBlock(BLOCK, block);
		CoffeeTest.Reader player = CoffeeTest.player(helper, new ItemStack(Coffee.PAN, 2));
		look(helper, player, BLOCK);
		return player;
	}

	private static void look(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
		Vec3 way = helper.absoluteVec(Vec3.atCenterOf(pos)).subtract(player.getEyePosition());
		player.snapTo(player.position(), (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
	}

	private static void hold(ServerPlayer player, int ticks) {
		for (int i = 0; i < ticks; i++) {
			player.doTick();
		}
	}

	private static int odds(GameTestHelper helper) {
		return PanItem.goldOdds(helper.getLevel(), helper.absolutePos(BLOCK));
	}

	/** Does something where the block is in a river, and these biomes are this far away from it. */
	private static void inRiver(GameTestHelper helper, Map<BlockPos, ResourceKey<Biome>> biomes, Runnable test) {
		try {
			CoffeeTest.setBiome(helper, Biomes.RIVER);
			biomes.forEach((way, biome) -> setBiome(helper, way, biome));
			test.run();
		} finally {
			biomes.keySet().forEach(way -> setBiome(helper, way, Biomes.PLAINS));
			CoffeeTest.setBiome(helper, Biomes.PLAINS);
		}
	}

	private static void setBiome(GameTestHelper helper, BlockPos way, ResourceKey<Biome> biome) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(BLOCK).offset(way);
		// The command does not load it.
		level.getChunk(pos);
		CoffeeTest.command(helper, "fillbiome %1$d %2$d %3$d %1$d %2$d %3$d %4$s".formatted(pos.getX(), pos.getY(), pos.getZ(), biome.identifier()));
		helper.assertTrue(level.getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ())).is(biome),
				"There is no " + biome.identifier() + " " + way.toShortString() + " away");
	}

	/** A bed of this block below so much water, and someone who stands on it and looks at the same place as always. */
	private static CoffeeTest.Reader startInWater(GameTestHelper helper, Block block, int depth) {
		CoffeeTest.Reader player = start(helper, Biomes.RIVER, block);
		BlockPos.betweenClosed(0, 1, 0, 7, 7, 7).forEach(pos -> {
			boolean wall = pos.getX() == 0 || pos.getX() == 7 || pos.getZ() == 0 || pos.getZ() == 7;
			helper.setBlock(pos.immutable(), pos.getY() > depth + 1 ? Blocks.AIR : wall ? Blocks.STONE : pos.getY() == 1 ? block : Blocks.WATER);
		});
		player.snapTo(helper.absoluteVec(new Vec3(3.5, 2.0, 1.5)));
		look(helper, player, BLOCK);
		return player;
	}

	private static void empty(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 1, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
	}

	private static void end(GameTestHelper helper, ServerPlayer player) {
		player.level().getServer().getPlayerList().remove(player);
		helper.killAllEntitiesOfClass(ItemEntity.class);
		CoffeeTest.setBiome(helper, Biomes.PLAINS);
	}

	/** For each block about two seconds, one after the other without letting go. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void siftsWhileHeld(GameTestHelper helper) {
		for (ResourceKey<Biome> biome : List.of(Biomes.DESERT, Biomes.BADLANDS, Biomes.ERODED_BADLANDS, Biomes.WOODED_BADLANDS)) {
			for (Block block : List.of(Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL)) {
				CoffeeTest.Reader player = start(helper, biome, block);
				helper.setBlock(NEXT, block);
				CoffeeTest.click(helper, player, BLOCK);
				helper.assertTrue(player.isUsingItem() && player.getUseItem().is(Coffee.PAN.asItem()), "Nothing happens with " + block + " in " + biome.identifier());
				hold(player, PanItem.SIFT_TICKS - 1);
				helper.assertBlockPresent(block, BLOCK);
				hold(player, 2);
				helper.assertBlockPresent(Blocks.AIR, BLOCK);
				helper.assertTrue(player.isUsingItem(), "It stopped after a block");
				look(helper, player, NEXT);
				hold(player, PanItem.SIFT_TICKS - 1);
				helper.assertBlockPresent(block, NEXT);
				hold(player, 3);
				helper.assertBlockPresent(Blocks.AIR, NEXT);
				helper.assertTrue(player.getMainHandItem().getCount() == 2 && !player.getMainHandItem().isDamaged(), "It took the pan");
				helper.assertTrue(CoffeeTest.items(helper).keySet().stream().allMatch(item -> item == Items.GOLD_NUGGET), "There are " + CoffeeTest.items(helper));
				end(helper, player);
			}
		}

		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void startsOver(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper, Biomes.DESERT, Blocks.SAND);
		helper.setBlock(NEXT, Blocks.SAND);
		CoffeeTest.click(helper, player, BLOCK);
		hold(player, 30);
		player.releaseUsingItem();
		CoffeeTest.click(helper, player, BLOCK);
		hold(player, 30);
		helper.assertBlockPresent(Blocks.SAND, BLOCK);
		look(helper, player, NEXT);
		hold(player, 2);
		look(helper, player, BLOCK);
		hold(player, 30);
		helper.assertBlockPresent(Blocks.SAND, BLOCK);
		// At the sky and back.
		player.snapTo(player.position(), 0.0F, -90.0F);
		hold(player, 2);
		look(helper, player, BLOCK);
		hold(player, 30);
		helper.assertBlockPresent(Blocks.SAND, BLOCK);
		hold(player, 15);
		helper.assertBlockPresent(Blocks.AIR, BLOCK);
		end(helper, player);
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void siftsInRivers(GameTestHelper helper) {
		for (ResourceKey<Biome> biome : List.of(Biomes.DESERT, Biomes.BADLANDS)) {
			for (Block block : List.of(Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL)) {
				for (int depth : List.of(0, 1, 3)) {
					inRiver(helper, Map.of(new BlockPos(0, 0, 16), biome), () -> {
						String place = block + " below " + depth + " blocks of water near " + biome.identifier();
						CoffeeTest.Reader player = startInWater(helper, block, depth);
						CoffeeTest.click(helper, player, BLOCK);
						helper.assertTrue(player.isUsingItem() && player.getUseItem().is(Coffee.PAN.asItem()), "Nothing happens with " + place);
						hold(player, PanItem.SIFT_TICKS - 1);
						helper.assertBlockPresent(block, BLOCK);
						hold(player, 2);
						helper.assertTrue(!helper.getBlockState(BLOCK).is(block), "It did not sift " + place);
						helper.assertTrue(player.getMainHandItem().getCount() == 2, "It took the pan");
						helper.assertTrue(CoffeeTest.items(helper).keySet().stream().allMatch(item -> item == Items.GOLD_NUGGET), "There are " + CoffeeTest.items(helper));
						end(helper, player);
					});
				}
			}
		}

		empty(helper);
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void waterFlowsBack(GameTestHelper helper) {
		inRiver(helper, Map.of(new BlockPos(0, 0, 16), Biomes.BADLANDS), () -> {
			CoffeeTest.Reader player = startInWater(helper, Blocks.SAND, 2);
			CoffeeTest.click(helper, player, BLOCK);
			hold(player, PanItem.SIFT_TICKS + 1);
			helper.assertBlockPresent(Blocks.AIR, BLOCK);
			end(helper, player);
		});
		helper.runAfterDelay(20, () -> {
			FluidState water = helper.getBlockState(BLOCK).getFluidState();
			System.out.println("COFFEE where the sand was there is " + water);
			helper.assertTrue(helper.getBlockState(BLOCK).is(Blocks.WATER) && water.getHeight(helper.getLevel(), helper.absolutePos(BLOCK)) == 1.0F, "There is " + helper.getBlockState(BLOCK));
			BlockPos.betweenClosed(1, 2, 1, 6, 3, 6).forEach(pos -> helper.assertTrue(helper.getBlockState(pos).getFluidState().isSource(), "The river lost water at " + pos.toShortString()));
			empty(helper);
			helper.succeed();
		});
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void nearestLandDecidesAboutRivers(GameTestHelper helper) {
		// In each ring, in different directions, next to it and far above it.
		for (BlockPos way : List.of(new BlockPos(8, 0, 0), new BlockPos(0, 0, -16), new BlockPos(-17, 0, 17), new BlockPos(0, 0, 32), new BlockPos(-32, 0, 0), new BlockPos(0, 64, 8), new BlockPos(32, 64, 0))) {
			Map.of(Biomes.DESERT, 8, Biomes.BADLANDS, 4, Biomes.WOODED_BADLANDS, 4, Biomes.ERODED_BADLANDS, 4, Biomes.SAVANNA, 0, Biomes.BEACH, 0).forEach((biome, odds) ->
					inRiver(helper, Map.of(way, biome), () -> helper.assertTrue(odds(helper) == odds, biome.identifier() + " " + way.toShortString() + " away gives a river " + odds(helper))));
		}

		BlockPos near = new BlockPos(8, 0, 0);
		BlockPos far = new BlockPos(16, 0, 0);
		BlockPos farOnTheOtherSide = new BlockPos(-16, 0, 0);
		inRiver(helper, Map.of(near, Biomes.DESERT, far, Biomes.BADLANDS), () -> helper.assertTrue(odds(helper) == 8, "The mesa is further away"));
		inRiver(helper, Map.of(near, Biomes.BADLANDS, far, Biomes.DESERT), () -> helper.assertTrue(odds(helper) == 4, "The desert is further away"));
		inRiver(helper, Map.of(far, Biomes.DESERT, farOnTheOtherSide, Biomes.BADLANDS), () -> helper.assertTrue(odds(helper) == 4, "The mesa is as near as the desert"));
		inRiver(helper, Map.of(far, Biomes.BADLANDS, farOnTheOtherSide, Biomes.DESERT), () -> helper.assertTrue(odds(helper) == 4, "The mesa is as near as the desert"));
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void otherRiversHaveNoGold(GameTestHelper helper) {
		BlockPos tooFar = new BlockPos(36, 0, 0);

		for (Map<BlockPos, ResourceKey<Biome>> biomes : List.<Map<BlockPos, ResourceKey<Biome>>>of(Map.of(), Map.of(tooFar, Biomes.BADLANDS, tooFar.multiply(-1), Biomes.DESERT))) {
			for (int depth : List.of(0, 1)) {
				inRiver(helper, biomes, () -> {
					helper.assertTrue(odds(helper) == 0, "There is gold although there is only " + biomes);
					CoffeeTest.Reader player = startInWater(helper, Blocks.SAND, depth);
					CoffeeTest.click(helper, player, BLOCK);
					helper.assertTrue(!player.isUsingItem(), "They sift although there is only " + biomes);
					helper.assertBlockPresent(Coffee.PAN, BLOCK.above());
					helper.assertTrue(player.getMainHandItem().getCount() == 1, "It did not take the pan");
					end(helper, player);
				});
			}
		}

		// The longest search is the one that finds nothing.
		inRiver(helper, Map.of(), () -> {
			int searches = 20000;
			long time = System.nanoTime();

			for (int i = 0; i < searches; i++) {
				odds(helper);
			}

			long each = (System.nanoTime() - time) / searches;
			System.out.println("COFFEE looking for a desert or a mesa around a river takes " + each + " ns");
			helper.assertTrue(each < 200000, "It takes " + each + " ns");
		});
		empty(helper);
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void findsGold(GameTestHelper helper) {
		RandomSource random = RandomSource.create(7);

		for (Map.Entry<ResourceKey<Biome>, Integer> entry : Map.of(Biomes.DESERT, 8, Biomes.BADLANDS, 4, Biomes.WOODED_BADLANDS, 4, Biomes.ERODED_BADLANDS, 4).entrySet()) {
			CoffeeTest.setBiome(helper, entry.getKey());
			findsGold(helper, random, entry.getKey().identifier().toString(), entry.getValue());
			inRiver(helper, Map.of(new BlockPos(0, 0, 24), entry.getKey()), () -> findsGold(helper, random, "a river near " + entry.getKey().identifier(), entry.getValue()));
		}

		// And really out of the ground.
		digsUpGold(helper, Biomes.BADLANDS);
		inRiver(helper, Map.of(new BlockPos(0, 0, 24), Biomes.BADLANDS), () -> digsUpGold(helper, Biomes.RIVER));
		helper.succeed();
	}

	private static void findsGold(GameTestHelper helper, RandomSource random, String place, int expected) {
		int odds = odds(helper);
		int[] found = new int[3];

		for (int i = 0; i < 80000; i++) {
			found[PanItem.findGold(odds, random)]++;
		}

		double share = (found[1] + found[2]) / 80000.0;
		System.out.println("COFFEE 80000 blocks of " + place + " have gold in " + share + " of them, " + found[1] + " times one and " + found[2] + " times two nuggets");
		helper.assertTrue(Math.abs(share - 1.0 / expected) < 0.01, "It is in " + share);
		helper.assertTrue(expected == 8 ? found[2] == 0 : Math.abs(found[1] - found[2]) < 1000, found[1] + " times one and " + found[2] + " times two");
	}

	private static void digsUpGold(GameTestHelper helper, ResourceKey<Biome> biome) {
		CoffeeTest.Reader player = start(helper, biome, Blocks.RED_SAND);
		CoffeeTest.click(helper, player, BLOCK);

		for (int i = 0; i < 80; i++) {
			hold(player, PanItem.SIFT_TICKS + 2);
			helper.assertBlockPresent(Blocks.AIR, BLOCK);
			helper.setBlock(BLOCK, Blocks.RED_SAND);
		}

		int nuggets = CoffeeTest.items(helper).getOrDefault(Items.GOLD_NUGGET, 0) + player.getInventory().countItem(Items.GOLD_NUGGET);
		System.out.println("COFFEE 80 blocks of red sand in " + biome.identifier() + " gave " + nuggets + " nuggets");
		end(helper, player);
		helper.assertTrue(nuggets >= 5 && nuggets <= 80, "80 blocks gave " + nuggets);
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void placesItOtherwise(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper, Biomes.DESERT, Blocks.SAND);
		player.setShiftKeyDown(true);
		CoffeeTest.click(helper, player, BLOCK);
		helper.assertTrue(!player.isUsingItem(), "Sneaking sifts");
		helper.assertBlockPresent(Coffee.PAN, BLOCK.above());
		player.setShiftKeyDown(false);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Coffee.PAN));
		helper.setBlock(BLOCK, Blocks.SANDSTONE);
		helper.setBlock(BLOCK.above(), Blocks.AIR);
		CoffeeTest.click(helper, player, BLOCK);
		helper.assertBlockPresent(Coffee.PAN, BLOCK.above());
		end(helper, player);

		for (ResourceKey<Biome> biome : List.of(Biomes.BEACH, Biomes.PLAINS, Biomes.SAVANNA)) {
			player = start(helper, biome, Blocks.SAND);
			helper.setBlock(BLOCK.above(), Blocks.AIR);
			CoffeeTest.click(helper, player, BLOCK);
			helper.assertTrue(!player.isUsingItem(), "There is gold in " + biome.identifier());
			helper.assertBlockPresent(Coffee.PAN, BLOCK.above());
			end(helper, player);
		}

		inRiver(helper, Map.of(new BlockPos(0, 0, 16), Biomes.BADLANDS), () -> {
			CoffeeTest.Reader wader = startInWater(helper, Blocks.SAND, 1);
			wader.setShiftKeyDown(true);
			CoffeeTest.click(helper, wader, BLOCK);
			helper.assertTrue(!wader.isUsingItem(), "Sneaking sifts in rivers");
			helper.assertBlockPresent(Coffee.PAN, BLOCK.above());
			end(helper, wader);
		});
		empty(helper);
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void onlyThoseWhoMayDig(GameTestHelper helper) {
		CoffeeTest.Reader player = start(helper, Biomes.DESERT, Blocks.SAND);
		player.setGameMode(GameType.ADVENTURE);
		CoffeeTest.click(helper, player, BLOCK);
		hold(player, 60);
		helper.assertBlockPresent(Blocks.SAND, BLOCK);
		helper.assertBlockPresent(Blocks.AIR, BLOCK.above());

		player.setGameMode(GameType.CREATIVE);
		CoffeeTest.click(helper, player, BLOCK);
		hold(player, 20);
		// The world border and the protected spawn of a server are the same question for the game.
		WorldBorder border = helper.getLevel().getWorldBorder();
		double x = border.getCenterX();
		double z = border.getCenterZ();
		double size = border.getSize();
		Vec3 corner = helper.absoluteVec(new Vec3(-20.0, 0.0, -20.0));
		border.setCenter(corner.x, corner.z);
		border.setSize(4.0);

		try {
			hold(player, 60);
			helper.assertBlockPresent(Blocks.SAND, BLOCK);
		} finally {
			border.setCenter(x, z);
			border.setSize(size);
		}

		helper.assertTrue(player.isUsingItem(), "It stopped");
		hold(player, PanItem.SIFT_TICKS + 1);
		helper.assertBlockPresent(Blocks.AIR, BLOCK);
		helper.assertTrue(player.getMainHandItem().getCount() == 2, "Creative mode took the pan");
		end(helper, player);
		helper.succeed();
	}
}
