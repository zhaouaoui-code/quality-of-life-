package qualityoflife.sapling.shape;

import java.util.Arrays;
import java.util.List;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * An old mangrove that stands on stilts. Roots arch out of its trunk high above the ground and come down all around it,
 * far enough from each other to walk or to paddle between them. Above, its limbs spread in the same way and hold up a wide
 * dome, from which propagules and vines hang.
 */
public final class MangroveShape {
	private static final double FULL_TURN = Math.PI * 2;
	/** The furthest leaves may be from the lowest trunk block, in x and z. */
	private static final int REACH = 13;
	/** The ground may be this much deeper than below the trunk. */
	private static final int DEEPEST_ROOT = -5;
	/** Vines and propagules end here, so players can walk below them. */
	private static final int LOWEST_HANGING = 4;
	private static final int ROUTES_TO_TRY = 6;
	private static final int ROOT_STEPS = 30;
	private static final int LIMB_STEPS = 24;
	private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

	private MangroveShape() {
	}

	public static void draw(PlantShape plant) {
		int waist = plant.between(8, 9);
		int fork = waist + 3;

		for (int y = 0; y <= fork; y++) {
			plant.trunk(new Cell(0, y, 0), y < waist - 1 ? PlantPart.ROOT : PlantPart.LOG_Y);
		}

		drawWaist(plant, waist, fork);
		drawRoots(plant, waist);
		drawCrown(plant, fork);
		drawVines(plant);
		drawPropagules(plant);
	}

	/** The trunk is thickest where the roots leave it. */
	private static void drawWaist(PlantShape plant, int waist, int fork) {
		for (int[] side : SIDES) {
			int low = waist - plant.between(0, 1);
			int high = fork - plant.between(0, 1);

			for (int y = low; y <= high; y++) {
				plant.branch(new Cell(side[0], y, side[1]), y == low || y == high ? PlantPart.WOOD : PlantPart.LOG_Y);
			}
		}
	}

	/** Long and short ones in turns. */
	private static void drawRoots(PlantShape plant, int waist) {
		int roots = 2 * plant.between(3, 4);
		double turn = plant.between(0.0, FULL_TURN);

		for (int i = 0; i < roots; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / roots;
			boolean isLong = i % 2 == 0;
			Cell from = new Cell(0, isLong ? waist : waist - 2, 0);
			double reach = isLong ? plant.between(7.0, 8.4) : plant.between(4.0, 5.0);
			drawRoot(plant, from, angle, reach);

			// Another one leaves it halfway.
			Cell half = arch(from, angle, reach).at(12.0 / ROOT_STEPS);

			if (isLong && roots == 6 && plant.get(half) == PlantPart.ROOT) {
				drawRoot(plant, half, angle + plant.between(0.6, 0.9), plant.between(3.0, 4.2));
			}
		}
	}

	/**
	 * An arch that leaves the trunk level and comes down steeply, until it stands on firm ground. It gets narrower where
	 * there is none in reach, or where something like a torch or a fence is in the way.
	 */
	private static void drawRoot(PlantShape plant, Cell from, double angle, double reach) {
		for (int i = 0; i < ROUTES_TO_TRY; i++) {
			List<Cell> way = CrookedWood.path(from, ROOT_STEPS, arch(from, angle, reach * (1 - 0.12 * i)));
			Cell end = way.getLast();

			for (int y = end.y() - 1; y >= DEEPEST_ROOT; y--) {
				way.add(new Cell(end.x(), y, end.z()));
			}

			int length = 0;

			while (length < way.size() && plant.isFree(way.get(length))) {
				length++;
			}

			if (length < way.size() && plant.isFirm(way.get(length))) {
				way.subList(0, length).forEach(cell -> drawRootBlock(plant, cell));
				return;
			}
		}
	}

