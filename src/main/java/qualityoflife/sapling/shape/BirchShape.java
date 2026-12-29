package qualityoflife.sapling.shape;

import java.util.ArrayList;
import java.util.List;
import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * A clump of slim birch stems that fan out from one foot and reach different heights. Small airy clouds of leaves sit
 * along their upper halves, and thin tips hang down from them like those of a weeping birch.
 */
public final class BirchShape {
	/** Turning by this much each time never puts one twig right above another. */
	private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));
	/** Leaves room to walk under the tree. */
	private static final int LOWEST_TIP = 3;
	private static final int[][] SIDES = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

	private BirchShape() {
	}

	public static void draw(PlantShape plant) {
		int height = plant.between(20, 22);
		plant.trunk(0, height, 1);
		roots(plant);

		int stems = plant.between(3, 4);
		double turn = plant.between(0, Math.PI * 2);

		for (int i = 0; i < stems; i++) {
			// Each stem is lower than the one before, so the crown rises to one side.
			int top = Math.max(14, height - 2 - i * 2 - plant.between(0, 2));
			leaningStem(plant, turn + Math.PI * 2 * i / stems, 1 + i % 2, top);
		}

		double angle = turn;

		for (int y = height * 13 / 20; y < height; y += plant.between(2, 3)) {
			twig(plant, new Cell(0, y, 0), angle, 4.5 - 3.0 * y / height);
			angle += GOLDEN_ANGLE;
		}

		top(plant, new Cell(0, height, 0), angle);
	}

	/** Low roots on all sides, so the clump stands on a wide foot. */
	private static void roots(PlantShape plant) {
		for (int[] side : SIDES) {
			plant.root(side[0], side[1], plant.between(0, 1));

			// Without the root next to the trunk, the next one would stand alone.
			if (plant.get(new Cell(side[0], 0, side[1])) != null && plant.random().nextInt(3) > 0) {
				plant.root(side[0] * 2, side[1] * 2, 0);
			}
		}
	}

	/** A stem that leaves the foot of the clump and leans outwards. Without a clear way up it is left out. */
	private static void leaningStem(PlantShape plant, double direction, int start, int top) {
		for (int tries = 0; tries < 12; tries++) {
			double angle = direction + plant.between(-0.1, 0.1) * (tries + 2);
			List<Cell> stem = path(angle, plant.between(-0.4, 0.4), plant.between(4.6, 5.8), start, top);

			if (stem.stream().allMatch(plant::isFree)) {
				// Bark on every side, because the steps of a leaning stem would show the ends of its logs.
				stem.forEach(cell -> plant.branch(cell, PlantPart.WOOD));
				int side = plant.random().nextBoolean() ? 1 : -1;

				for (int i = stem.size() * 2 / 5 + plant.between(0, 2); i < stem.size() - 1; i += plant.between(2, 3)) {
					twig(plant, stem.get(i), angle + side * plant.between(0.2, 1.6), 3.8 - 2.2 * i / stem.size());
					side = -side;
				}

				top(plant, stem.getLast(), angle);
				return;
			}
		}
	}

	/** The blocks of a leaning stem from the bottom up. Each touches the last by at least an edge. */
	private static List<Cell> path(double angle, double bend, double lean, int start, int top) {
		List<Cell> path = new ArrayList<>();
		int x = 0;
		int z = 0;

		for (int y = start + 1; y <= top; y++) {
			double way = (double) (y - start) / (top - start);
			// It leaves the others quickly and then grows more and more upright.
			double out = 1 + (lean - 1) * Math.pow(way, 0.7);
			int stepX = (int) Math.round(Math.cos(angle + bend * way) * out) - x;
			int stepZ = (int) Math.round(Math.sin(angle + bend * way) * out) - z;

			// Only one step sideways per block of height, so the stem never hangs by a corner.
			if (Math.abs(stepX) >= Math.abs(stepZ)) {
				x += Integer.signum(stepX);
			} else {
				z += Integer.signum(stepZ);
			}

			path.add(new Cell(x, y, z));
		}

		return path;
	}

	/** A thin rising branch with a flat cloud of leaves on it and tips hanging from the cloud. */
	private static void twig(PlantShape plant, Cell from, double angle, double length) {
		int steps = (int) Math.round(length);
		int rise = steps > 2 ? 2 : 1;
		Cell end = from;

		for (int i = 1; i <= steps; i++) {
			Cell next = outwards(from, angle, i, Math.round((float) rise * i / steps));

			if (!plant.branch(next, PlantPart.WOOD)) {
				break;
			}

			end = next;
		}

		if (!end.equals(from)) {
			double wide = plant.between(1.3, 2.0);
			plant.cloud(end, wide, 0, 0, 0.5);
			plant.cloud(end.offset(0, 1, 0), wide - 0.9, 0, 0, 0.4);

			for (int side = -1; side <= 1; side++) {
				hangingTip(plant, end, angle + side * plant.between(0.9, 1.5), wide, plant.between(1, 4));
			}
		}
	}

	private static void top(PlantShape plant, Cell end, double angle) {
		plant.cloud(end, 1.4, 1.2, 0, 0.5);
		plant.fill(end.offset(0, 2, 0), PlantPart.LEAVES);
		hangingTip(plant, end, angle, 1.4, plant.between(2, 4));
	}

	/**
	 * A string of leaves that falls from the edge of a cloud and swings outwards once on its way down. Next to another
	 * one it would look like a wall, so there it is left out.
	 */
	private static void hangingTip(PlantShape plant, Cell middle, double angle, double wide, int length) {
		Cell edge = outwards(middle, angle, wide, 0);
		boolean alongX = Math.abs(Math.cos(angle)) > Math.abs(Math.sin(angle));
		Cell swung = alongX ? edge.offset(Math.cos(angle) > 0 ? 1 : -1, -1, 0) : edge.offset(0, -1, Math.sin(angle) > 0 ? 1 : -1);

		for (int[] side : SIDES) {
			if (plant.get(swung.offset(side[0], -1, side[1])) != null) {
				return;
			}
		}

		plant.fill(edge, PlantPart.LEAVES);
		plant.fill(edge.offset(0, -1, 0), PlantPart.LEAVES);

		for (int y = swung.y(); y >= Math.max(swung.y() - length, LOWEST_TIP); y--) {
			plant.fill(new Cell(swung.x(), y, swung.z()), PlantPart.LEAVES);
		}
	}

	private static Cell outwards(Cell from, double angle, double distance, int up) {
		return from.offset((int) Math.round(Math.cos(angle) * distance), up, (int) Math.round(Math.sin(angle) * distance));
	}
}
