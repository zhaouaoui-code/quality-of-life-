package qualityoflife.ferrite;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/** What a cave makes of the land, block by block. It is the same for every chunk, whichever of them is made first. */
final class CaveModel {
	/** Ferrite, if it is stone and near enough to the cave, or else as it was. */
	static final byte LAND = 0;
	static final byte AIR = 1;
	/** Air that may also be right below the grass, or instead of it. */
	static final byte OPEN = 2;
	static final byte WATER = 3;
	/** Ferrite, even if the land has a hole there. */
	static final byte ROCK = 4;
	/** The rest only takes the place of something solid, so that nothing of it hangs in the air of other caves. */
	static final byte FERRITE = 5;
	static final byte IRON = 6;
	static final byte THERMITE = 7;
	static final byte MOSS = 8;
	static final byte COBBLE = 9;
	static final byte MOSSY_COBBLE = 10;
	static final byte ORE = 11;
	/** And these need what they grow on. */
	static final byte PETALS = 12;
	static final byte VINE = 13;

	/** How often a kind can come in a row, in one byte with the kind itself. */
	private static final int[] LENGTHS = {1, 2, 3, 4, 5, 6, 7, 8, 12, 16, 24, 32, 48, 64, 96, 128};
	/** How far from the air of the cave there can still be ferrite. */
	static final int MARGIN = 10;
	/** Less rock than this doesn't stay between an opening and the grass, and ferrite doesn't come nearer to the grass than this. */
	static final int THIN = 3;
	private static final int STEP = 2;

	final long seed;
	final int minX;
	final int minY;
	final int minZ;
	final int sizeX;
	final int sizeY;
	final int sizeZ;
	private final byte[] packed;
	private final int[] starts;
	private final CaveNoise noise;
	private volatile byte[] distances;

	/** @param packed for one column after the other what is in it from below, each byte a kind and how often it comes in a row */
	CaveModel(long seed, int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ, byte[] packed) {
		this.seed = seed;
		this.minX = minX;
		this.minY = minY;
		this.minZ = minZ;
		this.sizeX = sizeX;
		this.sizeY = sizeY;
		this.sizeZ = sizeZ;
		this.packed = packed;
		noise = new CaveNoise(seed);
		starts = new int[sizeX * sizeZ];
		int at = 0;

		for (int column = 0; column < starts.length; column++) {
			starts[column] = at;

			for (int y = 0; y < sizeY; at++) {
				y += length(packed[at]);
			}
		}
	}

	static byte[] pack(byte[] cells, int sizeY) {
		ByteArrayOutputStream packed = new ByteArrayOutputStream();

		for (int column = 0; column < cells.length; column += sizeY) {
			for (int y = 0; y < sizeY;) {
				int length = 1;

				while (y + length < sizeY && cells[column + y + length] == cells[column + y]) {
					length++;
				}

				int code = LENGTHS.length - 1;

				while (LENGTHS[code] > length) {
					code--;
				}

				packed.write(cells[column + y] << 4 | code);
				y += LENGTHS[code];
			}
		}

		return packed.toByteArray();
	}

	private static int length(byte run) {
		return LENGTHS[run & 15];
	}

	byte[] packed() {
		return packed;
	}

	/** What is in a column, from the lowest block on. */
	void column(int x, int z, byte[] into) {
		x -= minX;
		z -= minZ;

		if (x < 0 || z < 0 || x >= sizeX || z >= sizeZ) {
			Arrays.fill(into, 0, sizeY, LAND);
			return;
		}

		int at = starts[x * sizeZ + z];

		for (int y = 0; y < sizeY; at++) {
			int end = y + length(packed[at]);
			Arrays.fill(into, y, end, (byte) (packed[at] >> 4 & 15));
			y = end;
		}
	}

	byte at(int x, int y, int z) {
		x -= minX;
		y -= minY;
		z -= minZ;

		if (x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ) {
			return LAND;
		}

		int at = starts[x * sizeZ + z];

		for (int passed = length(packed[at]); passed <= y; passed += length(packed[at])) {
			at++;
		}

		return (byte) (packed[at] >> 4 & 15);
	}

	/** From 0 to 1, for what differs from block to block. */
	double grain(int x, int y, int z) {
		return noise.grain(x, y, z);
	}

	/** The highest air of the cave in a column, or the lowest number if there is none. */
	int roof(int x, int z) {
		byte[] column = new byte[sizeY];
		column(x, z, column);

		for (int y = sizeY - 1; y >= 0; y--) {
			if (column[y] == AIR || column[y] == OPEN) {
				return minY + y;
			}
		}

		return Integer.MIN_VALUE;
	}

	boolean isOpen(int x, int z) {
		byte[] column = new byte[sizeY];
		column(x, z, column);

		for (byte kind : column) {
			if (kind == OPEN) {
				return true;
			}
		}

		return false;
	}

	/** The first rock below the sky where the cave is open, or the highest number if it isn't open there. */
	int openFloor(int x, int z) {
		byte[] column = new byte[sizeY];
		column(x, z, column);
		int y = sizeY - 1;

		while (y >= 0 && column[y] != OPEN) {
			y--;
		}

		if (y < 0) {
			return Integer.MAX_VALUE;
		}

		while (y >= 0 && isHollow(column[y])) {
			y--;
		}

		return minY + y;
	}

	/** Whether it belongs to a patch with an ordinary ore. */
	static boolean isPatch(byte kind) {
		return kind == COBBLE || kind == MOSSY_COBBLE || kind == ORE;
	}

