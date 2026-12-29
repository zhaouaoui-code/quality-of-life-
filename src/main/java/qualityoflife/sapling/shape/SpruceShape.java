package qualityoflife.sapling.shape;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * A giant mountain spruce. Its boughs stand in clearly separated tiers around a tall trunk with flared roots, go out
 * far and droop at the ends, with needles lying on them like snow, up to a slim spire.
 */
public final class SpruceShape {
	private static final int TIERS = 9;
	private static final int LOWEST_TIER = 7;
	private static final double LONGEST_BOUGH = 10.8;
	/** Turning by this much each time never puts one bough right above another. */
	private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));

	private SpruceShape() {
	}

	public static void draw(PlantShape plant) {
		int height = plant.between(37, 40);
		int trunkTop = height - 9;
		plant.trunk(0, trunkTop, 2);
		roots(plant);

		// Above the thick trunk one slim stem goes on.
		Cell stem = new Cell(plant.between(0, 1), trunkTop, plant.between(0, 1));
		Cell tip = plant.branch(stem, stem.offset(0, 7, 0));
		plant.cloud(tip, 0.7, 0, 0, 0);
		plant.cloud(tip.offset(0, -2, 0), 0.7, 0, 0, 0.3);
		plant.fill(tip.offset(0, 1, 0), PlantPart.LEAVES);
		plant.fill(tip.offset(0, 2, 0), PlantPart.LEAVES);

		int highestTier = tip.y() - 4;
		double widest = plant.between(9.5, 10.5);
		double turn = plant.between(0, Math.PI * 2);

		for (int i = 0; i < TIERS; i++) {
			double up = (double) i / (TIERS - 1);
			// The gaps between the tiers become smaller towards the top.
			int y = LOWEST_TIER + (int) Math.round((highestTier - LOWEST_TIER) * (1 - Math.pow(1 - up, 1.3)));
			tier(plant, y > trunkTop ? stem : null, y, 1.2 + (widest - 1.2) * Math.pow(1 - up, 1.2), turn);
			turn += GOLDEN_ANGLE;
		}
	}

	/** Roots that run out from every side of the trunk and become lower with each block. */
	private static void roots(PlantShape plant) {
		for (int side = 0; side < 2; side++) {
			for (int[] way : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int height = plant.random().nextBoolean() ? plant.between(4, 6) : plant.between(0, 2);
				int x = way[0] == 0 ? side : way[0] > 0 ? 1 : 0;
				int z = way[1] == 0 ? side : way[1] > 0 ? 1 : 0;

				for (int out = 1; out <= 4 && height >= 0; out++) {
					Cell root = new Cell(x + way[0] * out, height, z + way[1] * out);
					plant.root(root.x(), root.z(), height);

					// Without this one, the next would stand alone.
					if (plant.get(root) == null) {
						break;
					}

					height -= plant.between(2, 3);
				}
			}
		}
	}

	/** One tier of boughs around the thick trunk, or around the slim {@code stem} above it if there is one. */
	private static void tier(PlantShape plant, Cell stem, int y, double reach, double turn) {
		int boughs = reach > 4 ? plant.between(5, 7) : 5;

		for (int i = 0; i < boughs; i++) {
			double angle = turn + Math.PI * 2 * (i + plant.between(-0.2, 0.2)) / boughs;
			double length = reach * plant.between(0.75, 1.1);

			if (plant.random().nextInt(8) == 0) {
				length *= 1.3;
			}

			length = Math.min(length, LONGEST_BOUGH);
			Cell start = stem != null ? new Cell(stem.x(), y, stem.z()) : new Cell(Math.cos(angle) > 0 ? 1 : 0, y, Math.sin(angle) > 0 ? 1 : 0);
			bough(plant, start, angle, length);
		}
	}

	/** A bough that goes out level, then droops, with needles on it that spread most past its middle. */
	private static void bough(PlantShape plant, Cell start, double angle, double length) {
		double droop = 0.17 * length * plant.between(0.7, 1.2);
		double wide = Math.min(1.6, 0.2 + length * 0.17);
		int pieces = length > 5 ? 3 : length > 2.5 ? 2 : 1;
		Cell last = start;

		for (int i = 1; i <= pieces; i++) {
			double way = (double) i / pieces;
			Cell next = start.offset((int) Math.round(Math.cos(angle) * length * way), -(int) Math.round(droop * way * way * way), (int) Math.round(Math.sin(angle) * length * way));
			Cell end = plant.branch(last, next);
			needles(plant, last, end, way - 1.0 / pieces, way, wide);

			if (!end.equals(next)) {
				return;
			}

			last = end;
		}

		Cell beyond = last.offset((int) Math.round(Math.cos(angle)), 0, (int) Math.round(Math.sin(angle)));
		plant.cloud(last, 0.7, 0, 0, 0);
		plant.fill(beyond, PlantPart.LEAVES);

		if (length > 5) {
			plant.fill(beyond.offset(0, -1, 0), PlantPart.LEAVES);
		}
	}

	/** Needles beside a piece of a bough and on top of it. The piece goes from {@code start} to {@code end} of the whole bough. */
	private static void needles(PlantShape plant, Cell from, Cell to, double start, double end, double wide) {
		int steps = Math.max(1, Math.max(Math.abs(to.x() - from.x()), Math.abs(to.z() - from.z())));

		for (int i = 0; i <= steps; i++) {
			double part = (double) i / steps;
			double way = start + (end - start) * part;
			double spread = wide * Math.sin(Math.PI * Math.pow(way, 1.3));
			Cell middle = from.offset((int) Math.round((to.x() - from.x()) * part), (int) Math.round((to.y() - from.y()) * part), (int) Math.round((to.z() - from.z()) * part));
			plant.cloud(middle, 0.4 + spread, 0, 0, 0.4);

			if (way > 0.3) {
				plant.cloud(middle.offset(0, 1, 0), way < 0.7 ? spread - 0.7 : 0, 0, 0, 0.3);
			}
		}
	}
}
