package qualityoflife.ferrite;

import java.util.Random;

/** Soft random bumps in space, from -1 to 1, which are always the same for the same seed. */
final class CaveNoise {
	private final byte[] order = new byte[512];
	private final long seed;

	CaveNoise(long seed) {
		this.seed = seed;
		Random random = new Random(seed);

		for (int i = 0; i < 256; i++) {
			order[i] = (byte) i;
		}

		for (int i = 255; i > 0; i--) {
			int other = random.nextInt(i + 1);
			byte kept = order[i];
			order[i] = order[other];
			order[other] = kept;
		}

		System.arraycopy(order, 0, order, 256, 256);
	}

	/** @param size how wide the bumps are, in blocks */
	double at(double x, double y, double z, double size) {
		x /= size;
		y /= size;
		z /= size;
		int cellX = floor(x);
		int cellY = floor(y);
		int cellZ = floor(z);
		x -= cellX;
		y -= cellY;
		z -= cellZ;
		double partX = ease(x);
		double partY = ease(y);
		double partZ = ease(z);
		int west = (order[cellX & 255] & 255) + cellY;
		int east = (order[cellX + 1 & 255] & 255) + cellY;
		int westLow = (order[west & 255] & 255) + cellZ;
		int westHigh = (order[west + 1 & 255] & 255) + cellZ;
		int eastLow = (order[east & 255] & 255) + cellZ;
		int eastHigh = (order[east + 1 & 255] & 255) + cellZ;
		double low = mix(partZ,
				mix(partX, slope(westLow, x, y, z), slope(eastLow, x - 1, y, z)),
				mix(partX, slope(westLow + 1, x, y, z - 1), slope(eastLow + 1, x - 1, y, z - 1)));
		double high = mix(partZ,
				mix(partX, slope(westHigh, x, y - 1, z), slope(eastHigh, x - 1, y - 1, z)),
				mix(partX, slope(westHigh + 1, x, y - 1, z - 1), slope(eastHigh + 1, x - 1, y - 1, z - 1)));
		return mix(partY, low, high);
	}

	/** The same for the ground, which has no height. */
	double at(double x, double z, double size) {
		return at(x, size * 0.37, z, size);
	}

	/** From 0 to 1, and nothing that is next to it looks like it. */
	double grain(int x, int y, int z) {
		long mixed = seed ^ x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
		mixed = (mixed ^ mixed >>> 30) * 0xBF58476D1CE4E5B9L;
		mixed = (mixed ^ mixed >>> 27) * 0x94D049BB133111EBL;
		return ((mixed ^ mixed >>> 31) >>> 11) * 0x1.0p-53;
	}

	private static int floor(double number) {
		int whole = (int) number;
		return number < whole ? whole - 1 : whole;
	}

	private static double ease(double part) {
		return part * part * part * (part * (part * 6 - 15) + 10);
	}

	private static double mix(double part, double from, double to) {
		return from + part * (to - from);
	}

	private double slope(int corner, double x, double y, double z) {
		int side = order[corner & 255] & 15;
		double first = side < 8 ? x : y;
		double second = side < 4 ? y : side == 12 || side == 14 ? x : z;
		return ((side & 1) == 0 ? first : -first) + ((side & 2) == 0 ? second : -second);
	}
}
