package qualityoflife.sapling.shape;

import java.util.Arrays;
import java.util.List;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * A rainforest giant like a kapok tree: roots like planks around its foot, a long bare trunk, and high up long limbs
 * that each carry a flat umbrella of leaves at a height of its own. Vines hang from the umbrellas.
 */
public final class JungleShape {
	/** The furthest leaves may be from the lowest trunk block, in x and z. */
	private static final int REACH = 13;
	/** The middle of the trunk, which is two blocks wide. */
	private static final double MIDDLE = 0.5;
	/** Vines end here, so players can walk below them. */
	private static final int LOWEST_VINE = 3;
	private static final double FULL_TURN = 2 * Math.PI;
	private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

	private JungleShape() {
	}

	public static void draw(PlantShape plant) {
		int top = plant.between(30, 35);
		plant.trunk(0, top, 2);
		roots(plant);
		girth(plant, top - 16);

		double turn = plant.between(0.0, FULL_TURN);
		int high = 3;
		int low = plant.between(4, 5);

		// The highest limbs carry the broad roof of the crown, and longer ones spread below it.
		for (int i = 0; i < high; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / high;
			limb(plant, top - 3 - i, angle, plant.between(6.5, 7.8), plant.between(4, 5) - i % 2, plant.between(5.0, 5.8));
		}

		for (int i = 0; i < low; i++) {
			double angle = turn + 0.5 + FULL_TURN * (i + plant.between(-0.15, 0.15)) / low;
			// Neighbours grow at different heights, so there is sky between their umbrellas.
			limb(plant, top - 10 - i % 2 * 4 + plant.between(0, 1), angle, plant.between(8.0, 9.2), plant.between(3, 5), plant.between(4.3, 5.2));
		}

		umbrella(plant, new Cell(plant.between(0, 1), top, plant.between(0, 1)), plant.between(4.6, 5.4));

		// One or two small boughs halfway up.
		for (int i = plant.between(0, 1); i < 2; i++) {
			limb(plant, top / 2 - 4 + 4 * i, turn + 1 + i * 2.6, plant.between(3.5, 4.5), 2, plant.between(2.4, 3.2));
		}

		vines(plant);
	}

	/** One plank of wood on each side that leans against the trunk, and thin roots between some of them. */
	private static void roots(PlantShape plant) {
		for (int side : new int[] {-1, 1}) {
			root(plant, side, 0, 4, plant.between(6, 8));
			root(plant, 0, side, 4, plant.between(5, 8));

			if (plant.random().nextBoolean()) {
				root(plant, side, plant.random().nextBoolean() ? 1 : -1, 3, plant.between(2, 3));
			}
		}
	}

	/** Makes the trunk four blocks thick, on each side up to a height of its own, so it becomes slimmer bit by bit. */
	private static void girth(PlantShape plant, int top) {
		for (int along = 0; along <= 1; along++) {
			for (int out : new int[] {-1, 2}) {
				for (Cell foot : List.of(new Cell(along, 0, out), new Cell(out, 0, along))) {
					int height = top - plant.between(0, 7);

					for (int y = 0; y <= height; y++) {
						// Bark at its end, so no pale ring shows there.
						plant.branch(foot.offset(0, y, 0), y == height ? PlantPart.WOOD : PlantPart.LOG_Y);
					}
				}
			}
		}
	}

	private static void root(PlantShape plant, int x, int z, int length, int climb) {
		Cell foot = new Cell(x == 0 ? plant.between(0, 1) : x > 0 ? 1 : 0, 0, z == 0 ? plant.between(0, 1) : z > 0 ? 1 : 0);

		for (int out = 0; out < length; out++) {
			// At a corner it goes to the side and to the front in turns.
			foot = x != 0 && (z == 0 || out % 2 == 0) ? foot.offset(x, 0, 0) : foot.offset(0, 0, z);
			double left = 1.0 - (double) out / length;
			plant.root(foot.x(), foot.z(), (int) Math.round(climb * Math.pow(left, 1.6)));
		}
	}

	/** A limb that leaves the trunk steeply, bends flat and carries an umbrella, and often a smaller one on a fork. */
	private static void limb(PlantShape plant, int height, double angle, double length, int rise, double wide) {
		Cell from = new Cell(Math.cos(angle) > 0 ? 1 : 0, height, Math.sin(angle) > 0 ? 1 : 0);
		double bend = plant.between(-0.5, 0.5);
		int steps = (int) Math.ceil(length * 2);
		double fork = plant.between(0.45, 0.6);
		Cell last = from;
		Cell forked = null;

		for (int i = 1; i <= steps; i++) {
			double part = (double) i / steps;
			double turned = angle + bend * part * part;
			Cell to = new Cell((int) Math.round(MIDDLE + Math.cos(turned) * length * part),
					height + (int) Math.round(rise * (1 - (1 - part) * (1 - part))), (int) Math.round(MIDDLE + Math.sin(turned) * length * part));
			Cell next = wood(plant, last, to, part < 0.3 ? 3 : part < 0.65 ? 2 : 1, steps - i);

			if (!next.equals(to)) {
				break;
			}

			last = next;

			if (forked == null && part >= fork) {
				forked = next;
			}
		}

		double grown = Math.hypot(last.x() - from.x(), last.z() - from.z());

		if (grown > 2) {
			umbrella(plant, last, Math.min(wide, grown));
		}

		if (forked != null && length > 7) {
			double side = angle - Math.signum(bend) * plant.between(0.8, 1.1);
			Cell to = new Cell((int) Math.round(forked.x() + Math.cos(side) * 4), forked.y() - 2, (int) Math.round(forked.z() + Math.sin(side) * 4));
			Cell end = wood(plant, forked, to, 1, 0);

			if (!end.equals(forked)) {
				umbrella(plant, end, 3.2);
			}
		}
	}

