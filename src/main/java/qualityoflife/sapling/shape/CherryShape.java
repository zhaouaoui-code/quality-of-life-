package qualityoflife.sapling.shape;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * An old cherry like a giant bonsai. A short trunk leans and twists, and long limbs sweep out from it like low bridges.
 * They carry separate cushions of blossom at many heights, with sky between them, and drapes of blossom fall from the
 * rims like small waterfalls.
 */
public final class CherryShape {
	private static final double FULL_TURN = Math.PI * 2;
	/** Each limb turns this far from the one below it, like leaves on a stem, so no cushion lies straight above another. */
	private static final double LIMB_TURN = 2.4;
	/** The furthest leaves may be from the trunk, in x and z. */
	private static final int REACH = 13;
	/** Leaves room to walk under the hanging blossom. */
	private static final int LOWEST_TIP = 4;
	/** Leaves room to walk under the limbs, which are two blocks high. */
	private static final int LOWEST_LIMB = 5;
	private static final int HIGHEST_CUSHION = 15;
	/** How far one cushion has to be above another to be separate from it. */
	private static final int THICKNESS = 4;
	private static final int ROUTES_TO_TRY = 20;

	private CherryShape() {
	}

	/** A pad of blossom that lies on the end of a limb. */
	private record Cushion(Cell middle, double wide) {
		/** How much sky is between two cushions, or less than 0 if they grow into each other. */
		private double gap(Cushion other) {
			double beside = Math.hypot(this.middle.x() - other.middle.x(), this.middle.z() - other.middle.z()) - this.wide - other.wide;
			return Math.max(beside, Math.abs(this.middle.y() - other.middle.y()) - THICKNESS);
		}
	}

	public static void draw(PlantShape plant) {
		int foot = plant.between(3, 4);
		Cell start = new Cell(0, foot, 0);
		plant.trunk(0, foot - 1, 1);
		// Bark on its top, because the trunk leans away from there.
		plant.trunk(start, PlantPart.WOOD);
		drawFoot(plant, foot);

		double lean = plant.between(0.0, FULL_TURN);
		List<Cell> way = lean(plant, start, lean);

		// It leans to another side if something stands there.
		for (int i = 1; i < ROUTES_TO_TRY && !way.stream().allMatch(plant::isFree); i++) {
			lean = plant.between(0.0, FULL_TURN);
			way = lean(plant, start, lean);
		}

		List<Cell> trunk = drawTrunk(plant, way);
		List<Cushion> cushions = new ArrayList<>();
		cushions.add(new Cushion(trunk.getLast(), plant.between(3.6, 4.3)));
		int limbs = plant.between(5, 6);

		// The lowest limb goes back over the foot, against the lean, and is the longest.
		for (int i = 0; i < limbs; i++) {
			double angle = lean + Math.PI + i * LIMB_TURN + plant.between(-0.2, 0.2);
			double part = (double) i / (limbs - 1);
			drawLimb(plant, trunk.get((int) Math.round((0.2 + 0.52 * part) * (trunk.size() - 1))), angle, 8.8 - 1.8 * part, cushions);
		}

		cushions.forEach(cushion -> drawCushion(plant, cushion));
		// At last, so they only hang where nothing is below.
		cushions.forEach(cushion -> drawDrapes(plant, cushion));
	}

	/** Makes the lowest part of the trunk thick, and lets roots run out from it. */
	private static void drawFoot(PlantShape plant, int foot) {
		for (int side = -1; side <= 1; side += 2) {
			plant.root(side, 0, foot);
			plant.root(0, side, foot);
			plant.root(side, side, plant.between(0, foot - 1));
			plant.root(side, -side, plant.between(0, foot - 1));
		}

		int roots = plant.between(4, 5);
		double turn = plant.between(0.0, FULL_TURN);

		for (int i = 0; i < roots; i++) {
			drawRoot(plant, turn + FULL_TURN * (i + plant.between(-0.25, 0.25)) / roots);
		}
	}

