package qualityoflife.sapling.shape;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * A coffee bush as big as a house. Several stems grow out of one foot and bend outwards, each to a height of its own,
 * and on each of them long branches hang down on all sides under their leaves and berries, like the water of a fountain.
 */
public final class CoffeeShape {
	private static final double FULL_TURN = Math.PI * 2;
	private static final double FARTHEST_LEAVES = 9.9;
	private static final int STEMS = 3;

	private CoffeeShape() {
	}

	public static void draw(PlantShape plant) {
		plant.trunk(0, 1, 1);

		for (int side = -1; side <= 1; side += 2) {
			plant.root(side, 0, plant.between(0, 1));
			plant.root(0, side, plant.between(0, 1));
		}

		double turn = plant.between(0.0, FULL_TURN);

		for (int i = 0; i < STEMS; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.1, 0.1)) / STEMS;
			Cell foot = new Cell(0, 1, 0);
			Cell bend = around(angle, plant.between(2.5, 3.0), plant.between(4, 5));
			Cell fork = i == 0 ? CrookedWood.drawTrunk(plant, foot, 24, stem(foot, bend)) : CrookedWood.draw(plant, foot, 24, stem(foot, bend));
			Cell low = CrookedWood.draw(plant, fork, 24, stem(fork, around(angle - 0.3, plant.between(5.6, 6.4), plant.between(6, 7))));
			drawFountain(plant, low, plant.between(3.7, 4.2));
			Cell high = CrookedWood.draw(plant, fork, 24, stem(fork, around(angle + 0.8, plant.between(4.6, 5.4), plant.between(10, 11))));
			drawFountain(plant, high, plant.between(3.8, 4.3));

			// One of them goes on up over the middle. It can't do without that one.
			if (i == 0) {
				Cell top = CrookedWood.drawTrunk(plant, fork, 24, stem(fork, around(angle, plant.between(0.5, 1.4), plant.between(13, 14))));
				drawFountain(plant, top, plant.between(4.3, 4.8));
			}
		}
	}

	/** Goes out first and then up. */
	private static CrookedWood.Curve stem(Cell from, Cell to) {
		return part -> {
			double out = Math.pow(part, 0.75);
			double up = Math.pow(part, 1.2);
			return CrookedWood.cell(from.x() + (to.x() - from.x()) * out, from.y() + (to.y() - from.y()) * up, from.z() + (to.z() - from.z()) * out);
		};
	}

	private static Cell around(double angle, double distance, double height) {
		return CrookedWood.cell(Math.cos(angle) * distance, height, Math.sin(angle) * distance);
	}

	/** A bell of leaves on thin branches, whose ends hang down further than what is between them. */
	private static void drawFountain(PlantShape plant, Cell end, double wide) {
		int branches = plant.between(5, 7);
		double turn = plant.between(0.0, FULL_TURN);

		for (int i = 0; i < branches; i++) {
			double angle = turn + FULL_TURN * i / branches;
			CrookedWood.draw(plant, end, 8, part -> end.offset((int) Math.round(Math.cos(angle) * wide * 0.6 * part), (int) Math.floor(-2.4 * part * part * 0.36), (int) Math.round(Math.sin(angle) * wide * 0.6 * part)));
		}

		int most = (int) Math.ceil(wide);

		for (int x = -most; x <= most; x++) {
			for (int z = -most; z <= most; z++) {
				double ray = Math.cos(branches * (Math.atan2(z, x) - turn));
				double part = Math.hypot(x, z) / (wide * (0.87 + 0.13 * ray));

				if (part > 1 || Math.hypot(end.x() + x, end.z() + z) > FARTHEST_LEAVES) {
					continue;
				}

				int down = (int) Math.round(2.4 * part * part);
				int hang = part > 0.75 && ray > 0.3 ? plant.between(1, 2) : 0;

				for (int y = -down; y >= -down - hang; y--) {
					plant.fill(end.offset(x, y + 1, z), PlantPart.LEAVES);
				}
			}
		}
	}
}
