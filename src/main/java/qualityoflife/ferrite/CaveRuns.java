package qualityoflife.ferrite;

import java.util.Arrays;

/** What hangs together in the cells of a cave. Cells above each other that are all hollow or all solid are taken as one, because there are far fewer of those runs than cells. */
final class CaveRuns {
	private final byte[] cells;
	private final int sizeX;
	private final int sizeY;
	private final int sizeZ;
	/** The first run of each column, and after the last column how many there are. */
	private final int[] firsts;
	/** The lowest cell of each run. It ends where the next one of its column begins, or at the top. */
	private int[] bottoms = new int[1024];
	private int[] columns = new int[1024];
	private boolean[] hollow = new boolean[1024];
	private final boolean[] seen;
	private final int[] found;

	/** @param cells column after column */
	CaveRuns(byte[] cells, int sizeX, int sizeY, int sizeZ) {
		this.cells = cells;
		this.sizeX = sizeX;
		this.sizeY = sizeY;
		this.sizeZ = sizeZ;
		firsts = new int[sizeX * sizeZ + 1];
		int count = 0;

		for (int column = 0; column < sizeX * sizeZ; column++) {
			firsts[column] = count;

			for (int y = 0; y < sizeY; y++) {
				boolean isHollow = CavePlan.isHollow(cells[column * sizeY + y]);

				if (y == 0 || isHollow != hollow[count - 1]) {
					if (count == bottoms.length) {
						bottoms = Arrays.copyOf(bottoms, 2 * count);
						columns = Arrays.copyOf(columns, 2 * count);
						hollow = Arrays.copyOf(hollow, 2 * count);
					}

					bottoms[count] = y;
					columns[count] = column;
					hollow[count++] = isHollow;
				}
			}
		}

		firsts[sizeX * sizeZ] = count;
		seen = new boolean[count];
		found = new int[count];
	}

	/**
	 * Fills up all other holes.
	 *
	 * @return how many cells the biggest one has
	 */
	int keepBiggestHole() {
		int[] biggest = {};
		int most = 0;

		for (int run = 0; run < found.length; run++) {
			if (hollow[run] && !seen[run]) {
				int count = spread(run);
				int size = 0;

				for (int i = 0; i < count; i++) {
					size += top(found[i]) - bottoms[found[i]];
				}

				if (size > most) {
					most = size;
					biggest = Arrays.copyOf(found, count);
				}
			}
		}

		Arrays.fill(seen, false);

		for (int run : biggest) {
			seen[run] = true;
		}

		for (int run = 0; run < found.length; run++) {
			if (hollow[run] && !seen[run]) {
				hollow[run] = false;
				fill(run, CaveModel.LAND);
			}
		}

		return most;
	}

	/** Takes away everything solid that doesn't hang together with the edge, which is the land around. */
	void dropLoose() {
		for (int run = 0; run < found.length; run++) {
			int x = columns[run] / sizeZ;
			int z = columns[run] % sizeZ;

			if (!hollow[run] && !seen[run] && (x == 0 || z == 0 || x == sizeX - 1 || z == sizeZ - 1 || bottoms[run] == 0 || top(run) == sizeY)) {
				spread(run);
			}
		}

		for (int run = 0; run < found.length; run++) {
			if (!hollow[run] && !seen[run]) {
				fill(run, CaveModel.AIR);
			}
		}
	}

	private int top(int run) {
		return run + 1 < firsts[columns[run] + 1] ? bottoms[run + 1] : sizeY;
	}

	private void fill(int run, byte kind) {
		Arrays.fill(cells, columns[run] * sizeY + bottoms[run], columns[run] * sizeY + top(run), kind);
	}

	/**
	 * Finds everything that hangs together with this one.
	 *
	 * @return how many there are, which stand in the list then
	 */
	private int spread(int start) {
		found[0] = start;
		seen[start] = true;
		int count = 1;

		for (int i = 0; i < count; i++) {
			int run = found[i];
			int column = columns[run];
			int x = column / sizeZ;
			int z = column % sizeZ;
			count = look(run, column, count);
			count = x > 0 ? look(run, column - sizeZ, count) : count;
			count = x < sizeX - 1 ? look(run, column + sizeZ, count) : count;
			count = z > 0 ? look(run, column - 1, count) : count;
			count = z < sizeZ - 1 ? look(run, column + 1, count) : count;
		}

		return count;
	}

	/** Which runs of a column touch this one. In its own column there are some of the same kind above each other once holes have been filled up. */
	private int look(int run, int column, int count) {
		int reach = column == columns[run] ? 1 : 0;

		for (int other = firsts[column]; other < firsts[column + 1] && bottoms[other] < top(run) + reach; other++) {
			if (!seen[other] && hollow[other] == hollow[run] && top(other) + reach > bottoms[run]) {
				seen[other] = true;
				found[count++] = other;
			}
		}

		return count;
	}
}