	/** A low crooked root. */
	private static void drawRoot(PlantShape plant, double angle) {
		double way = angle;
		double x = Math.cos(angle) * 2;
		double z = Math.sin(angle) * 2;

		for (int height = plant.between(1, 2); height >= 0; height--) {
			Cell cell = new Cell((int) Math.round(x), height, (int) Math.round(z));
			plant.root(cell.x(), cell.z(), height);

			// Something is in the way of the root, so the next part would have nothing to hold on to.
			if (plant.get(cell) == null) {
				return;
			}

			way += plant.between(-0.4, 0.4);
			x += Math.cos(way);
			z += Math.sin(way);
		}
	}

	/** The way of the upper part of the trunk, which leans out, winds around and comes back at the top. */
	private static List<Cell> lean(PlantShape plant, Cell start, double angle) {
		int height = plant.between(9, 11);
		double far = plant.between(3.6, 4.6);
		double twist = plant.between(0.6, 1.2) * (plant.random().nextBoolean() ? 1 : -1);
		List<Cell> way = new ArrayList<>(List.of(start));

		for (int up = 1; up <= height; up++) {
			double part = (double) up / height;
			step(way, beside(start, angle + twist * part, far * Math.sin(part * Math.PI * 0.9), up));
		}

		return way;
	}

	/** Thick where it leaves the foot, and thinner further up. Returns the middle of what could grow. */
	private static List<Cell> drawTrunk(PlantShape plant, List<Cell> way) {
		List<Cell> trunk = grow(plant, way);
		int bottom = way.getFirst().y();
		int height = way.getLast().y() - bottom;

		for (Cell cell : trunk) {
			double part = (double) (cell.y() - bottom) / height;

			if (part < 0.7) {
				plant.branch(cell.offset(1, 0, 0), PlantPart.WOOD);
				plant.branch(cell.offset(0, 0, 1), PlantPart.WOOD);
			}

			if (part < 0.2) {
				plant.branch(cell.offset(-1, 0, 0), PlantPart.WOOD);
				plant.branch(cell.offset(0, 0, -1), PlantPart.WOOD);
			}
		}

		return trunk;
	}

	/** A long limb that rises, dips and rises again, with one cushion on its end and maybe one on a twig to the side. */
	private static void drawLimb(PlantShape plant, Cell start, double angle, double far, List<Cushion> cushions) {
		List<Cell> best = List.of(start);
		double wide = plant.between(3.4, 4.1);
		double bestGap = Double.NEGATIVE_INFINITY;
		Cell obstacle = null;

		// The later routes climb over what stands in the way. The best one ends where the most sky is.
		for (int i = 0; i < ROUTES_TO_TRY; i++) {
			double to = angle + plant.between(-0.05, 0.05) * i;
			double bend = plant.between(1.2, 2.4) * (plant.random().nextBoolean() ? 1 : -1);
			int height = Math.min(HIGHEST_CUSHION, start.y() + plant.between(0, 2) + i / 5);
			List<Cell> way = sweep(start, beside(new Cell(0, height, 0), to, far + plant.between(-0.5, 0.5), 0), plant.between(0.9, 1.5), bend);
			obstacle = way.stream().filter(cell -> !plant.isFree(cell)).findFirst().orElse(null);
			double gap = Math.min(1.0, gap(new Cushion(way.getLast(), wide), cushions));

			if (gap > bestGap && obstacle == null) {
				best = way;
				bestGap = gap;
			}
		}

		if (best.size() == 1) {
			// No route is clear. Counts as lost, so the plant isn't taken for a whole one.
			plant.branch(obstacle, PlantPart.WOOD);
			return;
		}

		List<Cell> limb = grow(plant, best);
		thicken(plant, limb, angle);
		cushions.add(new Cushion(limb.getLast(), wide));
		drawTwig(plant, limb.get(limb.size() * 3 / 5), angle, cushions);
	}

