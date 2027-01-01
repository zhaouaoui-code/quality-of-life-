package qualityoflife.test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import qualityoflife.coffee.CafePiece;
import qualityoflife.coffee.CoffeeTree;

/** Real trees of the game around cafés. Those that reach in go as a whole, and the others stay. */
public class CafeTreesTest {
	/** What may grow at the edge of a savanna. */
	private static final List<ResourceKey<Feature>> OTHERS = List.of(TreeFeatures.ACACIA, TreeFeatures.JUNGLE_TREE, TreeFeatures.MEGA_JUNGLE_TREE, TreeFeatures.FANCY_OAK_BEES, CoffeeTree.KEY);
	private static final int TREES = 9;
	/** How far around the foot of a tree its crown may reach, and how high. */
	private static final int CROWN = 10;
	private static final int HEIGHT = 36;

	/** All that a tree put into the world. */
	private record Tree(ResourceKey<Feature> kind, Map<BlockPos, BlockState> blocks) {
		private Stream<BlockPos> logs() {
			return blocks.keySet().stream().filter(pos -> blocks.get(pos).is(BlockTags.LOGS));
		}

		private boolean isAnywhere(BoundingBox box) {
			return blocks.keySet().stream().anyMatch(box::isInside);
		}

		private boolean touches(Tree other) {
			return blocks.keySet().stream().anyMatch(pos -> Direction.stream().anyMatch(side -> other.blocks.containsKey(pos.relative(side))));
		}
	}

	private static boolean isPlant(BlockState state) {
		return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.is(Blocks.VINE) || state.is(Blocks.COCOA) || state.is(Blocks.BEE_NEST);
	}

	private static Map<BlockPos, BlockState> plants(ServerLevel level, BlockPos foot, int around) {
		Map<BlockPos, BlockState> plants = new HashMap<>();
		BlockPos.betweenClosed(foot.offset(-around, 0, -around), foot.offset(around, HEIGHT, around)).forEach(pos -> {
			if (isPlant(level.getBlockState(pos))) {
				plants.put(pos.immutable(), level.getBlockState(pos));
			}
		});
		return plants;
	}

	private static void grow(ServerLevel level, ResourceKey<Feature> kind, BlockPos foot, RandomSource random, List<Tree> trees) {
		if (!level.getBlockState(foot).isAir()) {
			return;
		}

		Map<BlockPos, BlockState> before = plants(level, foot, CROWN);

		if (level.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(kind).value().place(level, level.getChunkSource().getGenerator(), random, foot)) {
			Map<BlockPos, BlockState> blocks = plants(level, foot, CROWN);
			blocks.keySet().removeIf(pos -> before.containsKey(pos) && before.get(pos).getBlock() == blocks.get(pos).getBlock());
			trees.add(new Tree(kind, blocks));
		}
	}

	/** Vines, cocoa and bee nests that nothing holds. */
	static List<String> loose(ServerLevel level, BlockPos ground, int around) {
		return plants(level, ground, around).entrySet().stream().filter(plant -> {
			BlockState state = plant.getValue();
			return state.is(Blocks.BEE_NEST) ? Direction.stream().map(side -> level.getBlockState(plant.getKey().relative(side))).noneMatch(CafeTreesTest::isPlant)
					: (state.is(Blocks.VINE) || state.is(Blocks.COCOA)) && Block.updateFromNeighbourShapes(state, level, plant.getKey()).isAir();
		}).map(plant -> plant.getValue() + " at " + plant.getKey().subtract(ground)).toList();
	}

	/** Far away from all other tests, each in the middle of its own chunk, and with trees that grow chunk by chunk as in real worlds. */
	@GameTest(maxTicks = 200)
	public void treesGoAsAWhole(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int felled = 0;
		int kept = 0;
		int beside = 0;
		Map<ResourceKey<Feature>, Integer> kinds = new HashMap<>();

		for (int i = 0; i < 32; i++) {
			RandomSource random = RandomSource.create(i * 7919L);
			Rotation rotation = Rotation.values()[i % 4];
			BlockPos ground = Structures.surface(level, 48008 + 80 * i, 48008);
			BlockPos.betweenClosed(ground.offset(-24, 0, -24), ground.offset(23, 0, 23)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState()));
			List<ResourceKey<Feature>> mixture = i % 2 == 0 ? List.of(TreeFeatures.ACACIA) : OTHERS;
			List<BlockPos> feet = Stream.generate(() -> ground.offset(random.nextInt(31) - 15, 1, random.nextInt(31) - 15)).limit(TREES).toList();
			List<Tree> trees = new ArrayList<>();
			CafePiece cafe = CafeTest.build(level, ground, rotation, i, chunk -> feet.stream().filter(foot -> ChunkPos.containing(foot).equals(chunk))
					.forEach(foot -> grow(level, mixture.get(random.nextInt(mixture.size())), foot, random, trees)));
			BoundingBox box = cafe.getBoundingBox();
			BoundingBox inside = new BoundingBox(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY() + 4, box.maxZ());
			String where = " around the café " + i + " at " + ground.toShortString() + " with " + rotation;
			CafeTest.assertCafe(helper, level, cafe, ground.getY(), where);
			List<String> remains = Stream.concat(Structures.remains(level, ground.offset(-24, -2, -24), ground.offset(24, HEIGHT, 24), box).stream(), loose(level, ground, 26).stream()).toList();
			helper.assertTrue(remains.isEmpty(), "Parts of trees are left" + where + ": " + remains);
			BlockPos.betweenClosed(inside.minX(), box.maxY() + 1, inside.minZ(), inside.maxX(), inside.maxY(), inside.maxZ())
					.forEach(pos -> helper.assertFalse(level.getBlockState(pos).is(BlockTags.LOGS) || level.getBlockState(pos).is(BlockTags.LEAVES), level.getBlockState(pos) + " above" + where));

			for (Tree tree : trees) {
				String name = tree.kind.identifier().getPath();
				// Where one is gone, another one may grow later.
				List<BlockPos> logs = tree.logs().filter(pos -> trees.stream().noneMatch(other -> other != tree && other.blocks.containsKey(pos))).toList();
				// The café has logs of its own.
				List<BlockPos> gone = logs.stream().filter(pos -> box.isInside(pos) || !level.getBlockState(pos).is(BlockTags.LOGS)).toList();
				helper.assertTrue(gone.isEmpty() || gone.size() == logs.size(), "Of the " + name + where + " with the logs " + logs + " only these are gone: " + gone);
				boolean isGone = !gone.isEmpty();
				// Trunks that touch are one tree.
				boolean isCrowded = trees.stream().anyMatch(other -> other != tree && other.isAnywhere(inside) && other.touches(tree));
				helper.assertTrue(!isGone || tree.isAnywhere(inside) || isCrowded, "The " + name + " was not in the way, but is gone" + where);
				felled += isGone ? 1 : 0;
				kept += isGone ? 0 : 1;
				beside += !isGone && isCrowded ? 1 : 0;
				kinds.merge(tree.kind, isGone ? 1 : 0, Integer::sum);
			}
		}

		System.out.println("Café: " + felled + " trees were in the way, " + kept + " stand, " + beside + " of them although they touched one that is gone, felled by kind: " + kinds);
		helper.assertTrue(felled > 50 && kept > 50 && beside > 5, felled + " trees were in the way, " + kept + " stand, and " + beside + " of them touched one that is gone");
		helper.assertTrue(kinds.size() == OTHERS.size() && kinds.values().stream().allMatch(count -> count > 0), "Not all kinds were in the way: " + kinds);
		helper.succeed();
	}
}
