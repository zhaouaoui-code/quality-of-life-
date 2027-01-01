package qualityoflife.building;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Takes away the trees that are in the way of a building: each of them as a whole, but not the ones whose crowns they only touch. */
public final class Felling {
	private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	/** Leaves that are further away from a log don't hold. */
	public static final int MAX_STEPS = LeavesBlock.DECAY_DISTANCE - 1;

	private Felling() {
	}

	/**
	 * @param inTheWay where no logs and leaves may be
	 * @param isInReach which blocks may be looked at and changed
	 * @param isBuilding which logs are no tree, but a part of the building
	 */
	public static void fell(WorldGenLevel level, Collection<BlockPos> inTheWay, Predicate<BlockPos> isInReach, Predicate<BlockPos> isBuilding) {
		Set<BlockPos> trees = spread(inTheWay, pos -> isInReach.test(pos) && isTree(level.getBlockState(pos)) && !isBuilding.test(pos));
		Map<BlockPos, BlockPos> owners = findOwners(level, trees);
		Set<BlockPos> felled = inTheWay.stream().map(owners::get).filter(Objects::nonNull).collect(Collectors.toSet());
		trees.removeIf(pos -> {
			BlockPos owner = owners.get(pos);
			// Close to the edge of what may be looked at, the log that holds a leaf may be out of sight.
			boolean isNearEdge = !isInReach.test(pos.offset(-MAX_STEPS, 0, -MAX_STEPS)) || !isInReach.test(pos.offset(MAX_STEPS, 0, MAX_STEPS));
			return owner == null ? isNearEdge && !inTheWay.contains(pos) : !felled.contains(owner);
		});

		for (BlockPos pos : trees) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), UPDATE);

			if (level.getBlockState(pos.below()).is(Blocks.DIRT)) {
				level.setBlock(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState(), UPDATE);
			}
		}

		removeLoose(level, trees, isInReach);
	}

	/**
	 * Takes away leaves that no log holds, because a chunk beside this one could only fell a part of their tree.
	 *
	 * @param trees all logs and leaves there are
	 * @param mayGo which of them have everything around them that could hold them
	 */
	public static void removeHanging(WorldGenLevel level, Set<BlockPos> trees, Predicate<BlockPos> mayGo) {
		Map<BlockPos, BlockPos> owners = findOwners(level, trees);
		trees.stream().filter(pos -> !owners.containsKey(pos) && mayGo.test(pos)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), UPDATE));
	}

	public static boolean isTree(BlockState state) {
		return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) && !state.getValueOrElse(LeavesBlock.PERSISTENT, false);
	}

	/** Everything that hangs together with these blocks, also across the corners. */
	private static Set<BlockPos> spread(Collection<BlockPos> start, Predicate<BlockPos> condition) {
		Set<BlockPos> reached = start.stream().filter(condition).collect(Collectors.toCollection(LinkedHashSet::new));
		ArrayDeque<BlockPos> waiting = new ArrayDeque<>(reached);

		while (!waiting.isEmpty()) {
			BlockPos pos = waiting.poll();

			for (BlockPos next : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
				if (!reached.contains(next) && condition.test(next)) {
					reached.add(next.immutable());
					waiting.add(next.immutable());
				}
			}
		}

		return reached;
	}

	/** For each log and leaf one log of the tree that it belongs to, which for leaves is the nearest one. None for leaves that no log holds. */
	private static Map<BlockPos, BlockPos> findOwners(WorldGenLevel level, Set<BlockPos> trees) {
		Map<BlockPos, BlockPos> owners = new HashMap<>();

		for (BlockPos log : trees) {
			if (level.getBlockState(log).is(BlockTags.LOGS) && !owners.containsKey(log)) {
				spread(List.of(log), pos -> trees.contains(pos) && level.getBlockState(pos).is(BlockTags.LOGS)).forEach(pos -> owners.put(pos, log));
			}
		}

		List<BlockPos> ring = trees.stream().filter(owners::containsKey).toList();

		for (int step = 1; step <= MAX_STEPS; step++) {
			List<BlockPos> next = new ArrayList<>();

			for (BlockPos pos : ring) {
				for (Direction direction : Direction.values()) {
					BlockPos leaf = pos.relative(direction);

					if (trees.contains(leaf) && owners.putIfAbsent(leaf, owners.get(pos)) == null) {
						next.add(leaf);
					}
				}
			}

			ring = next;
		}

		return owners;
	}

	/** What grew on the trees: vines, cocoa and bee nests. */
	private static void removeLoose(WorldGenLevel level, Set<BlockPos> felled, Predicate<BlockPos> isInReach) {
		ArrayDeque<BlockPos> waiting = new ArrayDeque<>(felled);

		while (!waiting.isEmpty()) {
			BlockPos pos = waiting.poll();

			for (Direction direction : Direction.values()) {
				BlockPos next = pos.relative(direction);

				if (!isInReach.test(next) || !Direction.stream().map(next::relative).allMatch(isInReach)) {
					continue;
				}

				BlockState state = level.getBlockState(next);
				BlockState left = state;

				if (state.is(Blocks.VINE) || state.is(Blocks.COCOA)) {
					left = Block.updateFromNeighbourShapes(state, level, next);
				} else if (state.is(Blocks.BEE_NEST) && Direction.stream().noneMatch(side -> isTree(level.getBlockState(next.relative(side))))) {
					left = Blocks.AIR.defaultBlockState();
				}

				if (left != state) {
					level.setBlock(next, left, UPDATE);
					waiting.add(next);
				}
			}
		}
	}
}