	/**
	 * One step of a limb, {@code thick} blocks high, with {@code left} more steps to come. It turns one corner at a time,
	 * so all of it holds together.
	 */
	private static Cell wood(PlantShape plant, Cell from, Cell to, int thick, int left) {
		Cell last = from;

		while (!last.equals(to)) {
			int x = Integer.signum(to.x() - last.x());
			int z = Integer.signum(to.z() - last.z());
			Cell next = x != 0 ? last.offset(x, 0, 0) : z != 0 ? last.offset(0, 0, z) : last.offset(0, Integer.signum(to.y() - last.y()), 0);

			if (!plant.branch(next, PlantPart.WOOD)) {
				// What would have come after it is lost too, and is as good as asked for at the same place.
				for (int i = 0; i < left; i++) {
					plant.branch(next, PlantPart.WOOD);
				}

				return last;
			}

			for (int down = 1; down < thick; down++) {
				plant.branch(next.offset(0, -down, 0), PlantPart.WOOD);
			}

			last = next;
		}

		return last;
	}

	/** A flat dome of leaves on ribs of wood. A lobe around the end of each rib makes its edge uneven. */
	private static void umbrella(PlantShape plant, Cell middle, double wide) {
		int ribs = plant.between(4, 6);
		double turn = plant.between(0.0, FULL_TURN);
		plant.cloud(middle, wide * 0.62, 2, 0, 0.4);

		for (int i = 0; i < ribs; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.2, 0.2)) / ribs;
			double lobe = plant.between(2.0, 2.7);
			double length = wide - lobe;
			int room = REACH - (int) Math.ceil(lobe);
			int x = Math.clamp(Math.round(middle.x() + Math.cos(angle) * length), -room, room);
			int z = Math.clamp(Math.round(middle.z() + Math.sin(angle) * length), -room, room);
			plant.cloud(wood(plant, middle, new Cell(x, middle.y(), z), 1, 0), lobe, 1, 0, 0.5);
		}

		int most = (int) Math.ceil(wide);

		// No bare ribs on top of it.
		for (int x = -most; x <= most; x++) {
			for (int z = -most; z <= most; z++) {
				PlantPart rib = plant.get(middle.offset(x, 0, z));

				if (rib != null && rib.isWood()) {
					plant.fill(middle.offset(x, 1, z), PlantPart.LEAVES);
				}
			}
		}
	}

	/** Strands of any length that hang from the edges of the umbrellas, and a few that climb the trunk. */
	private static void vines(PlantShape plant) {
		// They hang beside the outermost leaves, because right below a leaf a vine has nothing to cling to. Leaves
		// that are too far from a log to stay don't count.
		List<Cell> edges = plant.leafDistances().keySet().stream()
				.flatMap(leaf -> Arrays.stream(SIDES).map(side -> leaf.offset(side[0], 0, side[1])))
				.filter(cell -> plant.get(cell) == null && plant.get(cell.offset(0, -1, 0)) == null && Math.max(Math.abs(cell.x()), Math.abs(cell.z())) <= REACH).toList();

		for (int i = 0; i < 40 && !edges.isEmpty(); i++) {
			Cell top = edges.get(plant.random().nextInt(edges.size()));

			if (Arrays.stream(SIDES).noneMatch(side -> plant.get(top.offset(side[0], 0, side[1])) == PlantPart.VINE)) {
				// Most are short and a few are long.
				strand(plant, top, 3 + (int) (13 * Math.pow(plant.random().nextDouble(), 2.2)));
			}
		}

		for (int i = 0; i < 5; i++) {
			int[] side = SIDES[plant.between(0, 3)];
			Cell bark = new Cell(plant.between(0, 1), plant.between(9, 22), plant.between(0, 1));

			while (plant.get(bark) != null && plant.get(bark).isWood()) {
				bark = bark.offset(side[0], 0, side[1]);
			}

			strand(plant, bark, plant.between(3, 7));
		}
	}

	private static void strand(PlantShape plant, Cell top, int length) {
		for (int down = 0; down < length && top.y() - down >= LOWEST_VINE; down++) {
			Cell vine = top.offset(0, -down, 0);

			if (plant.get(vine) != null || !plant.isFree(vine)) {
				return;
			}

			plant.fill(vine, PlantPart.VINE);
		}
	}
}
