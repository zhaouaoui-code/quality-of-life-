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
	private final Set<BlockPos> planned;

	/**
	 * @param isBlocked whether there already is a block that nobody can walk through
	 * @param planned the solid blocks that the plant will add
	 */
	WayOut(BlockPos base, Predicate<BlockPos> isBlocked, Set<BlockPos> planned) {
		this.base = base;
		this.isBlocked = isBlocked;
		this.planned = planned;
	}

	/** The fewest planned blocks to leave out, so that someone can walk from here out of the plant, or as far as possible. */
	Set<BlockPos> find(BlockPos start, int height) {
		Map<BlockPos, Integer> best = new HashMap<>(Map.of(start, 0));
		Queue<Step> edge = new PriorityQueue<>(Comparator.comparingInt(Step::cost));
		edge.add(new Step(start, 0, null));
		Step farthest = edge.element();

		while (!edge.isEmpty() && distance(farthest.pos) < FAR_ENOUGH) {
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
					Set<BlockPos> room = room(step.pos, next, height);

					if (!isGround(next.below()) || room.stream().anyMatch(this.isBlocked)) {
						continue;
					}

					int cost = step.cost + (int) room.stream().filter(this.planned::contains).count();

					if (cost < best.getOrDefault(next, Integer.MAX_VALUE)) {
						best.put(next, cost);
						edge.add(new Step(next, cost, step));
					}
				}
			}
		}

		Set<BlockPos> inTheWay = new HashSet<>();

		for (Step step = farthest; step.before != null; step = step.before) {
			inTheWay.addAll(room(step.before.pos, step.pos, height));
		}

		inTheWay.retainAll(this.planned);
		return inTheWay;
	}

	private int distance(BlockPos pos) {
		return Math.max(Math.abs(pos.getX() - this.base.getX()), Math.abs(pos.getZ() - this.base.getZ()));
	}

	private boolean isGround(BlockPos pos) {
		return this.isBlocked.test(pos) || this.planned.contains(pos);
	}

	/** Everything that someone passes through on the way from one place to the next. */
	private static Set<BlockPos> room(BlockPos from, BlockPos to, int height) {
		Set<BlockPos> room = new HashSet<>();

		for (int y = to.getY(); y < Math.max(from.getY(), to.getY()) + height; y++) {
			room.add(to.atY(y));
		}

		for (int y = from.getY() + height; y < to.getY() + height; y++) {
			room.add(from.atY(y));
		}

		return room;
	}
}
