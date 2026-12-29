package qualityoflife.sapling.shape;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * A huge warped fungus like a chandelier. A twisted stem opens into one great blossom at the top, whose petals point up
 * like the spikes of a crown, with light shining out between them. On the way up it sends out arms in a spiral, which
 * turn up into smaller blossoms with a candle of shroomlight in each.
 */
public final class WarpedShape {
	/** Only where the ceiling is low. */
	private static final int LOWEST = 20;
	private static final int LOW = 25;
	private static final int HIGHEST = 28;
	/** How high the great blossom is, if there is room for all of it. */
	private static final int DEPTH = 8;
	/** The great blossom starts no lower than this, so there is room for the arms below it. */
	private static final int LOWEST_THROAT = 13;

	private static final List<Cell> SIDES = List.of(new Cell(1, 0, 0), new Cell(-1, 0, 0), new Cell(0, 0, 1), new Cell(0, 0, -1));

	private WarpedShape() {
	}

	public static void draw(PlantShape plant) {
		int height = height(plant);
		int depth = Math.min(DEPTH, height - LOWEST_THROAT - 1);
		int throat = height - depth - 1;
		double turn = plant.random().nextBoolean() ? 1 : -1;
		stem(plant, throat, turn * plant.between(0.32, 0.45));
		arms(plant, throat, turn);

		Funnel funnel = new Funnel(plant.between(10.6, 11.8), depth, depth * 0.33, plant.between(6, 7), plant.between(0.0, Math.TAU));
		Cell top = new Cell(0, throat, 0);
		ribs(plant, top, funnel);
		funnel(plant, top, funnel);
		lamp(plant, top, depth);
	}

	/** The stem goes on through the great blossom and ends in a lamp that lights it from inside. */
	private static void lamp(PlantShape plant, Cell throat, int depth) {
		plant.branch(throat, throat.offset(0, depth - 3, 0));

		for (int y = depth - 3; y <= depth; y++) {
			int wide = y == depth ? 0 : 1;

			for (int x = -wide; x <= wide; x++) {
				for (int z = -wide; z <= wide; z++) {
					if (Math.abs(x) + Math.abs(z) <= 1) {
						plant.fill(throat.offset(x, y, z), PlantPart.LIGHT);
					}
				}
			}
		}
	}

	/** As high as it likes to be, or lower if the ceiling of the Nether is. */
	private static int height(PlantShape plant) {
		int wanted = plant.between(LOW, HIGHEST);
		int room = LOWEST;

		while (room < wanted && plant.isFree(new Cell(0, room, 0))) {
			room++;
		}

		return room;
	}

