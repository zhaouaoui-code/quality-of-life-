package qualityoflife.sapling.shape;

import java.util.ArrayList;
import java.util.List;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * A dark oak like a wide umbrella. Tall buttresses hold up the trunk, and long limbs run out from it nearly level, in
 * two tiers. They carry broad thin plates of leaves that overlap like roof tiles and droop at the edge, so it is dark
 * and sheltered below.
 */
public final class DarkOakShape {
	private static final double FULL_TURN = Math.PI * 2;
	/** The trunk is two blocks wide, so its middle is between blocks. */
	private static final double MIDDLE = 0.5;
	private static final double FARTHEST_LEAVES = 13.0;
	/** How much further from the middle of a plate the leaves beside a leaf are, at the edge. */
	private static final double NEXT_LEAF = 1.25;
	private static final int ROUTES_TO_TRY = 8;

	private DarkOakShape() {
	}

	public static void draw(PlantShape plant) {
		int lower = plant.between(7, 8);
		int upper = lower + 5;
		plant.trunk(0, upper, 2);
		drawFoot(plant);

		double turn = plant.between(0.0, FULL_TURN);
		int limbs = plant.between(5, 6);

		// Every second plate lies a bit higher, so its edge covers the one beside it.
		for (int i = 0; i < limbs; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / limbs;
			drawLimb(plant, lower - i % 2, angle, plant.between(6.8, 9.4), plant.between(4.0, 4.8), plant.between(4.8, 5.6));
		}

		int upperLimbs = plant.between(3, 4);

		for (int i = 0; i < upperLimbs; i++) {
			double angle = turn + FULL_TURN * (i + 0.5 + plant.between(-0.15, 0.15)) / upperLimbs;
			drawLimb(plant, upper - i % 2, angle, plant.between(4.0, 5.4), plant.between(3.6, 4.4), plant.between(4.2, 5.2));
		}

		drawCap(plant, upper, turn);
	}

	/** A ring of wood around the trunk, and thin tall buttresses that run out from it. */
	private static void drawFoot(PlantShape plant) {
		for (int along = 0; along <= 1; along++) {
			plant.root(-1, along, plant.between(0, 3));
			plant.root(2, along, plant.between(0, 3));
			plant.root(along, -1, plant.between(0, 3));
			plant.root(along, 2, plant.between(0, 3));
		}

		int buttresses = plant.between(5, 6);
		double turn = plant.between(0.0, FULL_TURN);

		for (int i = 0; i < buttresses; i++) {
			drawButtress(plant, turn + FULL_TURN * (i + plant.between(-0.2, 0.2)) / buttresses);
		}
	}

	/** Falls steeply beside the trunk and gently at its end. */
	private static void drawButtress(PlantShape plant, double angle) {
		int height = plant.between(4, 7);
		double x = MIDDLE + Math.cos(angle) * 1.9;
		double z = MIDDLE + Math.sin(angle) * 1.9;
		double way = angle;

		for (int out = 1; out <= 4 && height >= 0; out++) {
			Cell cell = new Cell((int) Math.round(x), height, (int) Math.round(z));
			plant.root(cell.x(), cell.z(), height);
			height -= Math.max(1, height / 2);

			// Something is in the way of the root, so the next part would have nothing to hold on to.
			if (plant.get(new Cell(cell.x(), Math.max(height, 0), cell.z())) == null) {
				return;
			}

			way += plant.between(-0.2, 0.2);
			x += Math.cos(way);
			z += Math.sin(way);
		}
	}

	/** A long crooked limb that is thick at the trunk, with a plate of leaves on its end. */
	private static void drawLimb(PlantShape plant, int height, double angle, double reach, double length, double width) {
		Cell start = new Cell(Math.cos(angle) > 0 ? 1 : 0, height, Math.sin(angle) > 0 ? 1 : 0);
		Cell bend = start;
		Cell tip = start;

		// The later routes climb over what stands in the way.
		for (int i = 0; i < ROUTES_TO_TRY; i++) {
			double way = angle + plant.between(-0.03, 0.03) * i;
			bend = around(way + plant.between(-0.3, 0.3), reach * plant.between(0.45, 0.6), height + plant.between(0, 1) + i / 3);
			tip = around(way, reach, Math.max(height + 1, bend.y()));

			if (isClear(plant, start, bend) && isClear(plant, bend, tip)) {
				break;
			}
		}

		// The second row lies across the way the limb goes, and the short one below holds up the thick end like a bracket.
		boolean alongX = Math.abs(Math.cos(angle)) > Math.abs(Math.sin(angle));
		int x = alongX ? 0 : 1;
		int z = alongX ? 1 : 0;
		Cell middle = bark(plant, start, bend);
		bark(plant, start.offset(x, 0, z), middle.offset(x, 0, z));
		bark(plant, start.offset(0, -1, 0), new Cell((start.x() + middle.x()) / 2, start.y() - 1, (start.z() + middle.z()) / 2));
		Cell end = bark(plant, middle, tip);

		if (length(start, end) >= 3) {
			drawPlate(plant, end, angle, length, width);
		}
	}

