package qualityoflife.ferrite;

import java.util.List;
import java.util.Random;

/** The ordinary ores, which lie in patches of cobblestone. At every height each is about as frequent as in the other caves there. */
enum CaveOre {
	COAL(new Layer(136, 320, true, 660), new Layer(0, 192, false, 220)),
	COPPER(new Layer(-16, 112, false, 134)),
	IRON(new Layer(80, 384, false, 612), new Layer(-24, 56, false, 68), new Layer(-64, 72, true, 20)),
	GOLD(new Layer(-64, 32, false, 14)),
	REDSTONE(new Layer(-64, 15, true, 23), new Layer(-96, -32, false, 46)),
	LAPIS(new Layer(-32, 32, false, 10)),
	DIAMOND(new Layer(-144, 16, false, 7), new Layer(-64, -4, true, 6)),
	/** Only in the mountains. */
	EMERALD(new Layer(-16, 480, false, 50));

	/**
	 * Where the game puts an ore.
	 *
	 * @param isEven or else most of it lies in the middle between the lowest and the highest place
	 * @param blocks about how many of them are in one chunk, without those that the game keeps away from caves
	 */
	private record Layer(int lowest, int highest, boolean isEven, double blocks) {
		private double at(int y) {
			if (y < lowest || y > highest) {
				return 0.0;
			}

			double half = (highest - lowest) / 2.0;
			return isEven ? blocks / (highest - lowest + 1) : blocks * (half - Math.abs(y - lowest - half)) / (half * half);
		}
	}

	private final List<Layer> layers;

	CaveOre(Layer... layers) {
		this.layers = List.of(layers);
	}

	/** One of those that there are at this height. */
	static CaveOre choose(int y, CaveGrove grove, Random random) {
		double[] chances = new double[values().length];
		double sum = 0.0;

		for (CaveOre ore : values()) {
			if (ore != EMERALD || grove == CaveGrove.CHERRY) {
				chances[ore.ordinal()] = ore.layers.stream().mapToDouble(layer -> layer.at(y)).sum() / ore.averageSize();
				sum += chances[ore.ordinal()];
			}
		}

		double dice = random.nextDouble() * sum;

		for (CaveOre ore : values()) {
			dice -= chances[ore.ordinal()];

			if (dice < 0.0) {
				return ore;
			}
		}

		return COAL;
	}

	private boolean isRare() {
		return this == DIAMOND || this == EMERALD;
	}

	/** How many blocks there are in a vein, 1 to 3 or 2 to 7. */
	int size(Random random) {
		return isRare() ? 1 + random.nextInt(3) : 2 + random.nextInt(6);
	}

	private double averageSize() {
		return isRare() ? 2.0 : 4.5;
	}
}
