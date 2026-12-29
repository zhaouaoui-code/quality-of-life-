package qualityoflife.sapling.shape;

import java.util.ArrayList;
import java.util.List;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * An ancient candelabra spruce, like a cathedral. Heavy limbs leave the trunk low, sweep outwards and turn up, and each
 * of them grows into a spire of its own. They stand around the highest spire in the middle like towers of different
 * heights, with sky between them and beards of needles hanging below the limbs.
 */
public final class SpruceShape {
	private static final double FULL_TURN = Math.PI * 2;
	/** The trunk is two blocks wide, so its middle is between blocks. */
	private static final double MIDDLE = 0.5;
	/** The furthest leaves may be from the lowest trunk block, in x and z. */
	private static final int REACH = 13;
	/** The furthest a tower may stand from the trunk, in x and z, so its boughs are not cut off by the reach. */
	private static final double FARTHEST_TOWER = 9.4;
	/** Leaves room to walk under the limbs. */
	private static final int LOWEST_LEAVES = 5;
	private static final int ROUTES_TO_TRY = 8;

	private SpruceShape() {
	}

	public static void draw(PlantShape plant) {
		int height = plant.between(36, 40);
		int trunkTop = height - 11;
		plant.trunk(0, trunkTop, 2);
		roots(plant);

		int towers = plant.between(5, 6);
		double turn = plant.between(0.0, FULL_TURN);

		for (int i = 0; i < towers; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.12, 0.12)) / towers;
			// High and low towers take turns, so you can see between them.
			int top = i % 2 == 0 ? plant.between(26, 29) : plant.between(18, 21);
			limb(plant, i % 2 == 0 ? plant.between(9, 11) : plant.between(7, 8), angle, top);
		}

		// Above the thick trunk one slim stem goes on.
		Cell stem = new Cell(plant.between(0, 1), trunkTop, plant.between(0, 1));
		Cell tip = plant.branch(stem, stem.offset(0, 8, 0));
		spire(plant, plant.between(18, 19), trunkTop, tip, plant.between(5.4, 6.0));
	}

	/** Roots that run out from every side of the trunk and become lower with each block. */
	private static void roots(PlantShape plant) {
		for (int side = 0; side < 2; side++) {
			for (int[] way : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int height = plant.random().nextBoolean() ? plant.between(4, 6) : plant.between(1, 3);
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

	/** A heavy limb that leaves the trunk level and ends upright, where its tower begins. */
	private static void limb(PlantShape plant, int height, double angle, int top) {
		Cell start = new Cell(Math.cos(angle) > 0 ? 1 : 0, height, Math.sin(angle) > 0 ? 1 : 0);
		double farthest = Math.min(10.8, FARTHEST_TOWER / Math.max(Math.abs(Math.cos(angle)), Math.abs(Math.sin(angle))));
		List<Cell> way = sweep(start, angle, farthest - plant.between(0.0, 0.8), plant.between(4, 6));

		// Another way around what stands there, if there is something.
		for (int i = 1; i < ROUTES_TO_TRY && !way.stream().allMatch(plant::isFree); i++) {
			way = sweep(start.offset(0, i / 3, 0), angle + plant.between(-0.05, 0.05) * i, farthest - plant.between(0.0, 2.0), plant.between(4, 6));
		}

		Cell end = start;
		int thick = way.size() / 2;

		for (int i = 0; i < way.size(); i++) {
			Cell cell = way.get(i);

			if (!plant.branch(cell, PlantPart.WOOD)) {
				// What would have come after it is lost too, and is as good as asked for at the same place.
				for (int lost = i + 1; lost < way.size(); lost++) {
					plant.branch(cell, PlantPart.WOOD);
				}

				break;
			}

			if (i < thick) {
				plant.branch(cell.offset(0, -1, 0), PlantPart.WOOD);
			}

			end = cell;
		}

		for (int i = 4; i < way.size() && !way.get(i).equals(end); i += plant.between(2, 3)) {
			beard(plant, way.get(i));
		}

		double out = Math.hypot(end.x() - MIDDLE, end.z() - MIDDLE);

		if (out > 5) {
			// A tower that stands closer to the trunk is slimmer, so it stays clear of the highest one.
			Cell tip = plant.branch(end, new Cell(end.x(), top, end.z()));
			spire(plant, end.y() + 1, end.y(), tip, Math.min(plant.between(3.3, 3.8), out - 4.5));
		}
	}

	/** The blocks of a limb. Every block touches the next with a whole side. */
	private static List<Cell> sweep(Cell start, double angle, double far, int rise) {
		List<Cell> way = new ArrayList<>();
		Cell last = start;
		int steps = (int) Math.ceil(far * 2);

		for (int i = 1; i <= steps; i++) {
			double bend = Math.PI / 2 * i / steps;
			int x = (int) Math.round(MIDDLE + Math.cos(angle) * far * Math.sin(bend));
			int y = start.y() + (int) Math.round(rise * (1 - Math.cos(bend)));
			int z = (int) Math.round(MIDDLE + Math.sin(angle) * far * Math.sin(bend));

			for (Cell cell : List.of(new Cell(x, last.y(), last.z()), new Cell(x, last.y(), z), new Cell(x, y, z))) {
				if (!cell.equals(last)) {
					way.add(cell);
					last = cell;
				}
			}
		}

		return way;
	}

	/** Needles that hang from a limb. */
	private static void beard(PlantShape plant, Cell limb) {
		plant.cloud(limb, 1, 0, 0, 0.6);

		for (int down = plant.between(2, 4); down > 0; down--) {
			if (limb.y() - down >= LOWEST_LEAVES) {
				plant.fill(limb.offset(0, -down, 0), PlantPart.LEAVES);
			}
		}
	}

	/**
	 * Skirts of boughs around a stem, one above the other and smaller each time, up to a thin tip. Up to {@code thickTop}
	 * the stem is the thick trunk, and higher up it is one block wide.
	 */
	private static void spire(PlantShape plant, int bottom, int thickTop, Cell tip, double wide) {
		double turn = plant.between(0.0, FULL_TURN);
		int y = bottom;

		while (y < tip.y()) {
			double left = (double) (tip.y() - y) / (tip.y() - bottom);
			double reach = 1.1 + (wide - 1.1) * left;
			boolean isThick = y <= thickTop;
			skirt(plant, isThick ? MIDDLE : tip.x(), y, isThick ? MIDDLE : tip.z(), reach, turn);
			turn += 1.1;
			y += reach > 4 ? 4 : reach > 2.2 ? 3 : 2;
		}

		plant.cloud(tip, 0.7, 0, 0, 0);
		plant.fill(tip.offset(0, 1, 0), PlantPart.LEAVES);
		plant.fill(tip.offset(0, 2, 0), PlantPart.LEAVES);
	}

	/** Boughs that grow together near the stem and droop at their ends, which are further out than what is between them. */
	private static void skirt(PlantShape plant, double x, int y, double z, double reach, double turn) {
		int boughs = reach > 4 ? 7 : reach > 2 ? 5 : 4;
		double droop = reach > 4 ? 2.6 : reach > 2 ? 1.6 : 0.8;

		// Ribs one block lower, where the needles cover them. The leaves of small skirts are close enough to the stem.
		for (int i = 0; i < boughs && reach > 3; i++) {
			double angle = turn + FULL_TURN * i / boughs;
			int length = (int) Math.round(reach * 0.45);

			for (int out = 1; out <= length; out++) {
				if (!plant.branch(new Cell((int) Math.round(x + Math.cos(angle) * out), y - 1, (int) Math.round(z + Math.sin(angle) * out)), PlantPart.WOOD)) {
					break;
				}
			}
		}

		for (int column = (int) Math.floor(x - reach); column <= x + reach; column++) {
			for (int row = (int) Math.floor(z - reach); row <= z + reach; row++) {
				double far = Math.hypot(column - x, row - z);
				double bough = Math.cos(boughs * (Math.atan2(row - z, column - x) - turn));
				double out = far / (reach * (0.84 + 0.16 * bough) + 0.3);

				if (out > 1 || out > 0.8 && plant.random().nextInt(6) == 0 || Math.abs(column) > REACH || Math.abs(row) > REACH) {
					continue;
				}

				int top = y - (int) Math.round(droop * out * out);
				// As low as the needles further out, so there is no hole at a step.
				double next = Math.min(1, out + 1 / reach);
				int bottomOf = y - (int) Math.round(droop * next * next);

				for (int level = top; level >= Math.max(bottomOf, LOWEST_LEAVES); level--) {
					plant.fill(new Cell(column, level, row), PlantPart.LEAVES);
				}
			}
		}
	}
}
