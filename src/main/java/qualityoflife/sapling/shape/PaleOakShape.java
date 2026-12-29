package qualityoflife.sapling.shape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * An eerie old giant of the pale garden. Its gnarled trunk stands on roots like claws, and one can look through below
 * some of them. Heavy limbs rise from it, bend sharply and spread like antlers around an open middle. Their tines end
 * in torn clouds of leaves or stay bare, and long curtains of moss hang below them.
 */
public final class PaleOakShape {
	private static final double FULL_TURN = Math.PI * 2;
	/** The trunk is two blocks wide, so its middle is between blocks. */
	private static final double MIDDLE = 0.5;
	/** The furthest anything may be from the sides of the trunk, in x and z. */
	private static final int REACH = 12;
	private static final int ROOT_REACH = 4;
	private static final int CLAW_STEPS = 8;
	/** Moss hangs only from what is higher than the roots. */
	private static final int HIGHEST_ROOT = 6;
	private static final int SHORTEST_MOSS = 2;
	private static final int LONGEST_MOSS = 9;
	/** How many free blocks there are between moss and the ground. */
	private static final int BELOW_MOSS = 2;
	private static final int ROUTES_TO_TRY = 8;
	/** A limb that found less room than this has no tines, because their leaves would cover the trunk. */
	private static final int SHORTEST_LIMB = 2;
	/** Tines with leaves end at least this far within the reach of the plant, so the end of the wood stays hidden. */
	private static final int LEAFY_EDGE = 2;
	private static final int CURTAINS_TO_TRY = 60;
	/** Curtains are further apart than this, so there is a view between them. */
	private static final double CURTAIN_GAP = 4.5;

	private PaleOakShape() {
	}

