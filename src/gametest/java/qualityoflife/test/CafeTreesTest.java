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

	private static List<Tree> grow(ServerLevel level, BlockPos ground, boolean isSavanna, RandomSource random) {
		List<Tree> trees = new ArrayList<>();

		for (int i = 0; i < TREES; i++) {
			ResourceKey<Feature> kind = isSavanna ? TreeFeatures.ACACIA : OTHERS.get(random.nextInt(OTHERS.size()));
			BlockPos foot = ground.offset(random.nextInt(31) - 15, 1, random.nextInt(31) - 15);

			if (!level.getBlockState(foot).isAir()) {
				continue;
			}

			Map<BlockPos, BlockState> before = plants(level, foot, CROWN);
			BlockPos.betweenClosed(foot.below(), foot.offset(1, -1, 1)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState()));

			if (level.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(kind).value().place(level, level.getChunkSource().getGenerator(), random, foot)) {
				Map<BlockPos, BlockState> blocks = plants(level, foot, CROWN);
				blocks.keySet().removeIf(pos -> before.containsKey(pos) && before.get(pos).getBlock() == blocks.get(pos).getBlock());
				trees.add(new Tree(kind, blocks));
			}
		}

		return trees;
	}

	/** Vines, cocoa and bee nests that nothing holds. */
	static List<String> loose(ServerLevel level, BlockPos ground, int around) {
		return plants(level, ground, around).entrySet().stream().filter(plant -> {
			BlockState state = plant.getValue();
			return state.is(Blocks.BEE_NEST) ? Direction.stream().map(side -> level.getBlockState(plant.getKey().relative(side))).noneMatch(CafeTreesTest::isPlant)
					: (state.is(Blocks.VINE) || state.is(Blocks.COCOA)) && Block.updateFromNeighbourShapes(state, level, plant.getKey()).isAir();
		}).map(plant -> plant.getValue() + " at " + plant.getKey().subtract(ground)).toList();
	}

	/** Far away from all other tests, each in the middle of its own chunk, as in real worlds. */
	@GameTest(maxTicks = 200)
	public void treesGoAsAWhole(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int felled = 0;
		int kept = 0;
		int beside = 0;
		Map<ResourceKey<Feature>, Integer> kinds = new HashMap<>();

		for (int i = 0; i < 32; i++) {
			Rotation rotation = Rotation.values()[i % 4];
			BlockPos ground = Structures.surface(level, 48008 + 80 * i, 48008);
			List<Tree> trees = grow(level, ground, i % 2 == 0, RandomSource.create(i * 7919L));
			BoundingBox box = new CafePiece(level.getStructureTemplateManager(), ground, rotation).getBoundingBox();
			BoundingBox inside = new BoundingBox(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY() + 4, box.maxZ());
			String where = " around the café " + i + " at " + ground.toShortString() + " with " + rotation;
			List<String> before = Structures.remains(level, ground.offset(-24, -2, -24), ground.offset(24, HEIGHT, 24), box);
			List<String> looseBefore = loose(level, ground, 26);
			CafePiece cafe = CafeTest.build(level, ground, rotation);
			CafeTest.assertCafe(helper, level, cafe, ground.getY(), where);

			List<String> remains = new ArrayList<>(Structures.remains(level, ground.offset(-24, -2, -24), ground.offset(24, HEIGHT, 24), box));
			remains.addAll(loose(level, ground, 26));
			remains.removeAll(before);
			remains.removeAll(looseBefore);
			helper.assertTrue(remains.isEmpty(), "Parts of trees are left" + where + ": " + remains);

			for (Tree tree : trees) {
				long logs = tree.logs().count();
				long left = tree.logs().filter(pos -> level.getBlockState(pos).is(BlockTags.LOGS)).count();
				helper.assertTrue(left == 0 || left == logs, left + " of " + logs + " logs are left of the " + tree.kind.identifier().getPath() + where);
				boolean isCrowded = trees.stream().anyMatch(other -> other != tree && other.isAnywhere(inside) && other.touches(tree));
				// Whose leaves are whose is not clear where crowns grow into each other.
				helper.assertTrue(left == 0 || tree.blocks.keySet().stream().filter(inside::isInside).noneMatch(pos -> (level.getBlockState(pos).is(BlockTags.LOGS) || level.getBlockState(pos).is(BlockTags.LEAVES)) && !cafe.getBoundingBox().isInside(pos)), "A tree reaches in" + where);
				helper.assertTrue(left == logs || tree.isAnywhere(inside) || isCrowded, "The " + tree.kind.identifier().getPath() + " was not in the way, but is gone" + where);
				felled += left == 0 ? 1 : 0;
				kept += left == 0 ? 0 : 1;
				beside += left > 0 && isCrowded ? 1 : 0;
				kinds.merge(tree.kind, left == 0 ? 1 : 0, Integer::sum);
			}
		}

		System.out.println("Café: " + felled + " trees were in the way, " + kept + " stand, " + beside + " of them although they touched one that is gone, felled by kind: " + kinds);
		helper.assertTrue(felled > 50 && kept > 50 && beside > 5, felled + " trees were in the way, " + kept + " stand, and " + beside + " of them touched one that is gone");
		helper.assertTrue(kinds.size() == OTHERS.size() && kinds.values().stream().allMatch(count -> count > 0), "Not all kinds were in the way: " + kinds);
		helper.succeed();
	}
}
