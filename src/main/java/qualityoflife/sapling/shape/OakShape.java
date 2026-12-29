package qualityoflife.sapling.shape;

import java.util.ArrayList;
import java.util.List;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * An ancient great oak. A short massive trunk stands on thick roots and splits low into heavy crooked limbs, which go
 * outwards first and then turn up. Every bough carries its own cloud of leaves, and together they make a wide dome
 * with sky in between.
 */
public final class OakShape {
	private static final double FULL_TURN = Math.PI * 2;
	/** How far boughs, and the middle of small clouds, may be from the trunk. Leaves reach further by themselves. */
	private static final double FARTHEST_BOUGH = 9.2;
	private static final double FARTHEST_LEAVES = 10.2;
	/** How much lower the dome gets with the square of the distance from the trunk. */
	private static final double DOME_SLOPE = 0.055;
	/** Leaves room to walk under the limbs. */
	private static final int LOWEST_LIMB = 4;
	private static final double SMALL_CLOUD = 1.7;
	private static final int ROUTES_TO_TRY = 8;

	private OakShape() {
	}

	public static void draw(PlantShape plant) {
		int fork = plant.between(5, 7);
		plant.trunk(0, fork, 1);
		drawFoot(plant, fork);

		int top = plant.between(16, 18);
		int limbs = plant.between(5, 7);
		double turn = plant.between(0.0, FULL_TURN);

		for (int i = 0; i < limbs; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.22, 0.22)) / limbs;
			drawLimb(plant, new Cell(0, Math.max(LOWEST_LIMB, fork - i % 3), 0), angle, top);
		}

		drawLeader(plant, new Cell(0, fork, 0), turn + plant.between(-0.5, 0.5), top);
	}

	/** Makes the trunk three blocks thick, and lets roots run out from it. */
	private static void drawFoot(PlantShape plant, int fork) {
		for (int side = -1; side <= 1; side += 2) {
			plant.root(side, 0, fork);
			plant.root(0, side, fork);
			plant.root(side, side, plant.between(fork - 3, fork));
			plant.root(side, -side, plant.between(fork - 3, fork));
		}

		int roots = plant.between(4, 6);
		double turn = plant.between(0.0, FULL_TURN);

		for (int i = 0; i < roots; i++) {
			drawRoot(plant, turn + FULL_TURN * (i + plant.between(-0.25, 0.25)) / roots);
		}
	}

	/** A crooked root that gets lower with every step. */
	private static void drawRoot(PlantShape plant, double angle) {
		int height = plant.between(2, 3);
		double x = Math.cos(angle) * 2;
		double z = Math.sin(angle) * 2;
		double way = angle;

		for (int out = 2; out <= 4 && height >= 0; out++) {
			Cell cell = new Cell((int) Math.round(x), height, (int) Math.round(z));
			plant.root(cell.x(), cell.z(), height);
			height -= out == 2 ? plant.between(1, 2) : 1;

			// Something is in the way of the root, so the next part would have nothing to hold on to.
			if (plant.get(new Cell(cell.x(), Math.max(height, 0), cell.z())) == null) {
				return;
			}

			way += plant.between(-0.3, 0.3);
			x += Math.cos(way);
			z += Math.sin(way);
		}
	}

	/** A heavy limb: outwards to the knee, up to the elbow, and there it divides. */
	private static void drawLimb(PlantShape plant, Cell start, double angle, int top) {
		Cell knee = start;
		Cell elbow = start;

		// The first routes run low. The later ones climb over what stands in the way.
		for (int i = 0; i < ROUTES_TO_TRY; i++) {
			double way = angle + plant.between(-0.04, 0.04) * i;
			knee = towards(start, way, plant.between(3.4, 4.8), plant.between(0, 2) + i / 3);
			elbow = towards(knee, way + plant.between(-0.7, 0.7), plant.between(2.0, 3.2), plant.between(2, 4));

			if (isClear(plant, start, knee) && isClear(plant, knee, elbow)) {
				break;
			}
		}

		Cell bend = heavyBranch(plant, start, knee, angle);

		if (length(start, bend) < 2) {
			return;
		}

		Cell end = bark(plant, bend, elbow);
		// One bough goes on outwards, one rises and fills the shoulder of the dome, and some limbs have a third.
		drawBough(plant, end, angle + plant.between(-0.35, 0.35), plant.between(2.6, 4.2), plant.between(0, 2), plant.between(2.4, 3.0), top);
		drawBough(plant, end, angle + plant.between(1.8, 4.4), plant.between(1.0, 2.6), plant.between(4, 6), plant.between(2.0, 2.7), top);

		if (plant.random().nextInt(5) < 2) {
			double side = plant.random().nextBoolean() ? 1.0 : -1.0;
			drawBough(plant, bend, angle + side * plant.between(0.7, 1.1), plant.between(3.4, 4.6), plant.between(2, 4), plant.between(1.8, 2.3), top);
		}
	}

	/** The limb in the middle, which carries the top of the dome. */
	private static void drawLeader(PlantShape plant, Cell start, double angle, int top) {
		Cell bend = heavyBranch(plant, start, towards(start, angle, plant.between(0.8, 1.8), 4), angle);
		Cell end = bark(plant, bend, towards(bend, angle + plant.between(1.8, 3.6), plant.between(1.0, 2.0), 3));
		int boughs = plant.between(3, 4);

		for (int i = 0; i < boughs; i++) {
			double way = angle + FULL_TURN * (i + plant.between(-0.2, 0.2)) / boughs;
			drawBough(plant, end, way, plant.between(2.0, 3.6), plant.between(3, 6) - i, plant.between(2.1, 2.7), top);
		}
	}

	/** A thin crooked branch with leaves on its end. */
	private static void drawBough(PlantShape plant, Cell start, double angle, double reach, int rise, double leaves, int top) {
		Cell tip = underDome(within(towards(start, angle, reach, rise), FARTHEST_BOUGH), top);
		Cell middle = bark(plant, start, towards(start, angle + plant.between(-0.4, 0.4), reach / 2, (tip.y() - start.y()) / 2));
		Cell end = bark(plant, middle, tip);
		// Even without room for the bough, the limb it starts from needs some leaves on its end.
		drawLeaves(plant, end, length(start, end) >= 2 ? leaves : SMALL_CLOUD);
	}

	/** A large cloud with one or two small ones at its side, so none of them is a ball. */
	private static void drawLeaves(PlantShape plant, Cell end, double wide) {
		plant.cloud(end.offset(0, 1, 0), wide, 1.5, 1, 0.45);
		double angle = plant.between(0.0, FULL_TURN);

		for (int i = plant.between(1, 2); i > 0; i--) {
			Cell side = within(towards(end, angle, plant.between(1.8, 2.6), plant.between(0, 1)), FARTHEST_LEAVES);
			plant.cloud(side, plant.between(1.4, 2.0), 1, 1, 0.5);
			angle += plant.between(1.8, 3.6);
		}

		// A few tips hang down, so the crown isn't flat from below.
		for (int i = 0; i < 4; i++) {
			Cell tip = towards(end, plant.between(0.0, FULL_TURN), plant.between(0.8, wide * 0.7), -1);

			for (int down = plant.between(1, 2); down > 0 && tip.y() >= LOWEST_LIMB; down--) {
				plant.fill(tip, PlantPart.LEAVES);
				tip = tip.offset(0, -1, 0);
			}
		}
	}

	/** A branch of two by two blocks. Returns where it ended. */
	private static Cell heavyBranch(PlantShape plant, Cell from, Cell to, double angle) {
		// The second row lies across the way the branch goes.
		boolean alongX = Math.abs(Math.cos(angle)) > Math.abs(Math.sin(angle));
		int x = alongX ? 0 : 1;
		int z = alongX ? 1 : 0;
		Cell end = bark(plant, from, to);
		bark(plant, from.offset(0, 1, 0), end.offset(0, 1, 0));
		bark(plant, from.offset(x, 0, z), end.offset(x, 0, z));
		bark(plant, from.offset(x, 1, z), end.offset(x, 1, z));
		return end;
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

	private static Cell towards(Cell from, double angle, double distance, int rise) {
		return from.offset((int) Math.round(Math.cos(angle) * distance), rise, (int) Math.round(Math.sin(angle) * distance));
	}

	/** Pulls a place back towards the trunk if it is too far out. */
	private static Cell within(Cell cell, double farthest) {
		double distance = Math.hypot(cell.x(), cell.z());

		if (distance <= farthest) {
			return cell;
		}

		double part = farthest / distance;
		return new Cell((int) Math.round(cell.x() * part), cell.y(), (int) Math.round(cell.z() * part));
	}

	/** Lowers a place that would stick out of the dome. */
	private static Cell underDome(Cell cell, int top) {
		double roof = top - DOME_SLOPE * (cell.x() * cell.x() + cell.z() * cell.z());
		return new Cell(cell.x(), Math.min(cell.y(), (int) Math.round(roof)), cell.z());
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
