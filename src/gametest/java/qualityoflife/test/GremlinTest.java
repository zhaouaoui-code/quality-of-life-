package qualityoflife.test;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import qualityoflife.gremlin.Gremlin;
import qualityoflife.gremlin.GremlinGlowBlock;
import qualityoflife.gremlin.GremlinSpawner;
import qualityoflife.gremlin.GremlinType;
import qualityoflife.gremlin.Gremlins;

public class GremlinTest {
	private static final BlockPos SPOT = new BlockPos(2, 2, 2);

	private record Drop(Item item, int least, int most) {
	}

	private static Drop drop(GremlinType type) {
		return switch (type) {
			case COAL -> new Drop(Items.COAL, 2, 2);
			case COPPER -> new Drop(Items.RAW_COPPER, 2, 2);
			case IRON -> new Drop(Items.RAW_IRON, 1, 2);
			case GOLD -> new Drop(Items.RAW_GOLD, 1, 2);
			case REDSTONE -> new Drop(Items.REDSTONE, 1, 2);
			case LAPIS -> new Drop(Items.LAPIS_LAZULI, 1, 2);
			case EMERALD -> new Drop(Items.EMERALD, 1, 2);
			case DIAMOND -> new Drop(Items.DIAMOND, 1, 2);
			case AMETHYST -> new Drop(Items.AMETHYST_SHARD, 1, 2);
			case NETHER_GOLD -> new Drop(Items.GOLD_NUGGET, 1, 9);
			case NETHER_QUARTZ -> new Drop(Items.QUARTZ, 1, 2);
			case ANCIENT_DEBRIS -> new Drop(Items.ANCIENT_DEBRIS, 1, 2);
		};
	}

	private static void floor(GameTestHelper helper, Block block) {
		BlockPos.betweenClosed(0, 1, 0, 7, 1, 7).forEach(pos -> helper.setBlock(pos, block));
	}

	/** As from a spawn egg. */
	private static Gremlin spawn(GameTestHelper helper, GremlinType type, BlockPos pos) {
		Gremlin gremlin = Gremlins.TYPES.get(type).spawn(helper.getLevel(), helper.absolutePos(pos), EntitySpawnReason.SPAWN_ITEM_USE);
		gremlin.setNoAi(true);
		return gremlin;
	}

	private static boolean glows(GameTestHelper helper, BlockPos pos) {
		return helper.getBlockState(pos).is(Gremlins.GLOW);
	}

	@GameTest
	public void gremlinsDropTheirOre(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		ServerLevel level = helper.getLevel();

		for (GremlinType type : GremlinType.values()) {
			Drop drop = drop(type);
			int least = Integer.MAX_VALUE;
			int most = 0;

			for (int i = 0; i < 120; i++) {
				Gremlin gremlin = spawn(helper, type, SPOT);
				gremlin.kill(level);
				List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, gremlin.getBoundingBox().inflate(2.0));
				helper.assertTrue(items.stream().allMatch(item -> item.getItem().is(drop.item)), type + " drops " + items);
				int count = items.stream().mapToInt(item -> item.getItem().getCount()).sum();
				least = Math.min(least, count);
				most = Math.max(most, count);
				items.forEach(ItemEntity::discard);
				gremlin.discard();
			}

			helper.assertTrue(least == drop.least && most == drop.most, type + " drops " + least + " to " + most);
		}