	/** A straight core with strands that wind around it. The higher, the fewer. */
	private static void stem(PlantShape plant, int top, double twist) {
		plant.trunk(0, top, 1);

		double toes = plant.between(0.0, Math.TAU);

		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				double foot = 2.6 + 0.8 * Math.sin(4 * Math.atan2(z, x) + toes) - Math.hypot(x, z);

				if ((x != 0 || z != 0) && foot > 0) {
					plant.root(x, z, (int) Math.round(foot * 1.7));
				}
			}
		}

		for (int y = 1; y <= top; y++) {
			int strands = y < top * 0.35 ? 3 : 2;

			for (int i = 0; i < strands; i++) {
				double angle = twist * y + Math.TAU * i / strands;
				int x = (int) Math.round(Math.cos(angle));
				int z = (int) Math.round(Math.sin(angle));
				plant.branch(new Cell(x, y, z), PlantPart.LOG_Y);

				if (x != 0 && z != 0) {
					// A corner alone would touch the core by an edge only.
					plant.branch(new Cell(x, y, 0), PlantPart.LOG_Y);
				}
			}
		}
	}

	/** Once around the stem, the lowest arms reaching out the furthest. */
	private static void arms(PlantShape plant, int throat, double turn) {
		int arms = plant.between(4, 6);
		double angle = plant.between(0.0, Math.TAU);

		for (int i = 0; i < arms; i++) {
			double up = (double) i / (arms - 1);
			// The more there are, the smaller they stay, so you can see between them.
			double wide = plant.between(4.8, 5.4) - 0.35 * arms - 1.2 * up;
			double far = plant.between(7.6, 8.6) - 2.4 * up;
			int y = 5 + (int) Math.round((throat - 13) * up);
			arm(plant, y, angle, far, plant.between(3, 4), wide);
			angle += turn * Math.TAU / arms * plant.between(0.9, 1.15);
		}
	}

	/** Grows out of the stem, then bends up and opens into a small blossom. */
	private static void arm(PlantShape plant, int y, double angle, double far, int rise, double wide) {
		Cell last = new Cell(0, y, 0);

		for (int i = 1; i <= 4; i++) {
			double out = far * Math.sin(Math.PI / 2 * i / 4);
			double up = rise * (1 - Math.cos(Math.PI / 2 * i / 4));
			Cell next = new Cell((int) Math.round(Math.cos(angle) * out), y + (int) Math.round(up), (int) Math.round(Math.sin(angle) * out));
			Cell end = limb(plant, last, next);

			if (i <= 2) {
				// Twice as thick close to the stem.
				limb(plant, last.offset(0, -1, 0), end.offset(0, -1, 0));
			}

			last = end;

			if (!end.equals(next)) {
				break;
			}
		}

		double reached = Math.hypot(last.x(), last.z());

		if (reached > 3) {
			// An arm that was cut short holds a smaller blossom, so it stays clear of the stem.
			double radius = Math.min(wide, reached - 1.5);
			int depth = (int) Math.round(radius * 1.1);
			funnel(plant, last, new Funnel(radius, depth, 0.8, 5, plant.between(0.0, Math.TAU)));

			// Like the candles of a chandelier.
			for (int up = 1; up <= depth + 2; up++) {
				plant.fill(last.offset(0, up, 0), PlantPart.LIGHT);
			}
		}
	}

	/**
	 * Like a straight branch, but never cuts a corner, so all of its blocks touch by their sides. It has bark on every
	 * side, because it would show the ends of its logs at every turn.
	 */
	private static Cell limb(PlantShape plant, Cell from, Cell to) {
		Cell last = from;

		while (!last.equals(to)) {
			int x = to.x() - last.x();
			int y = to.y() - last.y();
			int z = to.z() - last.z();
			Cell next;

			if (Math.abs(x) >= Math.max(Math.abs(y), Math.abs(z))) {
				next = last.offset(Integer.signum(x), 0, 0);
			} else if (Math.abs(z) >= Math.abs(y)) {
				next = last.offset(0, 0, Integer.signum(z));
			} else {
				next = last.offset(0, Integer.signum(y), 0);
			}

			if (!plant.branch(next, PlantPart.WOOD)) {
				return last;
			}

			last = next;
		}

		return last;
	}

	/** Strands of the stem that run up below the great blossom, one to each petal. */
	private static void ribs(PlantShape plant, Cell throat, Funnel funnel) {
		for (int i = 0; i < funnel.petals; i++) {
			double angle = (funnel.angle + Math.TAU * (i + plant.between(-0.08, 0.08))) / funnel.petals;
			double far = funnel.wide * plant.between(0.55, 0.85);
			int parts = (int) Math.ceil(far);
			Cell last = throat.offset(0, -2, 0);

			for (int part = 1; part <= parts; part++) {
				int x = (int) Math.round(Math.cos(angle) * far * part / parts);
				int z = (int) Math.round(Math.sin(angle) * far * part / parts);
				Cell next = throat.offset(x, funnel.bottom(x, z) - 1, z);
				last = limb(plant, last, next);

				if (!last.equals(next)) {
					break;
				}
			}
		}
	}

	/** A trumpet that rises steeply around its throat. Its rim has petals that stand up and reach out, and notches between them. */
	private record Funnel(double wide, int depth, double wave, int petals, double angle) {
		/** From 1 in the middle of a petal to -1 between two of them. */
		private double petal(int x, int z) {
			return Math.cos(this.petals * Math.atan2(z, x) - this.angle);
		}

		double out(int x, int z) {
			return Math.hypot(x, z) / (this.wide * (0.88 + 0.12 * petal(x, z)));
		}

		private boolean isRim(int x, int z) {
			return out(x, z) <= 1 && SIDES.stream().anyMatch(side -> out(x + side.x(), z + side.z()) > 1);
		}

		int top(int x, int z) {
			double out = isRim(x, z) ? 1.05 : Math.min(1, out(x, z));
			return (int) Math.round((this.depth - this.wave) * Math.pow(out, 0.7) + this.wave * out * out * petal(x, z));
		}

		/** As low as what is beside it, so the blossom has no gaps where it is steep. */
		int bottom(int x, int z) {
			return Math.min(top(x, z), SIDES.stream().mapToInt(side -> top(x + side.x(), z + side.z())).min().orElseThrow());
		}
	}

	/** A thin bowl with light in its middle and a few lamps below its rim. */
	private static void funnel(PlantShape plant, Cell throat, Funnel funnel) {
		Map<Cell, PlantPart> cap = new LinkedHashMap<>();
		List<Cell> below = new ArrayList<>();
		int reach = (int) Math.ceil(funnel.wide);

		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				if (funnel.out(x, z) > 1) {
					continue;
				}

				int top = funnel.top(x, z);
				int bottom = funnel.bottom(x, z);

				for (int y = bottom; y <= top; y++) {
					cap.put(throat.offset(x, y, z), PlantPart.LEAVES);
				}

				if (Math.hypot(x, z) < funnel.wide * 0.2) {
					cap.put(throat.offset(x, top + 1, z), PlantPart.LIGHT);
				}

				if (funnel.out(x, z) > 0.7) {
					below.add(throat.offset(x, bottom - 1, z));
				}
			}
		}

		spread(plant, cap);

		for (int i = (int) Math.round(funnel.wide * 0.9); i > 0; i--) {
			Cell lamp = below.get(plant.between(0, below.size() - 1));

			if (plant.get(lamp.offset(0, 1, 0)) == PlantPart.LEAVES) {
				plant.fill(lamp, PlantPart.LIGHT);
			}
		}
	}

	/** Lets a cap grow outwards from the wood that holds it, so nothing of it floats behind a wall it can't pass. */
	private static void spread(PlantShape plant, Map<Cell, PlantPart> cap) {
		Queue<Cell> edge = new ArrayDeque<>();
		cap.keySet().stream().filter(cell -> plant.get(cell) != null).forEach(edge::add);

		while (!edge.isEmpty()) {
			Cell cell = edge.remove();

			for (int[] side : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
				Cell near = cell.offset(side[0], side[1], side[2]);

				if (cap.containsKey(near) && plant.get(near) == null && plant.isFree(near)) {
					plant.fill(near, cap.get(near));
					edge.add(near);
				}
			}
		}
	}
}