	public static void draw(PlantShape plant) {
		int fork = plant.between(7, 9);
		plant.trunk(0, fork - 1, 2);

		// Bark on its top, because one can look down on it between the limbs.
		for (int i = 0; i < 4; i++) {
			plant.trunk(new Cell(i % 2, fork, i / 2), PlantPart.WOOD);
		}

		drawGirth(plant, fork);

		double turn = plant.between(0.0, FULL_TURN);
		drawClaws(plant, turn);

		int limbs = plant.between(5, 7);

		for (int i = 0; i < limbs; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.2, 0.2)) / limbs;
			drawLimb(plant, fork - i % 2, angle, i % 2 == 0);
		}

		drawMoss(plant);
	}

	/** Makes the trunk four blocks thick above the claws. Its sides end at different heights, and some corners have knots. */
	private static void drawGirth(PlantShape plant, int fork) {
		for (int out : new int[] {-1, 2}) {
			for (int along = 0; along <= 1; along++) {
				for (Cell side : List.of(new Cell(along, 0, out), new Cell(out, 0, along))) {
					int bottom = plant.between(3, 5);
					int top = fork - plant.between(0, 2);

					for (int y = bottom; y <= top; y++) {
						plant.branch(side.offset(0, y, 0), y == bottom || y == top ? PlantPart.WOOD : PlantPart.LOG_Y);
					}
				}
			}

			for (int corner : new int[] {-1, 2}) {
				// Only as high as the sides always are, so knots have something to hold on to.
				for (int y = plant.between(5, fork); y <= fork - 2; y++) {
					plant.branch(new Cell(out, y, corner), PlantPart.WOOD);
				}
			}
		}
	}

	/** Roots all around the trunk. Most are arches, and the others stand like walls. */
	private static void drawClaws(PlantShape plant, double turn) {
		int claws = plant.between(6, 8);

		for (int i = 0; i < claws; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.2, 0.2)) / claws;
			drawClaw(plant, angle, i % 3 != 2);
		}
	}

	/** An arch falls more and more steeply, and a wall steeply at first. Either ends where something is in its way. */
	private static void drawClaw(PlantShape plant, double angle, boolean arch) {
		int height = arch ? plant.between(5, HIGHEST_ROOT) : plant.between(3, 5);
		double far = plant.between(4.4, 5.4);
		Cell last = foot(angle, height);

		for (int i = 1; i <= CLAW_STEPS; i++) {
			double part = (double) i / CLAW_STEPS;
			double left = arch ? 1 - Math.pow(part, 3) : Math.pow(1 - part, 2);
			Cell next = around(angle, 1.4 + (far - 1.4) * part, (int) Math.round(height * left));

			if (outside(next) > ROOT_REACH) {
				break;
			}

			for (Cell cell : path(last, next)) {
				if (!plant.isFree(cell)) {
					return;
				}

				if (arch) {
					plant.branch(cell, PlantPart.WOOD);
				} else {
					plant.root(cell.x(), cell.z(), cell.y());
				}
			}

			last = next;
		}

		plant.root(last.x(), last.z(), last.y());
	}

	/** How many blocks a place is out from the sides of the trunk. */
	private static int outside(Cell cell) {
		return Math.max(Math.max(-cell.x(), cell.x() - 1), Math.max(-cell.z(), cell.z() - 1));
	}

	/**
	 * A limb like half an antler. It rises to its shoulder, bends and runs outwards to its elbow, and there it turns up
	 * again. Tines grow from both bends.
	 */
	private static void drawLimb(PlantShape plant, int height, double angle, boolean high) {
		double reach = high ? plant.between(7.8, 9.0) : plant.between(10.0, 10.8);
		double side = plant.random().nextBoolean() ? 1.0 : -1.0;
		Cell start = foot(angle, height);
		Cell shoulder = start;
		Cell elbow = start;

		// The later routes climb over what stands in the way.
		for (int i = 0; i < ROUTES_TO_TRY; i++) {
			double way = angle + plant.between(-0.04, 0.04) * i;
			shoulder = around(way, high ? plant.between(3.4, 4.2) : plant.between(4.4, 5.4), height + (high ? 5 : plant.between(2, 3)) + i / 4);
			elbow = around(way + side * plant.between(0.25, 0.45), reach * plant.between(0.72, 0.82), shoulder.y() + (high ? plant.between(0, 1) : plant.between(-1, 0)));

			if (isClear(plant, start, shoulder) && isClear(plant, shoulder, elbow)) {
				break;
			}
		}

		Cell first = heavy(plant, start, shoulder);
		Cell second = bark(plant, first, elbow);
		bark(plant, first.offset(0, -1, 0), second.offset(0, -1, 0));

		if (outside(second) < SHORTEST_LIMB) {
			return;
		}

		if (high) {
			// One of the two upper tines is dead, so bare forks stand out between the clouds.
			boolean deadTip = plant.random().nextBoolean();
			drawTine(plant, second, angle, 2, plant.between(4, 5), deadTip);
			drawTine(plant, first, angle - side * plant.between(0.7, 1.1), 2, plant.between(5, 6), !deadTip);
		} else {
			drawTine(plant, second, angle, 2, plant.between(3, 5), false);
			drawTine(plant, first, angle - side * plant.between(0.7, 1.1), 2, plant.between(3, 5), plant.random().nextInt(3) == 0);
		}

		// The lowest tine goes out nearly level. Only some high limbs have it, so there is sky between them and the wide ones.
		if (!high || plant.random().nextBoolean()) {
			drawTine(plant, second, angle + side * plant.between(0.7, 1.1), 3, plant.between(0, 1), plant.random().nextInt(3) == 0);
		}
	}

	/** Goes outwards first and then up, like the tine of an antler. It is either dead or carries leaves. */
	private static void drawTine(PlantShape plant, Cell from, double angle, int out, int rise, boolean dead) {
		// Not all of them reach equally far, or the clouds would end in one straight line.
		int edge = dead ? plant.between(0, 1) : LEAFY_EDGE + plant.between(0, 2);
		Cell bend = bark(plant, from, within(towards(from, angle, out, rise / 3), edge));
		Cell end = bark(plant, bend, within(towards(bend, angle, 0.7, rise - rise / 3), edge));

		if (dead) {
			drawFork(plant, end, angle);
		} else {
			drawLeaves(plant, end, angle);
		}
	}

	/** The bare end of a dead tine. */
	private static void drawFork(PlantShape plant, Cell from, double angle) {
		double side = plant.random().nextBoolean() ? 1.0 : -1.0;
		bark(plant, from, within(towards(from, angle, plant.between(0.6, 1.4), plant.between(2, 3)), 0));
		Cell bend = bark(plant, from, within(towards(from, angle + side * plant.between(1.2, 2.2), plant.between(1.8, 2.6), plant.between(0, 1)), 0));
		bark(plant, bend, within(towards(bend, angle + side * 1.6, 0.7, plant.between(1, 2)), 0));
	}

	/** Leaves like a shred of fog: a cloud with a smaller one on each side. */
	private static void drawLeaves(PlantShape plant, Cell end, double angle) {
		double wide = plant.between(2.3, 3.0);
		plant.cloud(within(end, wide), wide, 1.2, 0.8, 0.55);

		for (int side = -1; side <= 1; side += 2) {
			double small = plant.between(1.4, 2.0);
			double way = angle + side * plant.between(1.1, 1.9);
			Cell middle = within(towards(end, way, wide + 0.8, plant.between(-1, 1)), small + plant.between(0, 2));
			bark(plant, end, new Cell((end.x() + middle.x()) / 2, end.y(), (end.z() + middle.z()) / 2));
			plant.cloud(middle, small, 1, 0.7, 0.55);
		}
	}

	/** Curtains of moss below limbs and leaves, with gaps between them. */
	private static void drawMoss(PlantShape plant) {
		// Leaves that are too far from a log to stay hold no moss.
		Set<Cell> leaves = plant.leafDistances().keySet();
		List<Cell> holders = plant.parts().entrySet().stream().filter(entry -> entry.getValue().isWood() || leaves.contains(entry.getKey())).map(Map.Entry::getKey)
				.filter(cell -> cell.y() > HIGHEST_ROOT && plant.get(cell.offset(0, -1, 0)) == null).toList();
		List<Cell> curtains = new ArrayList<>();

		for (int i = 0; i < CURTAINS_TO_TRY && !holders.isEmpty(); i++) {
			Cell middle = holders.get(plant.random().nextInt(holders.size()));

			if (curtains.stream().allMatch(other -> Math.hypot(other.x() - middle.x(), other.z() - middle.z()) > CURTAIN_GAP)) {
				curtains.add(middle);
				drawCurtain(plant, holders, middle);
			}
		}
	}

	/** Strands side by side, the longest in the middle. */
	private static void drawCurtain(PlantShape plant, List<Cell> holders, Cell middle) {
		double angle = plant.between(0.0, FULL_TURN);
		int wide = plant.between(1, 3);
		int longest = plant.between(4, LONGEST_MOSS);

		for (int i = -wide; i <= wide; i++) {
			Cell column = towards(middle, angle, i, 0);
			int length = longest - Math.abs(i) * longest / (wide + 1) + plant.between(-1, 1);
			holders.stream().filter(holder -> holder.x() == column.x() && holder.z() == column.z())
					.min(Comparator.comparingInt(holder -> Math.abs(holder.y() - middle.y())))
					.ifPresent(holder -> drawStrand(plant, holder, Math.clamp(length, SHORTEST_MOSS, LONGEST_MOSS)));
		}
	}

	private static void drawStrand(PlantShape plant, Cell holder, int length) {
		int room = 0;

		while (room < length + BELOW_MOSS && plant.isFree(holder.offset(0, -room - 1, 0)) && plant.get(holder.offset(0, -room - 1, 0)) == null) {
			room++;
		}

		int fits = room - BELOW_MOSS;

		if (fits >= SHORTEST_MOSS) {
			for (int down = 1; down <= fits; down++) {
				plant.fill(holder.offset(0, -down, 0), PlantPart.MOSS);
			}
		}
	}

	/** The block of the trunk that a limb starts from. */
	private static Cell foot(double angle, int height) {
		return new Cell(Math.cos(angle) > 0 ? 1 : 0, height, Math.sin(angle) > 0 ? 1 : 0);
	}

	/** A branch of two by two blocks. Returns where it ended. */
	private static Cell heavy(PlantShape plant, Cell from, Cell to) {
		int x = Math.abs(to.x() - from.x());
		int y = Math.abs(to.y() - from.y());
		int z = Math.abs(to.z() - from.z());
		Cell one = x >= Math.max(y, z) ? new Cell(0, 1, 0) : new Cell(1, 0, 0);
		Cell other = z > Math.max(x, y) ? new Cell(0, 1, 0) : new Cell(0, 0, 1);
		Cell end = bark(plant, from, to);

		for (Cell row : List.of(one, other, one.offset(other.x(), other.y(), other.z()))) {
			bark(plant, from.offset(row.x(), row.y(), row.z()), end.offset(row.x(), row.y(), row.z()));
		}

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

	private static boolean isClear(PlantShape plant, Cell from, Cell to) {
		return path(from, to).stream().allMatch(plant::isFree);
	}

	/** The way of a straight branch, without the block it starts from. Every block touches the next with a whole side. */
	private static List<Cell> path(Cell from, Cell to) {
		int steps = Math.max(Math.max(Math.abs(to.x() - from.x()), Math.abs(to.y() - from.y())), Math.abs(to.z() - from.z()));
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

	/** A place at a distance from the middle of the trunk. */
	private static Cell around(double angle, double distance, int height) {
		return new Cell((int) Math.round(MIDDLE + Math.cos(angle) * distance), height, (int) Math.round(MIDDLE + Math.sin(angle) * distance));
	}

	private static Cell towards(Cell from, double angle, double distance, int rise) {
		return from.offset((int) Math.round(Math.cos(angle) * distance), rise, (int) Math.round(Math.sin(angle) * distance));
	}

	/** The same place, or closer to the trunk if it isn't at least {@code edge} blocks within the reach of the plant. */
	private static Cell within(Cell cell, double edge) {
		int most = REACH - (int) Math.ceil(edge);
		return new Cell(Math.clamp(cell.x(), -most, most + 1), cell.y(), Math.clamp(cell.z(), -most, most + 1));
	}
}