	/** Makes a limb two blocks high up to the middle, and also two blocks wide near the trunk. */
	private static void thicken(PlantShape plant, List<Cell> limb, double angle) {
		// The second row lies across the way the limb goes.
		boolean alongX = Math.abs(Math.cos(angle)) > Math.abs(Math.sin(angle));
		int x = alongX ? 0 : 1;
		int z = alongX ? 1 : 0;

		for (int i = 0; i < limb.size() / 2; i++) {
			plant.branch(limb.get(i).offset(0, -1, 0), PlantPart.WOOD);

			if (i < limb.size() / 4) {
				plant.branch(limb.get(i).offset(x, 0, z), PlantPart.WOOD);
				plant.branch(limb.get(i).offset(x, -1, z), PlantPart.WOOD);
			}
		}
	}

	/** A thin branch that rises beside a limb and carries a small cushion, if there is enough sky for one. */
	private static void drawTwig(PlantShape plant, Cell start, double angle, List<Cushion> cushions) {
		double wide = plant.between(2.3, 3.0);

		for (int i = 0; i < ROUTES_TO_TRY; i++) {
			double way = angle + plant.between(0.5, 2.2) * (plant.random().nextBoolean() ? 1 : -1);
			Cell to = beside(start, way, 3, Math.min(plant.between(2, 4), HIGHEST_CUSHION - start.y()));
			List<Cell> twig = sweep(start, to, 0, 0);

			if (gap(new Cushion(to, wide), cushions) >= 0 && twig.stream().allMatch(plant::isFree)) {
				grow(plant, twig);
				cushions.add(new Cushion(to, wide));
				return;
			}
		}
	}

	/** How much sky is between a cushion and the nearest of the others. */
	private static double gap(Cushion cushion, List<Cushion> others) {
		return others.stream().mapToDouble(cushion::gap).min().orElse(REACH);
	}

	private static Cell beside(Cell from, double angle, double distance, int rise) {
		return from.offset((int) Math.round(Math.cos(angle) * distance), rise, (int) Math.round(Math.sin(angle) * distance));
	}

	/** The way of a limb. {@code wave} is how high its bridge is, and {@code bend} how far it swings to the side. */
	private static List<Cell> sweep(Cell start, Cell to, double wave, double bend) {
		List<Cell> way = new ArrayList<>(List.of(start));
		int toX = to.x() - start.x();
		int toY = to.y() - start.y();
		int toZ = to.z() - start.z();
		double far = Math.hypot(toX, toZ);
		int steps = (int) Math.ceil(far * 2) + 1;

		for (int i = 1; i <= steps; i++) {
			double part = (double) i / steps;
			double side = bend * Math.sin(part * Math.PI) / far;
			double x = start.x() + toX * part - toZ * side;
			double y = start.y() + toY * part + wave * Math.sin(part * FULL_TURN);
			double z = start.z() + toZ * part + toX * side;
			step(way, new Cell((int) Math.round(x), Math.max(LOWEST_LIMB, (int) Math.round(y)), (int) Math.round(z)));
		}

		return way;
	}

	/** Goes on to a place, first sideways and then up or down. Every block touches the next with a whole side. */
	private static void step(List<Cell> way, Cell to) {
		Cell last = way.getLast();

		while (!last.equals(to)) {
			int x = Integer.signum(to.x() - last.x());
			int z = x == 0 ? Integer.signum(to.z() - last.z()) : 0;
			int y = x == 0 && z == 0 ? Integer.signum(to.y() - last.y()) : 0;
			last = last.offset(x, y, z);
			way.add(last);
		}
	}

	/** Bark on every side, because crooked logs would show their cut ends. Returns the part of the way it could grow. */
	private static List<Cell> grow(PlantShape plant, List<Cell> way) {
		for (int i = 0; i < way.size(); i++) {
			if (!plant.branch(way.get(i), PlantPart.WOOD)) {
				// What would have come after it is lost too, and is as good as asked for at the same place.
				for (int lost = i + 1; lost < way.size(); lost++) {
					plant.branch(way.get(i), PlantPart.WOOD);
				}

				return way.subList(0, Math.max(1, i));
			}
		}

		return way;
	}