		helper.succeed();
	}

	/** Those from the Overworld are made of what they stand on, and stay like that. */
	@GameTest
	public void deepslateGremlinsLookDifferent(GameTestHelper helper) {
		for (GremlinType type : GremlinType.values()) {
			floor(helper, Blocks.STONE);
			helper.assertTrue(!spawn(helper, type, SPOT).isDeepslate(), type + " should not be made of deepslate on stone");
			floor(helper, Blocks.DEEPSLATE);
			Gremlin gremlin = spawn(helper, type, SPOT);
			helper.assertTrue(gremlin.isDeepslate() == type.canBeDeepslate(), type + " on deepslate");
			helper.assertTrue(reload(helper, gremlin).isDeepslate() == gremlin.isDeepslate(), type + " after saving");
			helper.assertTrue(gremlin.fireImmune() == (type.home == GremlinType.Home.NETHER), type + " in fire");
		}

		helper.succeed();
	}

	@GameTest(maxTicks = 80)
	public void lightFollowsAGremlin(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos there = SPOT.offset(3, 0, 3);
		Gremlin[] gremlin = {spawn(helper, GremlinType.COPPER, SPOT)};
		helper.startSequence().thenIdle(12).thenExecute(() -> {
			helper.assertTrue(glows(helper, SPOT), "No light at the gremlin");
			helper.assertTrue(helper.getLevel().getBlockState(helper.absolutePos(SPOT)).getLightEmission() == GremlinGlowBlock.LIGHT, "Wrong light");
			gremlin[0].snapTo(helper.absoluteVec(Vec3.atBottomCenterOf(there)));
		}).thenIdle(8).thenExecute(() -> {
			helper.assertTrue(glows(helper, there), "The light does not follow");
			helper.assertBlockPresent(Blocks.AIR, SPOT);
			gremlin[0].kill(helper.getLevel());
		}).thenIdle(8).thenExecute(() -> {
			helper.assertBlockPresent(Blocks.AIR, there);
			helper.assertTrue(BlockPos.betweenClosedStream(0, 0, 0, 7, 7, 7).noneMatch(pos -> glows(helper, pos)), "Light stayed behind");
		}).thenSucceed();
	}

	/** Everything can be built where it shines, and nothing disappears for it. Where a plant or water is, the light is above it. */
	@GameTest(maxTicks = 40)
	public void lightTakesNoSpace(GameTestHelper helper) {
		floor(helper, Blocks.GRASS_BLOCK);
		BlockPos forgotten = new BlockPos(7, 2, 0);
		helper.setBlock(forgotten, Gremlins.GLOW);
		helper.assertTrue(helper.getBlockState(forgotten).canBeReplaced(), "The light is in the way");
		List<Block> blocks = List.of(Blocks.TORCH, Blocks.RAIL, Blocks.SHORT_GRASS, Blocks.STONE_PRESSURE_PLATE, Blocks.SNOW, Blocks.MOSS_CARPET, Blocks.WATER);
		Map<BlockPos, Block> places = new HashMap<>();

		for (int i = 0; i < blocks.size(); i++) {
			BlockPos pos = new BlockPos(1 + i % 4 * 2, 2, 3 + i / 4 * 3);

			if (blocks.get(i) == Blocks.WATER) {
				Direction.Plane.HORIZONTAL.forEach(side -> helper.setBlock(pos.relative(side), Blocks.STONE));
			}

			helper.setBlock(pos, blocks.get(i));
			places.put(pos, blocks.get(i));
			spawn(helper, GremlinType.IRON, pos).setNoGravity(true);
		}

		helper.startSequence().thenIdle(12).thenExecute(() -> {
			helper.assertBlockPresent(Blocks.AIR, forgotten);
			places.forEach((pos, block) -> {
				helper.assertBlockPresent(block, pos);
				helper.assertTrue(glows(helper, pos.above()), "No light above " + block);
			});
		}).thenSucceed();
	}

	/** Water flows on as if there was no light. */
	@GameTest(maxTicks = 80)
	public void waterFlowsThroughLight(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos.betweenClosed(0, 2, 2, 7, 2, 4).forEach(pos -> helper.setBlock(pos, pos.getZ() == 3 && pos.getX() > 0 && pos.getX() < 7 ? Blocks.AIR : Blocks.STONE));
		spawn(helper, GremlinType.COAL, new BlockPos(3, 2, 3));
		helper.startSequence().thenIdle(8).thenExecute(() -> {
			helper.assertTrue(glows(helper, new BlockPos(3, 2, 3)), "No light in the channel");
			helper.setBlock(new BlockPos(1, 2, 3), Blocks.WATER);
		}).thenIdle(50).thenExecute(() -> {
			for (int x = 1; x < 7; x++) {
				helper.assertBlockPresent(Blocks.WATER, new BlockPos(x, 2, 3));
			}
		}).thenSucceed();
	}

	/** Where no block is far and wide, the game takes shortcuts with air. */
	@GameTest(maxTicks = 80)
	public void lightWorksInEmptyAir(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// The lowest layer of a cube of 16 blocks that has nothing in it.
		BlockPos pos = helper.absolutePos(SPOT).atY(240);
		Gremlin gremlin = Gremlins.TYPES.get(GremlinType.GOLD).spawn(level, pos, EntitySpawnReason.SPAWN_ITEM_USE);
		gremlin.setNoAi(true);
		gremlin.setNoGravity(true);
		gremlin.snapTo(Vec3.atBottomCenterOf(pos));
		helper.startSequence().thenIdle(12).thenExecute(() -> {
			helper.assertTrue(level.getBlockState(pos).is(Gremlins.GLOW), "No light in the air");
			helper.assertTrue(level.getBrightness(LightLayer.BLOCK, pos) == GremlinGlowBlock.LIGHT, "It is " + level.getBrightness(LightLayer.BLOCK, pos) + " bright");
			gremlin.discard();
		}).thenIdle(12).thenExecute(() -> {
			helper.assertTrue(level.getBlockState(pos).is(Blocks.AIR), "The light stayed");
			helper.assertTrue(level.getBrightness(LightLayer.BLOCK, pos) == 0, "It is still bright");
		}).thenSucceed();
	}

	/** Those that someone keeps are not removed when nobody is around, also right after loading. */
	@GameTest
	public void keptGremlinsStay(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Gremlin gremlin = spawn(helper, GremlinType.LAPIS, SPOT);
		helper.assertTrue(gremlin.removeWhenFarAway(200.0 * 200.0), "A wild one should not stay forever");
		helper.setBlock(SPOT.east(2), Blocks.OAK_FENCE);
		gremlin.setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(helper.getLevel(), helper.absolutePos(SPOT.east(2))), true);
		helper.assertTrue(!gremlin.removeWhenFarAway(200.0 * 200.0), "On a lead it should stay");
		Gremlin loaded = reload(helper, gremlin);
		helper.assertTrue(!loaded.removeWhenFarAway(200.0 * 200.0), "On a lead it should stay after loading");
		helper.succeed();
	}

	private static Gremlin reload(GameTestHelper helper, Gremlin gremlin) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		gremlin.saveWithoutId(output);
		Gremlin loaded = Gremlins.TYPES.get(gremlin.ore).create(helper.getLevel(), EntitySpawnReason.LOAD);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), output.buildResult()));
		return loaded;
	}

	/** Out of 20000 at every height. */
	private static Map<GremlinType, Integer> pick(int y, boolean isNether, boolean isMountain) {
		Map<GremlinType, Integer> picked = new EnumMap<>(GremlinType.class);
		RandomSource random = RandomSource.create(y);

		for (int i = 0; i < 20000; i++) {
			picked.merge(GremlinSpawner.pick(random, y, isNether, isMountain), 1, Integer::sum);
		}

		return picked;
	}

	@GameTest
	public void gremlinsAreAsRareAsTheirOre(GameTestHelper helper) {
		Map<GremlinType, Integer> caves = new EnumMap<>(GremlinType.class);
		Map<GremlinType, Integer> nether = new EnumMap<>(GremlinType.class);

		for (int y = -60; y <= 60; y += 8) {
			pick(y, false, false).forEach((type, count) -> caves.merge(type, count, Integer::sum));
		}

		for (int y = 8; y <= 120; y += 8) {
			pick(y, true, false).forEach((type, count) -> nether.merge(type, count, Integer::sum));
		}

		System.out.println("GREMLINS in caves " + caves + ", in the Nether " + nether + ", in mountains at 90 " + pick(90, false, true) + ", at -56 " + pick(-56, false, false));
		helper.assertTrue(caves.keySet().equals(Set.of(GremlinType.COAL, GremlinType.COPPER, GremlinType.IRON, GremlinType.GOLD, GremlinType.REDSTONE, GremlinType.LAPIS, GremlinType.DIAMOND)), "In caves live " + caves);
		helper.assertTrue(caves.get(GremlinType.DIAMOND) * 5 < caves.get(GremlinType.COPPER), "Diamonds are too common: " + caves);
		helper.assertTrue(caves.get(GremlinType.GOLD) < caves.get(GremlinType.IRON), "Gold is too common: " + caves);
		helper.assertTrue(nether.keySet().equals(Set.of(GremlinType.NETHER_GOLD, GremlinType.NETHER_QUARTZ, GremlinType.ANCIENT_DEBRIS)), "In the Nether live " + nether);
		helper.assertTrue(nether.get(GremlinType.ANCIENT_DEBRIS) * 100 < nether.get(GremlinType.NETHER_QUARTZ), "Ancient debris is too common: " + nether);
		helper.assertTrue(pick(90, false, true).containsKey(GremlinType.EMERALD), "No emeralds in mountains");
		helper.succeed();
	}

	/** A mistake in one of these lists would leave it empty. */
	@GameTest
	public void gremlinsHaveAGround(GameTestHelper helper) {
		for (Block block : List.of(Blocks.STONE, Blocks.DEEPSLATE, Blocks.TUFF, Blocks.GRANITE, Blocks.GRAVEL, Blocks.DRIPSTONE_BLOCK, Blocks.SCULK)) {
			helper.assertTrue(block.defaultBlockState().is(GremlinSpawner.CAVE_GROUND), block + " in caves");
		}

		for (Block block : List.of(Blocks.AMETHYST_BLOCK, Blocks.CALCITE, Blocks.SMOOTH_BASALT, Blocks.DEEPSLATE)) {
			helper.assertTrue(block.defaultBlockState().is(GremlinSpawner.GEODE_GROUND), block + " at a geode");
		}

		for (Block block : List.of(Blocks.NETHERRACK, Blocks.BASALT, Blocks.CRIMSON_NYLIUM, Blocks.SOUL_SAND, Blocks.GRAVEL)) {
			helper.assertTrue(block.defaultBlockState().is(GremlinSpawner.NETHER_GROUND), block + " in the Nether");
		}

		for (Block block : List.of(Blocks.OAK_PLANKS, Blocks.STONE_BRICKS, Blocks.GRASS_BLOCK, Blocks.COBBLESTONE)) {
			helper.assertTrue(!block.defaultBlockState().is(GremlinSpawner.CAVE_GROUND), block + " is no cave");
		}

		helper.succeed();
	}
}
