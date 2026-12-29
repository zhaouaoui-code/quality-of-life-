package qualityoflife.sapling.shape;

import java.util.ArrayList;
import java.util.List;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * A poplar like a burning fire. A tall straight stem carries the highest flame, and further stems leave it low down,
 * swing out and rise beside it to different heights, the low ones furthest out. Each is one smooth plume of leaves that
 * twists and tapers to a point, red inside and low down, orange further up, and yellow at the tip.
 */
public final class PoplarShape {
	private static final double FULL_TURN = Math.PI * 2;
	/** How far the tip of a flame goes on above its stem. */
	private static final int TIP = 5;
	/** How high the flames around the middle are, compared to it. High and low ones take turns. */
	private static final double[] HEIGHTS = {0.82, 0.57, 0.72, 0.5, 0.64, 0.54};
	private static final int[][] SIDES = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
	private static final int ROUTES_TO_TRY = 12;

	private PoplarShape() {
	}

	public static void draw(PlantShape plant) {
		int height = plant.between(33, 37);
		plant.trunk(0, height - TIP, 1);
		drawFoot(plant);

		int stems = plant.between(5, 6);
		double turn = plant.between(0.0, FULL_TURN);
		Colors colors = new Colors(plant.between(0.0, FULL_TURN), plant.between(0.0, FULL_TURN));

		for (int i = 0; i < stems; i++) {
			double angle = turn + FULL_TURN * (i + plant.between(-0.15, 0.15)) / stems;
			int top = (int) Math.round(height * (HEIGHTS[i] + plant.between(-0.04, 0.04)));
			// The low flames stand further out, so the fire is wide at the bottom and there is sky between its tongues.
			double far = i % 2 == 0 ? plant.between(5.6, 6.6) : plant.between(8.8, 10.0);
			drawStem(plant, colors, angle, far, plant.between(4, 5), top);
		}

		int bottom = plant.between(12, 14);
		drawLeaves(plant, colors, new Flame(turn, plant.between(-2.0, 2.0), 0, bottom, height, plant.between(2.8, 3.2)), bottom);
	}

	/** Roots close to the trunk on all sides, which make the slim stem wider at the bottom. */
	private static void drawFoot(PlantShape plant) {
		for (int[] side : SIDES) {
			plant.root(side[0], side[1], plant.between(3, 6));

			// The corner beside this side.
			if (plant.random().nextBoolean()) {
				plant.root(side[0] - side[1], side[1] + side[0], plant.between(0, 2));
			}

			// Without the root next to the trunk, the next one would stand alone.
			if (plant.get(new Cell(side[0], 0, side[1])) != null && plant.random().nextInt(3) > 0) {
				plant.root(side[0] * 2, side[1] * 2, plant.between(0, 1));
			}
		}
	}

	/** A stem that swings out by {@code far} and rises there, with its own flame. Without a clear way up it is left out. */
	private static void drawStem(PlantShape plant, Colors colors, double angle, double far, int start, int top) {
		Cell obstacle = null;

		for (int i = 0; i < ROUTES_TO_TRY; i++) {
			Flame flame = new Flame(angle + plant.between(-0.05, 0.05) * i, plant.between(-0.5, 0.5), far, start, top, 1.9 + top * 0.03);
			List<Cell> way = flame.stem();

			obstacle = way.stream().filter(cell -> !plant.isFree(cell)).findFirst().orElse(null);

			if (obstacle == null) {
				// Bark on every side, because the steps of a leaning stem would show the ends of its logs.
				way.forEach(cell -> plant.branch(cell, PlantPart.WOOD));
				drawLeaves(plant, colors, flame, start + plant.between(4, 5));
				return;
			}
		}

		// Counts as lost, so the plant isn't taken for a whole one.
		plant.branch(obstacle, PlantPart.WOOD);
	}

