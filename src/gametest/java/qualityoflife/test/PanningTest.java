package qualityoflife.test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Deposit;
import qualityoflife.coffee.Metal;
import qualityoflife.coffee.PanItem;
import qualityoflife.coffee.PanMetal;

/** Sifting sand and gravel for gold and iron. */
public class PanningTest {
	static final BlockPos BLOCK = new BlockPos(3, 1, 3);
	static final BlockPos NEXT = new BlockPos(5, 1, 3);

	/** A hill of this block on stone, and someone who looks at it. */
	static CoffeeTest.Reader start(GameTestHelper helper, ResourceKey<Biome> biome, Block block) {
		CoffeeTest.setBiome(helper, biome);
		CoffeeTest.ground(helper, Blocks.STONE);
		helper.setBlock(BLOCK, block);
		CoffeeTest.Reader player = CoffeeTest.player(helper, new ItemStack(Coffee.PAN, 2));
		look(helper, player, BLOCK);
		return player;
	}

	static void look(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
		Vec3 way = helper.absoluteVec(Vec3.atCenterOf(pos)).subtract(player.getEyePosition());
		player.snapTo(player.position(), (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
	}

	static void hold(ServerPlayer player, int ticks) {
		for (int i = 0; i < ticks; i++) {
			player.doTick();
		}
	}

	private static @Nullable Deposit deposit(GameTestHelper helper) {
		return Deposit.at(helper.getLevel(), helper.absolutePos(BLOCK));
	}

	/** What lies in a pan. */
	static Map<Metal, Integer> metal(ItemStack pan) {
		PanMetal metal = pan.get(Coffee.PAN_METAL);
		return metal == null ? Map.of() : metal.pieces();
	}

	/** Does something where the block is in a river, and these biomes are this far away from it. The tests can be in a desert, so for that long everything else around is plains. */
	static void inRiver(GameTestHelper helper, Map<BlockPos, ResourceKey<Biome>> biomes, Runnable test) {
		ServerLevel level = helper.getLevel();
		Holder<Biome> plains = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
		Map<ChunkAccess, List<Holder<Biome>>> before = new HashMap<>();
		ChunkPos.rangeClosed(ChunkPos.containing(helper.absolutePos(BLOCK)), 5).map(pos -> level.getChunk(pos.x(), pos.z())).forEach(chunk -> {
			List<Holder<Biome>> there = new ArrayList<>();
			before.put(chunk, there);
			chunk.fillBiomesFromNoise((x, y, z) -> {
				there.add(chunk.getNoiseBiome(x, y, z));
				return plains;
			});
		});

		try {
			CoffeeTest.setBiome(helper, Biomes.RIVER);
			biomes.forEach((way, biome) -> setBiome(helper, way, biome));
			test.run();
		} finally {
			before.forEach((chunk, there) -> {
				Iterator<Holder<Biome>> next = there.iterator();
				chunk.fillBiomesFromNoise((x, y, z) -> next.next());
			});
		}
	}

	static void setBiome(GameTestHelper helper, BlockPos way, ResourceKey<Biome> biome) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(BLOCK).offset(way);
		// The command does not load it.
		level.getChunk(pos);
		CoffeeTest.command(helper, "fillbiome %1$d %2$d %3$d %1$d %2$d %3$d %4$s".formatted(pos.getX(), pos.getY(), pos.getZ(), biome.identifier()));
		helper.assertTrue(level.getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ())).is(biome),
				"There is no " + biome.identifier() + " " + way.toShortString() + " away");
	}

	/** A bed of this block below so much water, and someone who stands on it and looks at the same place as always. */
	static CoffeeTest.Reader startInWater(GameTestHelper helper, Block block, int depth) {
		CoffeeTest.Reader player = start(helper, Biomes.RIVER, block);
		BlockPos.betweenClosed(0, 1, 0, 7, 7, 7).forEach(pos -> {
			boolean wall = pos.getX() == 0 || pos.getX() == 7 || pos.getZ() == 0 || pos.getZ() == 7;
			helper.setBlock(pos.immutable(), pos.getY() > depth + 1 ? Blocks.AIR : wall ? Blocks.STONE : pos.getY() == 1 ? block : Blocks.WATER);
		});
		player.snapTo(helper.absoluteVec(new Vec3(3.5, 2.0, 1.5)));
		look(helper, player, BLOCK);
		return player;
	}

	static void empty(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 1, 0, 7, 7, 7).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.AIR));
	}

	static void end(GameTestHelper helper, ServerPlayer player) {
		player.level().getServer().getPlayerList().remove(player);
		helper.killAllEntitiesOfClass(ItemEntity.class);
		CoffeeTest.setBiome(helper, Biomes.PLAINS);
	}

	/** For each block about two seconds, one after the other without letting go. What they find stays in the pan. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void siftsWhileHeld(GameTestHelper helper) {
		for (ResourceKey<Biome> biome : List.of(Biomes.DESERT, Biomes.BADLANDS, Biomes.ERODED_BADLANDS, Biomes.WOODED_BADLANDS)) {
			for (Block block : List.of(Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL)) {
				CoffeeTest.Reader player = start(helper, biome, block);
				helper.setBlock(NEXT, block);
				Deposit deposit = deposit(helper);
				PanningLuck.find(helper.getLevel(), deposit, new Deposit.Find(Metal.GOLD_NUGGET, deposit.most));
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
				helper.assertTrue(player.isUsingItem(), "It stopped after something was found");
				helper.assertTrue(metal(player.getMainHandItem()).equals(Map.of(Metal.GOLD_NUGGET, 2 * deposit.most)), "There is " + metal(player.getMainHandItem()) + " in the pan");
				helper.assertTrue(player.getInventory().countItem(Coffee.PAN.asItem()) == 2 && !player.getMainHandItem().isDamaged(), "It took the pan");
				helper.assertTrue(CoffeeTest.items(helper).isEmpty(), "On the ground there are " + CoffeeTest.items(helper));
				end(helper, player);
			}
		}

		PanningLuck.end(helper.getLevel());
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
		for (ResourceKey<Biome> biome : List.of(Biomes.DESERT, Biomes.BADLANDS, Biomes.CHERRY_GROVE)) {
			Metal nugget = biome == Biomes.CHERRY_GROVE ? Metal.IRON_NUGGET : Metal.GOLD_NUGGET;

			for (Block block : List.of(Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL)) {
				for (int depth : List.of(0, 1, 3)) {
					inRiver(helper, Map.of(new BlockPos(0, 0, 16), biome), () -> {
						String place = block + " below " + depth + " blocks of water near " + biome.identifier();
						CoffeeTest.Reader player = startInWater(helper, block, depth);
						PanningLuck.find(helper.getLevel(), deposit(helper), new Deposit.Find(nugget, 1));
						CoffeeTest.click(helper, player, BLOCK);
						helper.assertTrue(player.isUsingItem() && player.getUseItem().is(Coffee.PAN.asItem()), "Nothing happens with " + place);
						hold(player, PanItem.SIFT_TICKS - 1);
						helper.assertBlockPresent(block, BLOCK);
						hold(player, 2);
						helper.assertTrue(!helper.getBlockState(BLOCK).is(block), "It did not sift " + place);
						helper.assertTrue(metal(player.getMainHandItem()).equals(Map.of(nugget, 1)), "From " + place + " there is " + metal(player.getMainHandItem()) + " in the pan");
						helper.assertTrue(player.getInventory().countItem(Coffee.PAN.asItem()) == 2, "It took the pan");
						helper.assertTrue(CoffeeTest.items(helper).isEmpty(), "On the ground there are " + CoffeeTest.items(helper));
						end(helper, player);
					});
				}
			}
		}

		PanningLuck.end(helper.getLevel());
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

	private static void assertRiver(GameTestHelper helper, Map<BlockPos, ResourceKey<Biome>> biomes, @Nullable Deposit expected) {
		inRiver(helper, biomes, () -> helper.assertTrue(deposit(helper) == expected, "With " + biomes + " around it a river has " + deposit(helper) + " and not " + expected));
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void nearestLandDecidesAboutRivers(GameTestHelper helper) {
		// In each ring, in different directions, next to it and far above it.
		for (BlockPos way : List.of(new BlockPos(8, 0, 0), new BlockPos(0, 0, -16), new BlockPos(-17, 0, 17), new BlockPos(0, 0, 32), new BlockPos(-32, 0, 0), new BlockPos(0, 64, 8), new BlockPos(32, 64, 0))) {
			assertRiver(helper, Map.of(way, Biomes.DESERT), Deposit.DESERT);
			assertRiver(helper, Map.of(way, Biomes.CHERRY_GROVE), Deposit.CHERRY_GROVE);
			assertRiver(helper, Map.of(way, Biomes.SAVANNA), null);

			for (ResourceKey<Biome> mesa : List.of(Biomes.BADLANDS, Biomes.WOODED_BADLANDS, Biomes.ERODED_BADLANDS)) {
				assertRiver(helper, Map.of(way, mesa), Deposit.MESA);
			}
		}

		// Iron comes from further away than gold.
		for (BlockPos way : List.of(new BlockPos(40, 0, 0), new BlockPos(0, 64, -48), new BlockPos(-40, 0, 40), new BlockPos(0, 0, 64), new BlockPos(-64, 64, 0))) {
			assertRiver(helper, Map.of(way, Biomes.CHERRY_GROVE), Deposit.CHERRY_GROVE);
			assertRiver(helper, Map.of(way, Biomes.DESERT), null);
			assertRiver(helper, Map.of(way, Biomes.BADLANDS), null);
		}

		BlockPos near = new BlockPos(8, 0, 0);
		BlockPos far = new BlockPos(16, 0, 0);
		BlockPos farOnTheOtherSide = new BlockPos(-16, 0, 0);
		Map<ResourceKey<Biome>, Deposit> lands = Map.of(Biomes.DESERT, Deposit.DESERT, Biomes.BADLANDS, Deposit.MESA, Biomes.CHERRY_GROVE, Deposit.CHERRY_GROVE);
		lands.forEach((land, deposit) -> lands.forEach((other, otherDeposit) -> {
			if (land != other) {
				assertRiver(helper, Map.of(near, land, far, other), deposit);
				assertRiver(helper, Map.of(far, land, farOnTheOtherSide, other), deposit.compareTo(otherDeposit) < 0 ? deposit : otherDeposit);
			}
		}));
		// A desert that is too far away for gold doesn't keep the iron away.
		assertRiver(helper, Map.of(new BlockPos(40, 0, 0), Biomes.DESERT, new BlockPos(-56, 0, 0), Biomes.CHERRY_GROVE), Deposit.CHERRY_GROVE);
		helper.assertTrue(List.of(Deposit.values()).equals(List.of(Deposit.MESA, Deposit.DESERT, Deposit.CHERRY_GROVE)), "The order is wrong");
		helper.succeed();
	}

	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void otherRiversHaveNothing(GameTestHelper helper) {
		BlockPos tooFar = new BlockPos(36, 0, 0);
		BlockPos tooFarForIron = new BlockPos(0, 0, 72);

		for (Map<BlockPos, ResourceKey<Biome>> biomes : List.<Map<BlockPos, ResourceKey<Biome>>>of(Map.of(), Map.of(tooFar, Biomes.BADLANDS, tooFar.multiply(-1), Biomes.DESERT, tooFarForIron, Biomes.CHERRY_GROVE))) {
			for (int depth : List.of(0, 1)) {
				inRiver(helper, biomes, () -> {
					helper.assertTrue(deposit(helper) == null, "There is something although there is only " + biomes);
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
				deposit(helper);
			}

			long each = (System.nanoTime() - time) / searches;
			System.out.println("COFFEE looking for a desert, a mesa or a cherry grove around a river takes " + each + " ns");
			helper.assertTrue(each < 200000, "It takes " + each + " ns");
		});
		empty(helper);
		helper.succeed();
	}

	/** How often there is something, and what. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void odds(GameTestHelper helper) {
		int blocks = 300000;
		RandomSource random = RandomSource.create(7);

		for (Deposit deposit : Deposit.values()) {
			Map<Deposit.Find, Integer> counts = new HashMap<>();
			int dustWithMetal = 0;

			for (int i = 0; i < blocks; i++) {
				List<Deposit.Find> finds = deposit.sift(random);
				finds.forEach(find -> counts.merge(find, 1, Integer::sum));
				dustWithMetal += finds.size() == 2 ? 1 : 0;
			}

			boolean iron = deposit == Deposit.CHERRY_GROVE;
			Metal nugget = iron ? Metal.IRON_NUGGET : Metal.GOLD_NUGGET;
			Metal ingot = iron ? Metal.IRON_INGOT : Metal.GOLD_INGOT;
			double one = counts.getOrDefault(new Deposit.Find(nugget, 1), 0) / (double) blocks;
			double two = counts.getOrDefault(new Deposit.Find(nugget, 2), 0) / (double) blocks;
			double ingots = counts.getOrDefault(new Deposit.Find(ingot, 1), 0) / (double) blocks;
			double dust = counts.getOrDefault(new Deposit.Find(Metal.FERRITE_DUST, 1), 0) / (double) blocks;
			System.out.println("COFFEE of " + blocks + " blocks of " + deposit + " " + counts + ", " + dustWithMetal + " times dust and metal together");
			helper.assertTrue(Math.abs(ingots - 1.0 / 300.0) < 0.0006, "An ingot is in " + ingots);
			helper.assertTrue(Math.abs(one + two - (deposit == Deposit.DESERT ? 1.0 / 8.0 : 1.0 / 4.0)) < 0.005, "Nuggets are in " + (one + two));
			helper.assertTrue(deposit == Deposit.DESERT ? two == 0.0 : Math.abs(one - two) < 0.005, one + " times one and " + two + " times two");
			helper.assertTrue(iron ? Math.abs(dust - 0.1) < 0.003 && Math.abs(dustWithMetal / (double) blocks - 0.0253) < 0.002 : dust == 0.0, "Dust is in " + dust + ", with metal " + dustWithMetal);
			helper.assertTrue(counts.size() == (deposit == Deposit.DESERT ? 2 : iron ? 4 : 3), "There is something else in " + counts);
		}

		helper.succeed();
	}

	/** Real luck, and really out of the ground. */
	@GameTest(environment = QualityOfLifeTests.ALONE)
	public void findsSomething(GameTestHelper helper) {
		digsUp(helper, Biomes.BADLANDS, Metal.GOLD_NUGGET);
		inRiver(helper, Map.of(new BlockPos(0, 0, 24), Biomes.BADLANDS), () -> digsUp(helper, Biomes.RIVER, Metal.GOLD_NUGGET));
		inRiver(helper, Map.of(new BlockPos(0, 64, 40), Biomes.CHERRY_GROVE), () -> digsUp(helper, Biomes.RIVER, Metal.IRON_NUGGET));
		helper.succeed();
	}

	private static void digsUp(GameTestHelper helper, ResourceKey<Biome> biome, Metal nugget) {
		CoffeeTest.Reader player = start(helper, biome, Blocks.GRAVEL);
		CoffeeTest.click(helper, player, BLOCK);

		for (int i = 0; i < 80; i++) {
			hold(player, PanItem.SIFT_TICKS + 2);
			helper.assertBlockPresent(Blocks.AIR, BLOCK);
			helper.setBlock(BLOCK, Blocks.GRAVEL);
		}

		Map<Metal, Integer> found = metal(player.getMainHandItem());
		System.out.println("COFFEE 80 blocks of gravel in " + biome.identifier() + " gave " + found);
		helper.assertTrue(CoffeeTest.items(helper).isEmpty(), "On the ground there are " + CoffeeTest.items(helper));
		end(helper, player);
		helper.assertTrue(found.getOrDefault(nugget, 0) >= 5 && found.getOrDefault(nugget, 0) <= 64, "80 blocks gave " + found);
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

		// There is no iron in the groves themselves.
		for (ResourceKey<Biome> biome : List.of(Biomes.BEACH, Biomes.PLAINS, Biomes.SAVANNA, Biomes.CHERRY_GROVE)) {
			player = start(helper, biome, Blocks.SAND);
			helper.setBlock(BLOCK.above(), Blocks.AIR);
			CoffeeTest.click(helper, player, BLOCK);
			helper.assertTrue(!player.isUsingItem(), "There is something in " + biome.identifier());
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
		PanningLuck.refuse(true);

		try {
			hold(player, 2 * PanItem.SIFT_TICKS);
			helper.assertBlockPresent(Blocks.SAND, BLOCK);
			helper.assertTrue(metal(player.getMainHandItem()).isEmpty() && player.message == null, "They found something on protected land");
		} finally {
			PanningLuck.end(helper.getLevel());
		}

		hold(player, PanItem.SIFT_TICKS + 1);
		helper.assertBlockPresent(Blocks.AIR, BLOCK);
		helper.assertTrue(player.getInventory().countItem(Coffee.PAN.asItem()) == 2, "Creative mode took the pan");
		end(helper, player);
		helper.succeed();
	}
}
