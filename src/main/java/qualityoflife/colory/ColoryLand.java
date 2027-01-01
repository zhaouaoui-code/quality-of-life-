package qualityoflife.colory;

/** The land as it will be once all caves are cut into it, and before anything grows or stands in it. */
public interface ColoryLand {
	byte ROCK = 0;
	byte AIR = 1;
	/** Water or lava. */
	byte FLUID = 2;

	byte at(int x, int y, int z);

	default boolean isRock(int x, int y, int z) {
		return at(x, y, z) == ROCK;
	}
}
