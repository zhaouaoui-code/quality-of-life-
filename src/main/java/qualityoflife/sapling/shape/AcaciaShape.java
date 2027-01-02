package qualityoflife.sapling.shape;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * The big old tree of a savanna. A slim leaning trunk forks low, and its limbs go apart like the fingers of a hand.
 * Each ends in a flat umbrella of leaves on thin spokes, at a height of its own, with lots of light between them. The
 * widest umbrella is the one on top.
 */
public final class AcaciaShape {
	private static final double FULL_TURN = Math.PI * 2;
	private static final double FARTHEST_LEAVES = 13.0;
	private static final int TRUNK_STEPS = 12;

	private AcaciaShape() {
	}

	public static void draw(PlantShape plant) {
		double lean = plant.between(0.0, FULL_TURN);
		int fork = plant.between(5, 6);
		plant.trunk(new Cell(0, 0, 0), PlantPart.WOOD);
		drawFoot(plant, lean);

		// The trunk leans to one side, and the limb on top goes back over it.
		double out = plant.between(1.8, 2.6);
		CrookedWood.Curve trunk = part -> around(lean, out * part * part, fork * part);
		Cell knee = CrookedWood.drawTrunk(plant, new Cell(0, 0, 0), TRUNK_STEPS, trunk);
		int beside = Math.cos(lean) > 0 ? 1 : -1;
		plant.root(beside, 0, 1);
		CrookedWood.path(new Cell(0, 0, 0), TRUNK_STEPS, trunk).forEach(cell -> plant.fill(cell.offset(beside, 0, 0), PlantPart.WOOD));

		int top = plant.between(17, 19);
		double side = plant.random().nextBoolean() ? 1.0 : -1.0;
		drawLimb(plant, knee, lean + Math.PI + side * plant.between(0.1, 0.5), plant.between(2.5, 4.0), top, plant.between(8.4, 9.2));
		drawLimb(plant, knee, lean + side * plant.between(-0.2, 0.3), plant.between(7.4, 8.2), top - 5, plant.between(4.6, 5.4));
		// The lower ones leave the trunk further down.
		drawLimb(plant, trunk.at(8.0 / TRUNK_STEPS), lean + side * plant.between(2.0, 2.5), plant.between(7.6, 8.6), top - 9, plant.between(4.0, 4.8));

		if (plant.random().nextInt(3) > 0) {
			drawLimb(plant, trunk.at(10.0 / TRUNK_STEPS), lean - side * plant.between(1.5, 2.1), plant.between(7.8, 8.8), top - 7, plant.between(3.4, 4.2));
		}
	}

	/** Short roots that hold on to the ground. */
	private static void drawFoot(PlantShape plant, double lean) {
		for (int i = 0; i < 4; i++) {
			double angle = lean + 0.4 + FULL_TURN * i / 4;
			Cell root = around(angle, 1.0, 0);
			plant.root(root.x(), root.z(), plant.between(0, 1));
		}
	}

	/** A limb that goes outwards first and then up to its umbrella. */
	private static void drawLimb(PlantShape plant, Cell from, double angle, double reach, int height, double wide) {
		double bend = plant.between(-0.5, 0.5);
		int rise = height - 3 - from.y();
		Cell end = CrookedWood.draw(plant, from, 24, part -> {
			double turned = angle + bend * (1 - part);
			double away = reach * Math.pow(part, 0.8);
			return new Cell((int) Math.round(from.x() * (1 - part) + Math.cos(turned) * away), from.y() + (int) Math.round(rise * Math.pow(part, 1.25)),
					(int) Math.round(from.z() * (1 - part) + Math.sin(turned) * away));
		});
		drawUmbrella(plant, end, height - 3 - end.y() > 2 ? end.y() + 2 : height - 1, wide);
	}

	/** A thin flat roof of leaves. Spokes run out to it from the end of the limb. */
	private static void drawUmbrella(PlantShape plant, Cell end, int height, double wide) {
		int spokes = (int) Math.round(wide * 0.9);
		double turn = plant.between(0.0, FULL_TURN);

		for (int i = 0; i < spokes; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.2, 0.2)) / spokes;
			double length = (wide - 1.4) * plant.between(0.65, 0.8);
			CrookedWood.draw(plant, end, 16, part -> end.offset((int) Math.round(Math.cos(angle) * length * part),
					(int) Math.round((height - end.y()) * Math.min(1, part * 1.7)), (int) Math.round(Math.sin(angle) * length * part)));
		}

		double waves = plant.between(0.0, FULL_TURN);
		int most = (int) Math.ceil(wide * 1.2);

		for (int x = -most; x <= most; x++) {
			for (int z = -most; z <= most; z++) {
				double angle = Math.atan2(z, x);
				double edge = wide * (1 + 0.09 * Math.sin(3 * angle + waves) + 0.06 * Math.sin(5 * angle - waves * 2));
				double distance = Math.hypot(x, z) / edge;
				Cell column = new Cell(end.x() + x, height, end.z() + z);

				if (distance > 1 || Math.hypot(column.x(), column.z()) > FARTHEST_LEAVES) {
					continue;
				}

				plant.fill(column.offset(0, 1, 0), PlantPart.LEAVES);

				if (distance * edge < edge - 1.4) {
					plant.fill(column, PlantPart.LEAVES);
				}

				if (distance < 0.55 && wide > 6) {
					plant.fill(column.offset(0, 2, 0), PlantPart.LEAVES);
				}
			}
		}
	}

	private static Cell around(double angle, double distance, double height) {
		return CrookedWood.cell(Math.cos(angle) * distance, height, Math.sin(angle) * distance);
	}
}
