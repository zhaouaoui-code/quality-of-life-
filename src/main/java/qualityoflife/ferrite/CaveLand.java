package qualityoflife.ferrite;

/** The land as it would be without a cave, as far as one can know it before it is made. */
interface CaveLand {
	byte ROCK = 0;
	byte AIR = 1;
	byte FLUID = 2;
	/** Nothing of a cave looks at what is further down. */
	int BOTTOM = -12;

	/** What is in a column, from the bottom up to its highest block, which is water if it lies under water. */
	byte[] column(int x, int z);

	boolean isBelowCherries(int x, int z);
}