	/** Flat below and round on top, on thin twigs. */
	private static void drawCushion(PlantShape plant, Cushion cushion) {
		double turn = plant.between(0.0, FULL_TURN);
		int twigs = cushion.wide > 2.8 ? 5 : 3;

		for (int i = 0; i < twigs; i++) {
			double angle = turn + FULL_TURN * i / twigs;
			// Ends inside the blossom, so no bare wood sticks out.
			double length = Math.max(1, cushion.wide * edge(angle, turn) - 1.4);
			Cell end = beside(cushion.middle, angle, length, 0);
			int most = REACH - 2;
			grow(plant, sweep(cushion.middle, new Cell(Math.clamp(end.x(), -most, most), end.y(), Math.clamp(end.z(), -most, most)), 0, 0));
		}

		int reach = (int) Math.ceil(cushion.wide) + 1;

		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				Cell column = cushion.middle.offset(x, 0, z);
				double out = Math.hypot(x, z) / (cushion.wide * edge(Math.atan2(z, x), turn) + 0.3);

				if (out > 1 || Math.abs(column.x()) > REACH || Math.abs(column.z()) > REACH) {
					continue;
				}

				// Tufts below the twigs, so the cushion is pink from below too.
				if (plant.get(column) != null && plant.random().nextInt(5) < 3) {
					plant.fill(column.offset(0, -1, 0), PlantPart.LEAVES);
				}

				int top = (int) Math.round((1.0 + cushion.wide * 0.38) * (1 - out * out));

				for (int y = 0; y <= top; y++) {
					plant.fill(column.offset(0, y, 0), PlantPart.LEAVES);
				}
			}
		}
	}

	/** How far a cushion reaches in each direction, so none of them is a circle. */
	private static double edge(double angle, double turn) {
		return 0.95 + 0.1 * Math.sin(2 * angle - turn) + 0.09 * Math.sin(3 * angle + turn);
	}

	/** Drapes of blossom that fall from parts of the rim like small waterfalls, and short tufts between them. */
	private static void drawDrapes(PlantShape plant, Cushion cushion) {
		int drapes = cushion.wide > 2.8 ? 2 : 1;
		double turn = plant.between(0.0, FULL_TURN);
		double longest = plant.between(4.0, 6.0);
		int reach = (int) Math.ceil(cushion.wide) + 1;
		Map<Cell, Integer> lengths = new LinkedHashMap<>();

		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				Cell column = cushion.middle.offset(x, 0, z);

				if (Math.hypot(x, z) > cushion.wide - 0.7 && plant.get(column) == PlantPart.LEAVES) {
					// How far it is along the rim to the middle of the nearest drape.
					double away = Math.abs(Math.IEEEremainder(Math.atan2(z, x) - turn, FULL_TURN / drapes)) * cushion.wide;
					int tuft = plant.random().nextInt(4) == 0 ? 1 : 0;
					int length = Math.max(tuft, (int) Math.round(longest - away * 1.9 + plant.between(-0.7, 0.7)));
					lengths.put(column, Math.min(length, room(plant, column, length)));
				}
			}
		}

		lengths.forEach((column, length) -> {
			for (int down = 1; down <= length; down++) {
				plant.fill(column.offset(0, -down, 0), PlantPart.LEAVES);
			}
		});
	}

	/**
	 * How far blossom can hang down from a place without touching what isn't part of its cushion. It ends well above what
	 * is below, because it would look like a post otherwise.
	 */
	private static int room(PlantShape plant, Cell column, int wanted) {
		int free = 0;

		while (free < wanted + 2 && isOpen(plant, column.offset(0, -free - 1, 0), free > 0)) {
			free++;
		}

		return Math.min(free - 2, column.y() - LOWEST_TIP);
	}

	private static boolean isOpen(PlantShape plant, Cell cell, boolean alsoBeside) {
		return plant.isFree(cell) && plant.get(cell) == null && !(alsoBeside
				&& (plant.get(cell.offset(1, 0, 0)) != null || plant.get(cell.offset(-1, 0, 0)) != null
				|| plant.get(cell.offset(0, 0, 1)) != null || plant.get(cell.offset(0, 0, -1)) != null));
	}
}