	static boolean isHollow(byte kind) {
		return kind == AIR || kind == OPEN || kind == WATER || kind >= PETALS;
	}

	/** If water or lava here would run into the cave, or light what is in it. */
	boolean isBesideCave(int x, int y, int z) {
		for (int offsetX = -2; offsetX <= 2; offsetX++) {
			for (int offsetY = -2; offsetY <= 2; offsetY++) {
				for (int offsetZ = -2; offsetZ <= 2; offsetZ++) {
					if (Math.abs(offsetX) + Math.abs(offsetY) + Math.abs(offsetZ) <= 3 && at(x + offsetX, y + offsetY, z + offsetZ) != LAND) {
						return true;
					}
				}
			}
		}

		return false;
	}

	/** If the stone here is ferrite. Near the cave it always is, and further away less and less of it. */
	boolean isFerrite(int x, int y, int z) {
		double distance = distance(x, y, z);

		if (distance <= 1.6 || distance > MARGIN) {
			return distance <= 1.6;
		}

		double reach = 3.6 + 3.2 * noise.at(x, y, z, 23) + (noise.grain(x, y, z) - 0.5) * 1.7;
		return distance < reach + 4.2 && distance < reach + 2.8 * noise.at(x, y, z, 8.5) + 1.4 * noise.at(x, y, z, 3.7);
	}

	/** If a single block of stone here would have ferrite nearly all around it. The game would turn some of those into ores. */
	boolean isEnclosed(int x, int y, int z) {
		int others = distance(x, y, z) < MARGIN ? 0 : 6;

		for (int side = 0; side < 6 && others < 2; side++) {
			int way = side % 2 * 2 - 1;
			others += isFerrite(x + (side / 2 == 0 ? way : 0), y + (side / 2 == 1 ? way : 0), z + (side / 2 == 2 ? way : 0)) ? 0 : 1;
		}

		return others < 2;
	}

	/** To the air of the cave. */
	private double distance(int x, int y, int z) {
		byte[] distances = this.distances;

		if (distances == null) {
			synchronized (this) {
				distances = this.distances;

				if (distances == null) {
					distances = measure();
					this.distances = distances;
				}
			}
		}

		double partX = (x - minX + MARGIN - 0.5) / STEP;
		double partY = (y - minY + MARGIN - 0.5) / STEP;
		double partZ = (z - minZ + MARGIN - 0.5) / STEP;
		int cellX = (int) Math.floor(partX);
		int cellY = (int) Math.floor(partY);
		int cellZ = (int) Math.floor(partZ);

		if (cellX < 0 || cellY < 0 || cellZ < 0 || cellX >= cells(sizeX) - 1 || cellY >= cells(sizeY) - 1 || cellZ >= cells(sizeZ) - 1) {
			return 2 * MARGIN;
		}

		partX -= cellX;
		partY -= cellY;
		partZ -= cellZ;
		double sum = 0.0;

		for (int corner = 0; corner < 8; corner++) {
			double weight = ((corner & 1) == 0 ? 1 - partX : partX) * ((corner & 2) == 0 ? 1 - partY : partY) * ((corner & 4) == 0 ? 1 - partZ : partZ);
			sum += weight * distances[((cellX + (corner & 1)) * cells(sizeZ) + cellZ + (corner >> 2)) * cells(sizeY) + cellY + (corner >> 1 & 1)];
		}

		return sum * STEP / 3.0;
	}

	private static int cells(int size) {
		return (size + 2 * MARGIN + STEP - 1) / STEP;
	}

	/** In thirds of a step, which is how far it is to the next cell with air in it. */
	private byte[] measure() {
		int wide = cells(sizeX);
		int high = cells(sizeY);
		int deep = cells(sizeZ);
		byte[] distances = new byte[wide * high * deep];
		Arrays.fill(distances, (byte) 60);
		byte[] column = new byte[sizeY];

		for (int x = 0; x < sizeX; x++) {
			for (int z = 0; z < sizeZ; z++) {
				column(minX + x, minZ + z, column);

				for (int y = 0; y < sizeY; y++) {
					if (isHollow(column[y])) {
						distances[((x + MARGIN) / STEP * deep + (z + MARGIN) / STEP) * high + (y + MARGIN) / STEP] = 0;
					}
				}
			}
		}

		for (int turn = 0; turn < 2; turn++) {
			int way = turn == 0 ? 1 : -1;

			for (int i = 0; i < wide * deep; i++) {
				int cell = turn == 0 ? i : wide * deep - 1 - i;
				int x = cell / deep;
				int z = cell % deep;

				for (int j = 0; j < high; j++) {
					int y = turn == 0 ? j : high - 1 - j;
					int best = distances[cell * high + y];

					for (int neighbor = 0; neighbor < 13; neighbor++) {
						int offsetX = -(neighbor / 9 == 0 ? 1 : 0);
						int offsetZ = neighbor < 9 ? neighbor / 3 - 1 : neighbor < 12 ? -1 : 0;
						int offsetY = neighbor < 12 ? neighbor % 3 - 1 : -1;
						int nextX = x + offsetX * way;
						int nextY = y + offsetY * way;
						int nextZ = z + offsetZ * way;

						if (nextX >= 0 && nextY >= 0 && nextZ >= 0 && nextX < wide && nextY < high && nextZ < deep) {
							int length = 2 + Math.abs(offsetX) + Math.abs(offsetY) + Math.abs(offsetZ);
							best = Math.min(best, distances[(nextX * deep + nextZ) * high + nextY] + length);
						}
					}

					distances[cell * high + y] = (byte) best;
				}
			}
		}

		return distances;
	}
}
