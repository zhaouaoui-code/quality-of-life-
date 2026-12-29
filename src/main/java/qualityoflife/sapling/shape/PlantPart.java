package qualityoflife.sapling.shape;

/** What a large plant is made of. Which block that is depends on the kind of plant. */
public enum PlantPart {
	/** Logs or stems, along each axis. */
	LOG_X, LOG_Y, LOG_Z,
	/** Bark on every side, for knots and roots. */
	WOOD,
	/** Leaves, or the wart blocks of a huge fungus. */
	LEAVES,
	/** Shroomlight in a huge fungus. */
	LIGHT,
	/** Vines that hang from leaves or cling to logs. */
	VINE,
	/** The stems and the flowers of a chorus plant. */
	CHORUS, FLOWER;

	public boolean isWood() {
		return this == LOG_X || this == LOG_Y || this == LOG_Z || this == WOOD;
	}

	/** Trunks, branches and stems, which never replace the blocks of anyone. */
	public boolean isTrunk() {
		return isWood() || this == CHORUS || this == FLOWER;
	}
}
