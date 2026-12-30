package qualityoflife.sapling;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Looks for a way out for those who stand so close to a plant that its foot would close around them. */
final class WayOut {
	/** Nobody who gets this far from the middle of a plant is still inside its foot. */
	private static final int FAR_ENOUGH = 8;
	private static final int DEEPEST_DROP = 3;

	/** Someone who has walked here, and how many blocks of the plant were in the way. */
	private record Step(BlockPos pos, int cost, Step before) {
	}

	private final BlockPos base;
	private final Predicate<BlockPos> isBlocked;
	private final Predicate<BlockPos> isTooHigh;
	private final Set<BlockPos> planned;

	/**
	 * @param isBlocked whether there already is a block that nobody can walk through
	 * @param isTooHigh whether there is a block that is no way to walk on, such as a fence
	 * @param planned the solid blocks that the plant will add
	 */
	WayOut(BlockPos base, Predicate<BlockPos> isBlocked, Predicate<BlockPos> isTooHigh, Set<BlockPos> planned) {
		this.base = base;
		this.isBlocked = isBlocked;
		this.isTooHigh = isTooHigh;
		this.planned = planned;
	}

	/** The fewest planned blocks to leave out, so that someone can walk from here as far as they could without the plant. */
	Set<BlockPos> find(BlockPos start, int height, int width) {
		// In a closed yard or on an island nobody gets far enough anyway, and climbing through the plant is no way out.
		int goal = distance(search(start, height, width, FAR_ENOUGH, Set.of()).pos);
		Set<BlockPos> left = new HashSet<>(this.planned);
		Step end;

		// Nobody can step onto a block that is left out itself, so the way is walked again until nothing is in the way.
		do {
			end = search(start, height, width, goal, left);

			for (Step step = end; step.before != null; step = step.before) {
				left.removeAll(room(step.before.pos, step.pos, height, width));
			}
		} while (end.cost > 0);

		Set<BlockPos> inTheWay = new HashSet<>(this.planned);
		inTheWay.removeAll(left);
		return inTheWay;
	}

	/** The way with the fewest planned blocks on it that leads this far from the plant, or as far as possible. */
	private Step search(BlockPos start, int height, int width, int goal, Set<BlockPos> planned) {
		Map<BlockPos, Integer> best = new HashMap<>(Map.of(start, 0));
		Queue<Step> edge = new PriorityQueue<>(Comparator.comparingInt(Step::cost));
		edge.add(new Step(start, 0, null));
		Step farthest = edge.element();

		while (!edge.isEmpty() && distance(farthest.pos) < goal) {
			Step step = edge.remove();

			if (step.cost > best.get(step.pos)) {
				continue;
			}

			if (distance(step.pos) > distance(farthest.pos)) {
				farthest = step;
			}

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				for (int rise = 1; rise >= -DEEPEST_DROP; rise--) {
					BlockPos next = step.pos.relative(direction).above(rise);
					Set<BlockPos> room = room(step.pos, next, height, width);
					Set<BlockPos> ground = room(next.below(), next.below(), 1, width);

					if (ground.stream().noneMatch(pos -> this.isBlocked.test(pos) || planned.contains(pos) && !isBeside(start, pos, width))
							|| ground.stream().anyMatch(this.isTooHigh) || room.stream().anyMatch(this.isBlocked)) {
						continue;
					}

					int cost = step.cost + (int) room.stream().filter(planned::contains).count();

					if (cost < best.getOrDefault(next, Integer.MAX_VALUE)) {
						best.put(next, cost);
						edge.add(new Step(next, cost, step));
					}
				}
			}
		}

		return farthest;
	}

	/** Blocks this close only grow once someone has gone, so they are no step for them. */
	private static boolean isBeside(BlockPos start, BlockPos pos, int width) {
		int x = pos.getX() - start.getX();
		int z = pos.getZ() - start.getZ();
		return x >= -1 && x <= width && z >= -1 && z <= width;
	}

	private int distance(BlockPos pos) {
		return Math.max(Math.abs(pos.getX() - this.base.getX()), Math.abs(pos.getZ() - this.base.getZ()));
	}

	/** Everything that someone passes through on the way from one place to the next. */
	private static Set<BlockPos> room(BlockPos from, BlockPos to, int height, int width) {
		Set<BlockPos> room = new HashSet<>();

		for (int x = 0; x < width; x++) {
			for (int z = 0; z < width; z++) {
				for (int y = to.getY(); y < Math.max(from.getY(), to.getY()) + height; y++) {
					room.add(to.offset(x, 0, z).atY(y));
				}

				for (int y = from.getY() + height; y < to.getY() + height; y++) {
					room.add(from.offset(x, 0, z).atY(y));
				}
			}
		}

		return room;
	}
}
