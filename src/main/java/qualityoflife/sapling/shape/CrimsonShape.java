package qualityoflife.sapling.shape;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * A huge crimson fungus like a pagoda. A thick, swollen stem winds up through three caps, each smaller than the one
 * below it and a little off centre. Their rims droop in uneven corners that end in a lantern of shroomlight, and more
 * light and weeping vines hang in the hollow below them.
 */
public final class CrimsonShape {
	/** Only where the ceiling is low. */
	private static final int LOWEST = 18;
	private static final int LOW = 24;
	private static final int HIGHEST = 26;
	/** A lower fungus has only two caps, because three would touch. */
	private static final int ENOUGH_FOR_THREE = 21;
	/** Nothing but the stem, its roots and vines is lower than this, so you can walk below the lowest cap. */
	private static final int CLEAR = 4;
	/** Up to here the stem stands upright, higher up it winds. */
	private static final int UPRIGHT = 4;

	private CrimsonShape() {
	}

	public static void draw(PlantShape plant) {
		int height = height(plant);
		Stem stem = new Stem(height - 3, plant.between(1.3, 2.3), plant.between(0.0, Math.TAU));
		stem.draw(plant);

		double wide = plant.between(10.2, 11.6);
		int low = Math.max(8, (int) Math.round(height * 0.36 + plant.between(-0.4, 0.4)));
		cap(plant, stem, low, Roof.create(plant, wide, 2.6, 2.6, 7));

		if (height >= ENOUGH_FOR_THREE) {
			int middle = (int) Math.round(height * 0.62 + plant.between(-0.4, 0.4));
			cap(plant, stem, middle, Roof.create(plant, wide * plant.between(0.58, 0.66), 1.9, 1.4, 6));
		}

		cap(plant, stem, height - 4, Roof.create(plant, wide * plant.between(0.33, 0.4), 3.4, 0.8, 5));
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

	/** The line the stem follows, and how thick it is along it. */
	private record Stem(int top, double bow, double direction) {
		double x(int y) {
			return Math.cos(this.direction) * sway(y);
		}

		double z(int y) {
			return Math.sin(this.direction) * sway(y);
		}

		private double sway(int y) {
			return y <= UPRIGHT ? 0 : this.bow * Math.sin(1.5 * Math.PI * (y - UPRIGHT) / (this.top - UPRIGHT));
		}

		private double thickness(int y) {
			double belly = Math.exp(-(y - 2.5) * (y - 2.5) / 9.0);
			return 1.9 - 0.8 * y / this.top + 0.9 * belly;
		}

		Cell middle(int y) {
			return new Cell((int) Math.round(x(y)), y, (int) Math.round(z(y)));
		}

		void draw(PlantShape plant) {
			for (int y = 0; y <= this.top; y++) {
				Cell middle = middle(y);
				plant.trunk(middle, PlantPart.LOG_Y);

				if (y > 0) {
					// Where the stem steps aside, this keeps it in one piece.
					plant.trunk(middle.offset(0, -1, 0), PlantPart.LOG_Y);
				}
			}

			double toes = plant.between(0.0, Math.TAU);

			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) {
					double foot = 3.3 + 0.8 * Math.sin(5 * Math.atan2(z, x) + toes) - Math.hypot(x, z);

					if ((x != 0 || z != 0) && foot > 0) {
						plant.root(x, z, (int) Math.round(foot * 1.6));
					}
				}
			}

			for (int y = 1; y <= this.top; y++) {
				for (int x = -5; x <= 5; x++) {
					for (int z = -5; z <= 5; z++) {
						if (Math.hypot(x - x(y), z - z(y)) <= thickness(y)) {
							plant.branch(new Cell(x, y, z), PlantPart.LOG_Y);
						}
					}
				}
			}
		}
	}

	/** The roof of a cap: high in the middle, almost flat further out, and drooping at the corners of its edge. */
	private record Roof(double wide, double rise, double droop, double[] corners) {
		static Roof create(PlantShape plant, double wide, double rise, double droop, int corners) {
			double[] angles = new double[corners];

			for (int i = 0; i < corners; i++) {
				angles[i] = Math.TAU * (i + plant.between(-0.28, 0.28)) / corners;
			}

			return new Roof(wide, rise, droop, angles);
		}

		/** How far out a place is, from 0 in the middle to 1 at the edge. */
		double out(int x, int z) {
			return Math.hypot(x, z) / (this.wide * (0.86 + 0.14 * corner(x, z)));
		}

		int top(int x, int z) {
			double out = Math.min(1, out(x, z));
			double bend = Math.max(0, out - 0.66) / 0.34;
			return (int) Math.round(this.rise * Math.pow(1 - out, 1.4) - bend * bend * this.droop * (0.25 + 0.75 * corner(x, z)));
		}

		/** From 1 at a corner to 0 between two of them. */
		double corner(int x, int z) {
			double nearest = Math.PI;

			for (double corner : this.corners) {
				nearest = Math.min(nearest, Math.abs(Math.IEEEremainder(Math.atan2(z, x) - corner, Math.TAU)));
			}

			double off = nearest * this.corners.length / Math.PI;
			return off >= 1 ? 0 : 0.5 + 0.5 * Math.cos(Math.PI * off);
		}
	}

	/** A hollow cap around the stem. {@code rim} is how high its edge is before it droops. */
	private static void cap(PlantShape plant, Stem stem, int rim, Roof roof) {
		Cell middle = stem.middle(rim + 1).offset(0, -1, 0);
		struts(plant, stem, middle, roof);
		Map<Cell, PlantPart> cap = new LinkedHashMap<>();
		List<Cell> hollow = new ArrayList<>();
		int reach = (int) Math.ceil(roof.wide);

		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				if (roof.out(x, z) > 1) {
					continue;
				}

				int top = roof.top(x, z);
				int bottom = top;
				boolean isRim = false;

				for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					isRim |= roof.out(x + side[0], z + side[1]) > 1;
					bottom = Math.min(bottom, roof.top(x + side[0], z + side[1]));
				}

				if (isRim) {
					bottom = top - (int) Math.round(0.3 + 0.35 * roof.droop * roof.corner(x, z) + plant.between(-0.4, 0.4));
				} else {
					hollow.add(middle.offset(x, bottom - 1, z));
				}

				bottom = Math.max(bottom, CLEAR + 1 - rim);

				for (int y = top; y >= bottom; y--) {
					cap.put(middle.offset(x, y, z), PlantPart.LEAVES);
				}

				if (isRim && roof.corner(x, z) > 0.93) {
					cap.put(middle.offset(x, bottom - 1, z), PlantPart.LIGHT);
				}
			}
		}

		spread(plant, cap);
		light(plant, hollow);
		vines(plant, hollow, (int) Math.round(roof.wide * 0.6));
	}

	/** Limbs that hold the cap up from below like the ribs of an umbrella, one towards each corner. */
	private static void struts(PlantShape plant, Stem stem, Cell middle, Roof roof) {
		for (double corner : roof.corners) {
			double far = roof.wide * plant.between(0.45, 0.62);
			int x = (int) Math.round(Math.cos(corner) * far);
			int z = (int) Math.round(Math.sin(corner) * far);
			int height = (int) Math.round(far * plant.between(0.5, 0.7));
			Cell foot = stem.middle(middle.y() + roof.top(x, z) - 1 - height);
			Cell end = plant.branch(foot, middle.offset(x, roof.top(x, z) - 1, z));

			if (!end.equals(foot)) {
				plant.branch(foot.offset(0, -1, 0), end.offset(0, -1, 0));
			}
		}
	}

	/** Groups of shroomlights right below the cap. */
	private static void light(PlantShape plant, List<Cell> hollow) {
		for (int i = hollow.size() / 28; i >= 0; i--) {
			Cell lamp = hollow.get(plant.between(0, hollow.size() - 1));

			for (Cell cell : hollow) {
				if (Math.abs(cell.x() - lamp.x()) + Math.abs(cell.z() - lamp.z()) <= 1 && plant.get(cell.offset(0, 1, 0)) == PlantPart.LEAVES
						&& plant.random().nextInt(3) > 0) {
					plant.fill(cell, PlantPart.LIGHT);
				}
			}
		}
	}

	/** Curtains of vines, longest in their middle. */
	private static void vines(PlantShape plant, List<Cell> hollow, int longest) {
		for (int i = hollow.size() / 22; i >= 0; i--) {
			Cell curtain = hollow.get(plant.between(0, hollow.size() - 1));
			int length = plant.between(2, longest);

			for (Cell cell : hollow) {
				int away = Math.abs(cell.x() - curtain.x()) + Math.abs(cell.z() - curtain.z());

				if (away == 0 || away <= 2 && plant.random().nextInt(3) == 0) {
					hang(plant, cell, length - away * plant.between(1, 2));
				}
			}
		}
	}

	private static void hang(PlantShape plant, Cell cell, int length) {
		for (int i = 0; i < length && plant.get(cell.offset(0, 1 - i, 0)) != null && cell.y() - i > 1; i++) {
			plant.fill(cell.offset(0, -i, 0), PlantPart.VINE);
		}
	}

	/** Lets a cap grow outwards from the stem, so nothing of it floats behind a wall it can't pass. */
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