	/** The plate in the middle, which closes the roof. */
	private static void drawCap(PlantShape plant, int upper, double angle) {
		Cell top = bark(plant, new Cell(0, upper, 0), new Cell(plant.between(0, 1), upper + plant.between(2, 3), plant.between(0, 1)));
		drawPlate(plant, top, angle, plant.between(3.0, 3.8), plant.between(3.0, 3.8));
	}

	/**
	 * A thin plate of leaves on ribs, highest in the middle and lowest where it is farthest from the trunk.
	 * {@code length} and {@code width} count from its middle.
	 */
	private static void drawPlate(PlantShape plant, Cell middle, double angle, double length, double width) {
		for (int side = -1; side <= 1; side++) {
			double reach = (side == 0 ? length : width) * 0.5;
			double way = angle + side * plant.between(0.9, 1.4);
			bark(plant, middle, middle.offset((int) Math.round(Math.cos(way) * reach), 0, (int) Math.round(Math.sin(way) * reach)));
		}

		double waves = plant.between(0.0, FULL_TURN);
		int most = (int) Math.ceil(Math.max(length, width) * 1.2);

		for (int x = -most; x <= most; x++) {
			for (int z = -most; z <= most; z++) {
				double along = (x * Math.cos(angle) + z * Math.sin(angle)) / length;
				double across = (z * Math.cos(angle) - x * Math.sin(angle)) / width;
				double edge = 1.0 + 0.14 * Math.sin(3 * Math.atan2(across, along) + waves);
				double distance = Math.hypot(along, across) / edge;
				Cell column = middle.offset(x, 0, z);

				if (distance > 1.0 || distance > 0.85 && plant.random().nextInt(3) == 0 || Math.hypot(column.x() - MIDDLE, column.z() - MIDDLE) > FARTHEST_LEAVES) {
					continue;
				}

				int top = plateHeight(distance, along);
				int bottom = Math.min(top, distance < 0.6 ? 0 : 1);

				// Goes down as far as the next leaves further out, so there is no hole at a step. Some of the edge hangs down.
				if (distance * NEXT_LEAF < 1.0 || plant.random().nextInt(3) == 0) {
					bottom = Math.min(bottom, plateHeight(distance * NEXT_LEAF, along * NEXT_LEAF));
				}

				// No bare ribs on top of the plate.
				PlantPart rib = plant.get(column.offset(0, top, 0));

				if (rib != null && rib.isWood()) {
					top++;
				}

				for (int y = top; y >= bottom; y--) {
					plant.fill(column.offset(0, y, 0), PlantPart.LEAVES);
				}
			}
		}
	}

	/** How high a plate is above its limb. {@code distance} is 0 in the middle and 1 at the edge. */
	private static int plateHeight(double distance, double along) {
		return (int) Math.round(1.2 - 1.6 * distance * distance - 0.3 * along);
	}

	/** A straight branch with bark on every side, because crooked logs would show their cut ends at every step. */
	private static Cell bark(PlantShape plant, Cell from, Cell to) {
		Cell end = from;
		Cell obstacle = null;

		for (Cell cell : path(from, to)) {
			// All that would have come after an obstacle is lost too, so the plant has to hear of each block.
			Cell next = obstacle == null ? cell : obstacle;

			if (plant.branch(next, PlantPart.WOOD)) {
				end = next;
			} else {
				obstacle = next;
			}
		}

		return end;
	}

	/** A place at a distance from the middle of the trunk. */
	private static Cell around(double angle, double distance, int height) {
		return new Cell((int) Math.round(MIDDLE + Math.cos(angle) * distance), height, (int) Math.round(MIDDLE + Math.sin(angle) * distance));
	}

	private static boolean isClear(PlantShape plant, Cell from, Cell to) {
		return path(from, to).stream().allMatch(plant::isFree);
	}

	/** The way of a straight branch, without the block it starts from. Every block touches the next with a whole side. */
	private static List<Cell> path(Cell from, Cell to) {
		int steps = length(from, to);
		List<Cell> path = new ArrayList<>();
		Cell last = from;

		for (int i = 1; i <= steps; i++) {
			double part = (double) i / steps;
			int x = from.x() + (int) Math.round((to.x() - from.x()) * part);
			int y = from.y() + (int) Math.round((to.y() - from.y()) * part);
			int z = from.z() + (int) Math.round((to.z() - from.z()) * part);

			for (Cell cell : List.of(new Cell(x, last.y(), last.z()), new Cell(x, last.y(), z), new Cell(x, y, z))) {
				if (!cell.equals(last)) {
					path.add(cell);
					last = cell;
				}
			}
		}

		return path;
	}

	private static int length(Cell from, Cell to) {
		return Math.max(Math.max(Math.abs(to.x() - from.x()), Math.abs(to.y() - from.y())), Math.abs(to.z() - from.z()));
	}
}
