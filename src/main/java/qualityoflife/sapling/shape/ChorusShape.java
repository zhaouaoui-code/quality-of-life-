package qualityoflife.sapling.shape;

import qualityoflife.sapling.shape.PlantShape.Cell;

/**
 * An alien candelabra. Its stem carries rings of four arms, one above the other, that go out and up like stairs. Every
 * arm splits into candles with a flower on top.
 *
 * <p>Chorus breaks apart unless every block stands on another or hangs beside the top of a column. So arms go one block
 * sideways, then up, then sideways again, and nothing grows on top of a block that others hang beside. Blocks connect
 * to all their neighbours, so arms also keep away from each other.
 */
public final class ChorusShape {
	/** How long the arms of each ring are, from the lowest ring up. */
	private static final int[][] RINGS = {{9, 5}, {9, 6, 3}, {4, 9}, {6, 9}};
	private static final int SHORT = 6;
	/** Any longer, twigs would touch those of the next arm. */
	private static final int TWIG_LENGTH = 3;
	private static final int WAYS = 4;
	private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

	private ChorusShape() {
	}

	public static void draw(PlantShape plant) {
		int height = plant.between(5, 6);

		for (int y = 0; y <= height; y++) {
			plant.trunk(new Cell(0, y, 0), PlantPart.CHORUS);
		}

		Cell top = new Cell(0, height, 0);
		int[] lengths = RINGS[plant.random().nextInt(RINGS.length)];

		for (int i = 0; i < lengths.length; i++) {
			// Longer arms above need the room, so the candles below them stay short.
			boolean covered = i + 1 < lengths.length && lengths[i + 1] > lengths[i];
			top = ring(plant, top, lengths[i], covered ? 1 : plant.between(1, 2));

			if (top == null) {
				return;
			}

			top = up(plant, top, lengths.length == 2 ? 5 : 4);
		}

		bloom(plant, top);
	}

	/** Four arms around the top of the stem. Returns where the stem goes on above them, or null if it can't. */
	private static Cell ring(PlantShape plant, Cell top, int length, int candle) {
		// The same on all sides. Short arms have no twigs, so there is air between the rings.
		int fork = length > SHORT ? plant.between(5, 6) : 0;
		int turned = plant.between(0, WAYS - 1);

		for (int way = turned + 1; way < turned + WAYS; way++) {
			Cell side = sideways(plant, top, way);

			if (side != null) {
				arm(plant, up(plant, side, 1), way, length, fork, candle);
			}
		}

		Cell side = sideways(plant, top, turned);

		if (side == null) {
			return null;
		}

		// Nothing may grow on top of the block that the arms hang beside, so the stem goes around it.
		Cell bend = up(plant, side, 2);
		Cell back = sideways(plant, bend, turned + 2);
		arm(plant, bend, turned, length, fork, candle);
		return back;
	}

	/** Goes on from the first block beside the stem, with a twig to both sides after {@code fork} steps. Ends in three candles. */
	private static void arm(PlantShape plant, Cell start, int way, int length, int fork, int candle) {
		Cell top = start;

		for (int out = 2; out <= length; out++) {
			Cell side = sideways(plant, top, way);

			if (side == null) {
				break;
			}

			top = up(plant, side, 1);

			if (out == fork) {
				twig(plant, top, way + 1, TWIG_LENGTH, way, (length - out) / 2, candle + plant.between(0, 1));
				twig(plant, top, way + 3, TWIG_LENGTH, way, (length - out) / 2, candle + plant.between(0, 1));
			}
		}

		twig(plant, top, way + 1, 1, way, 0, candle + plant.between(0, 1));
		twig(plant, top, way + 3, 1, way, 0, candle + plant.between(0, 1));
		twig(plant, top, way, 1, way, 0, candle + 1);
		bloom(plant, top);
	}

	/** A few steps aside, a few more along the arm it belongs to, and then a candle. */
	private static void twig(PlantShape plant, Cell start, int way, int aside, int along, int ahead, int candle) {
		Cell top = start;

		for (int out = 1; out <= aside + ahead; out++) {
			Cell side = sideways(plant, top, out <= aside ? way : along);

			if (side == null) {
				break;
			}

			top = up(plant, side, out == aside + ahead ? candle : 1);
		}

		if (!top.equals(start)) {
			bloom(plant, top);
		}
	}

	/** One block beside the top of a column. Returns null if it can't grow there. */
	private static Cell sideways(PlantShape plant, Cell top, int way) {
		int[] step = new int[][] {{1, 0}, {0, 1}, {-1, 0}, {0, -1}}[way % WAYS];
		Cell side = top.offset(step[0], 0, step[1]);
		Cell below = side.offset(0, -1, 0);
		boolean isColumn = plant.get(top.offset(0, -1, 0)) == PlantPart.CHORUS;

		// Two blocks beside each other break when one of them has something below it as well as above it.
		if (!isColumn || !isEmpty(plant, top.offset(0, 1, 0)) || !isEmpty(plant, below) || !hasRoom(plant, side, top)) {
			return null;
		}

		return plant.branch(side, PlantPart.CHORUS) ? side : null;
	}

	/** Goes straight up, as far as it can. Returns the highest block. */
	private static Cell up(PlantShape plant, Cell from, int blocks) {
		Cell top = from;

		for (int i = 0; i < blocks; i++) {
			Cell next = top.offset(0, 1, 0);

			if (!hasRoom(plant, next, top) || !plant.branch(next, PlantPart.CHORUS)) {
				break;
			}

			top = next;
		}

		return top;
	}

	/** Whether a block would touch nothing but the one it grows from, with room for a flower on top. */
	private static boolean hasRoom(PlantShape plant, Cell cell, Cell from) {
		Cell above = cell.offset(0, 1, 0);
		return isEmpty(plant, cell) && touchesOnly(plant, cell, from) && isEmpty(plant, above) && touchesOnly(plant, above, cell);
	}

	private static boolean isEmpty(PlantShape plant, Cell cell) {
		return plant.get(cell) == null && plant.isFree(cell);
	}

	private static boolean touchesOnly(PlantShape plant, Cell cell, Cell from) {
		for (int[] side : SIDES) {
			Cell near = cell.offset(side[0], side[1], side[2]);

			if (!near.equals(from) && plant.get(near) != null) {
				return false;
			}
		}

		return true;
	}

	/** A flower on top of the last block of an arm, but not on one that others hang beside. */
	private static void bloom(PlantShape plant, Cell top) {
		Cell below = top.offset(0, -1, 0);

		if (plant.get(below) == null || touchesOnly(plant, top, below)) {
			plant.branch(top.offset(0, 1, 0), PlantPart.FLOWER);
		}
	}
}
