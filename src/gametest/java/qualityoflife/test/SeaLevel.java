package qualityoflife.test;

import org.jspecify.annotations.Nullable;

/** The sea of the game tests is below the world. Tests that need one say how high it is, and set this back to null in the same tick. */
public final class SeaLevel {
	public static volatile @Nullable Integer level;

	private SeaLevel() {
	}
}