	private static void drawRootBlock(PlantShape plant, Cell cell) {
		plant.branch(cell, PlantPart.ROOT);

		// Moss, as on those of the game. Where the root goes on upwards it is replaced again.
		if (plant.random().nextInt(4) == 0) {
			plant.fill(cell.offset(0, 1, 0), PlantPart.CARPET);
		}
	}

	private static CrookedWood.Curve arch(Cell from, double angle, double reach) {
		return part -> {
			double turned = part * Math.PI / 2;
			double out = reach * Math.sin(turned);
			return CrookedWood.cell(from.x() + Math.cos(angle) * out, from.y() * Math.cos(turned), from.z() + Math.sin(angle) * out);
		};
	}

	/** Limbs that rise outwards, each with a cloud of leaves on its end and one on a bough halfway. */
	private static void drawCrown(PlantShape plant, int fork) {
		int limbs = plant.between(6, 7);
		double turn = plant.between(0.0, FULL_TURN);

		for (int i = 0; i < limbs; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / limbs;
			double reach = plant.between(7.6, 8.8);
			int rise = plant.between(2, 3) + i % 2 * 2;
			CrookedWood.Curve limb = part -> CrookedWood.cell(Math.cos(angle) * reach * part, fork - 1 + rise * Math.sqrt(part), Math.sin(angle) * reach * part);
			drawLeaves(plant, CrookedWood.draw(plant, new Cell(0, fork - 1, 0), LIMB_STEPS, limb), plant.between(3.4, 4.2));

			Cell half = limb.at(11.0 / LIMB_STEPS);
			double side = angle + (plant.random().nextBoolean() ? 1.0 : -1.0) * plant.between(0.6, 1.0);
			Cell bough = CrookedWood.draw(plant, half, 12, part -> CrookedWood.cell(half.x() + Math.cos(side) * 2.5 * part, half.y() + 3.4 * part, half.z() + Math.sin(side) * 2.5 * part));
			drawLeaves(plant, bough, plant.between(2.8, 3.4));
		}

		double lean = plant.between(0.0, FULL_TURN);
		Cell top = CrookedWood.draw(plant, new Cell(0, fork, 0), 12, part -> CrookedWood.cell(Math.cos(lean) * 1.6 * part, fork + 6.5 * part, Math.sin(lean) * 1.6 * part));
		drawLeaves(plant, top, plant.between(3.4, 4.0));
	}

	private static void drawLeaves(PlantShape plant, Cell end, double wide) {
		plant.cloud(end, wide, 1.6, 0.6, 0.45);
	}

	/** Strands that hang beside the outermost leaves, because right below a leaf a vine has nothing to cling to. */
	private static void drawVines(PlantShape plant) {
		List<Cell> edges = plant.leafDistances().keySet().stream().flatMap(leaf -> Arrays.stream(SIDES).map(side -> leaf.offset(side[0], 0, side[1])))
				.filter(cell -> plant.get(cell) == null && plant.get(cell.offset(0, -1, 0)) == null && Math.max(Math.abs(cell.x()), Math.abs(cell.z())) <= REACH).toList();

		for (int i = plant.between(9, 13); i > 0 && !edges.isEmpty(); i--) {
			Cell vine = edges.get(plant.random().nextInt(edges.size()));

			for (int length = plant.between(2, 7); length > 0 && vine.y() >= LOWEST_HANGING && plant.get(vine) == null && plant.isFree(vine); length--) {
				plant.fill(vine, PlantPart.VINE);
				vine = vine.offset(0, -1, 0);
			}
		}
	}

	private static void drawPropagules(PlantShape plant) {
		List<Cell> below = plant.leafDistances().keySet().stream().map(leaf -> leaf.offset(0, -1, 0)).filter(cell -> cell.y() >= LOWEST_HANGING && plant.get(cell) == null).toList();

		for (int i = plant.between(22, 30); i > 0 && !below.isEmpty(); i--) {
			plant.fill(below.get(plant.random().nextInt(below.size())), PlantPart.PROPAGULE);
		}
	}
}