	/** The leaves around a stem, from a slim foot over a wide belly to a thin tip. */
	private static void drawLeaves(PlantShape plant, Colors colors, Flame flame, int bottom) {
		double lick = plant.between(0.0, FULL_TURN);

		for (int y = bottom; y <= flame.top; y++) {
			double part = (double) (y - bottom) / (flame.top - bottom);
			double wide = flame.wide * (part < 0.3 ? 0.45 + 0.55 * Math.sin(part / 0.3 * Math.PI / 2) : (1 - part) / 0.7);
			// The tip stands right on the stem, or it would end two blocks wide.
			double middleX = y > flame.top - TIP ? Math.round(flame.x(y)) : flame.x(y);
			double middleZ = y > flame.top - TIP ? Math.round(flame.z(y)) : flame.z(y);
			Slice slice = new Slice(middleX, middleZ, wide, lick + y * 0.22);

			for (int x = (int) Math.floor(middleX - wide - 1); x <= middleX + wide + 1; x++) {
				for (int z = (int) Math.floor(middleZ - wide - 1); z <= middleZ + wide + 1; z++) {
					// The tip is thin, but no stem may stick out of it.
					if (slice.covers(x, z) || y < flame.top - TIP + 2 && isBesideStem(plant, x, y, z)) {
						double edge = slice.out(x, z) * Math.max(0, slice.ridge(x, z));
						plant.fill(new Cell(x, y, z), colors.at(x, y, z, part, edge, plant.between(-0.08, 0.08)));
					}
				}
			}
		}
	}

	private static boolean isBesideStem(PlantShape plant, int x, int y, int z) {
		for (int[] side : SIDES) {
			PlantPart near = plant.get(new Cell(x + side[0], y, z + side[1]));

			if (near != null && near.isWood()) {
				return true;
			}
		}

		return false;
	}

	/**
	 * The line in the middle of a flame. It swings out from the trunk, comes back a bit and turns out again at the tip,
	 * while it winds around the trunk by {@code bend}.
	 */
	private record Flame(double angle, double bend, double far, int start, int top, double wide) {
		/** From 0 at the bottom to nearly 1 where the tip begins, which goes straight up. */
		private double part(double y) {
			return Math.min(y - this.start, this.top - TIP - 2 - this.start) / (this.top - this.start);
		}

		private double out(double y) {
			double away = Math.sin(Math.min(1, (y - this.start) / (this.far + 1)) * Math.PI / 2);
			double back = Math.sin(part(y) * FULL_TURN * 0.8);
			return this.far * away - 0.04 * (this.top - this.start) * back;
		}

		private double x(double y) {
			return Math.cos(this.angle + this.bend * part(y)) * out(y);
		}

		private double z(double y) {
			return Math.sin(this.angle + this.bend * part(y)) * out(y);
		}

		/** The blocks of the stem from the bottom up. Every block touches the next with a whole side. */
		private List<Cell> stem() {
			List<Cell> way = new ArrayList<>(List.of(new Cell(0, this.start, 0)));

			for (int y = this.start + 1; y <= this.top - TIP; y++) {
				Cell last = way.getLast().offset(0, 1, 0);
				Cell to = new Cell((int) Math.round(x(y)), y, (int) Math.round(z(y)));
				way.add(last);

				while (!last.equals(to)) {
					int stepX = Integer.signum(to.x() - last.x());
					last = last.offset(stepX, 0, stepX == 0 ? Integer.signum(to.z() - last.z()) : 0);
					way.add(last);
				}
			}

			return way;
		}
	}

	/** One layer of a flame. Its three ridges wind around the flame, because {@code turn} grows with the height. */
	private record Slice(double middleX, double middleZ, double wide, double turn) {
		private double ridge(int x, int z) {
			return Math.cos(3 * Math.atan2(z - this.middleZ, x - this.middleX) + this.turn);
		}

		/** From 0 in the middle to 1 at the edge. */
		private double out(int x, int z) {
			return Math.hypot(x - this.middleX, z - this.middleZ) / (this.wide * (0.92 + 0.16 * ridge(x, z)) + 0.45);
		}

		/** Leaves out what would stick out of the edge alone, except close to the middle, where the thin tip is. */
		private boolean covers(int x, int z) {
			if (out(x, z) > 1) {
				return false;
			}

			int beside = 0;

			for (int[] side : SIDES) {
				beside += out(x + side[0], z + side[1]) <= 1 ? 1 : 0;
			}

			return beside > 1 || Math.hypot(x - this.middleX, z - this.middleZ) < 1.3;
		}
	}

	/** Lets red, orange and yellow leaves flow into each other in wide soft waves. */
	private record Colors(double first, double second) {
		private PlantPart at(int x, int y, int z, double part, double edge, double noise) {
			double waves = 0.07 * Math.sin(x * 0.8 + y * 0.35 + this.first) + 0.07 * Math.sin(z * 0.8 - y * 0.3 + this.second);
			double heat = part + 0.18 * edge + waves + noise;
			return heat < 0.42 ? PlantPart.LEAVES : heat < 0.74 ? PlantPart.LEAVES_2 : PlantPart.LEAVES_3;
		}
	}
}
