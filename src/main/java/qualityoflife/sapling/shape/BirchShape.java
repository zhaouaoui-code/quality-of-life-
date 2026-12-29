package qualityoflife.sapling.shape;

import java.util.ArrayList;
import java.util.List;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * A birch like a fountain. Slim white stems rise from one foot, lean out further and further and bend over at the top.
 * Each ends in a weeping dome with a fringe of falling leaves: a high one in the middle, and lower ones further out.
 */
public final class BirchShape {
	private static final double FULL_TURN = Math.PI * 2;
	/** Leaves room to walk under the tree. */
	private static final int LOWEST_TIP = 4;
	/** The furthest leaves may be from the trunk, in x and z. */
	private static final int REACH = 13;
	private static final int ROUTES_TO_TRY = 12;
	private static final int[][] SIDES = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

	private BirchShape() {
	}

	public static void draw(PlantShape plant) {
		int height = plant.between(20, 22);
		plant.trunk(0, height, 1);
		roots(plant);

		int stems = plant.between(5, 6);
		double turn = plant.between(0.0, FULL_TURN);

		for (int i = 0; i < stems; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / stems;
			boolean isInner = i % 2 == 0;
			int top = isInner ? plant.between(15, 18) : plant.between(11, 13);
			stem(plant, angle, 1 + i % 3, top, isInner ? 5.6 : 7.4, isInner ? plant.between(3.2, 3.9) : plant.between(2.9, 3.5));
		}

		twig(plant, new Cell(0, height - plant.between(4, 6), 0), turn + plant.between(0.0, FULL_TURN));
		dome(plant, new Cell(0, height, 0), plant.between(3.7, 4.4));
	}

	/** Low roots on all sides, so the clump stands on a wide foot. */
	private static void roots(PlantShape plant) {
		for (int[] side : SIDES) {
			plant.root(side[0], side[1], plant.between(1, 3));

			// Without the root next to the trunk, the next one would stand alone.
			if (plant.get(new Cell(side[0], 0, side[1])) != null && plant.random().nextInt(3) > 0) {
				plant.root(side[0] * 2, side[1] * 2, 0);
			}
		}
	}

	/** A stem that leans out and carries a dome. Without a clear way up it is left out. */
	private static void stem(PlantShape plant, double direction, int start, int top, double far, double wide) {
		for (int tries = 0; tries < ROUTES_TO_TRY; tries++) {
			List<Cell> way = way(direction + plant.between(-0.05, 0.05) * tries, plant.between(-0.35, 0.35), far + plant.between(-0.6, 0.6), start, top);

			if (way.stream().allMatch(plant::isFree)) {
				// Bark on every side, because the steps of a leaning stem would show the ends of its logs.
				way.forEach(cell -> plant.branch(cell, PlantPart.WOOD));
				dome(plant, way.getLast(), wide);
				twig(plant, way.get(way.size() * 3 / 5), direction + (plant.random().nextBoolean() ? 1.3 : -1.3));
				return;
			}
		}
	}

	/** The blocks of a leaning stem from the bottom up. Every block touches the next with a whole side. */
	private static List<Cell> way(double angle, double bend, double far, int start, int top) {
		List<Cell> way = new ArrayList<>();
		Cell last = new Cell(0, start, 0);

		for (int y = start; y <= top; y++) {
			double part = (double) (y - start) / (top - start);
			double out = 1 + (far - 1) * Math.pow(part, 1.4);
			last = step(way, last, angle + bend * part, out, y);
		}

		// Then it bends over.
		for (int beyond = 1; beyond <= 2; beyond++) {
			last = step(way, last, angle + bend, far + beyond, top);
		}

		return way;
	}

	/** Goes on to a place at a distance from the trunk, first up and then sideways. */
	private static Cell step(List<Cell> way, Cell from, double angle, double out, int y) {
		int x = (int) Math.round(Math.cos(angle) * out);
		int z = (int) Math.round(Math.sin(angle) * out);
		Cell last = from;

		while (last.x() != x || last.y() != y || last.z() != z) {
			last = last.y() != y ? last.offset(0, 1, 0) : last.x() != x ? last.offset(Integer.signum(x - last.x()), 0, 0) : last.offset(0, 0, Integer.signum(z - last.z()));
			way.add(last);
		}

		return last;
	}

	/** A short branch halfway up with a small dome of its own. */
	private static void twig(PlantShape plant, Cell from, double angle) {
		Cell end = from;

		for (int out = 1; out <= 2; out++) {
			Cell next = from.offset((int) Math.round(Math.cos(angle) * out), out - 1, (int) Math.round(Math.sin(angle) * out));

			if (!plant.branch(next, PlantPart.WOOD)) {
				return;
			}

			end = next;
		}

		dome(plant, end, plant.between(1.7, 2.3));
	}

	/** A thin dome of leaves, on three twigs if it is large. All around it a fringe falls down, long in some places and short in others. */
	private static void dome(PlantShape plant, Cell middle, double wide) {
		double turn = plant.between(0.0, FULL_TURN);

		// Only as long as the leaves above them.
		for (int i = 0; i < 3 && wide > 2.5; i++) {
			double angle = turn + FULL_TURN * i / 3;

			for (int out = 1; out <= 2; out++) {
				if (!plant.branch(middle.offset((int) Math.round(Math.cos(angle) * out), 0, (int) Math.round(Math.sin(angle) * out)), PlantPart.WOOD)) {
					break;
				}
			}
		}

		int reach = (int) Math.ceil(wide);

		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				double angle = Math.atan2(z, x);
				double out = Math.hypot(x, z) / (wide * (0.9 + 0.1 * Math.sin(4 * angle + turn)) + 0.2);

				if (out > 1 || Math.abs(middle.x() + x) > REACH || Math.abs(middle.z() + z) > REACH) {
					continue;
				}

				int top = (int) Math.round(1.7 - 1.8 * out * out);
				int bottom = Math.min(top, out > 0.4 ? 0 : 1);

				if (out > 0.72) {
					bottom -= Math.max(0, (int) Math.round(Math.min(2.0, wide * 0.7) + 2.2 * Math.sin(3 * angle + turn) + plant.between(-1.2, 1.2)));
				}

				for (int y = top; y >= bottom && middle.y() + y >= LOWEST_TIP; y--) {
					plant.fill(middle.offset(x, y, z), PlantPart.LEAVES);
				}
			}
		}
	}
}
