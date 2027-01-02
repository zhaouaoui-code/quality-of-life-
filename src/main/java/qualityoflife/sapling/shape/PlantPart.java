package qualityoflife.sapling.shape;

/** What a large plant is made of. Which block that is depends on the kind of plant. */
public enum PlantPart {
	/** Logs or stems, along each axis. */
	LOG_X, LOG_Y, LOG_Z,
	/** Bark on every side, for knots and roots. */
	WOOD,
	/** Leaves, or the wart blocks of a huge fungus. */
	LEAVES,
	/** The second and third colour of leaves, for plants that have them. */
	LEAVES_2, LEAVES_3,
	/** Shroomlight in a huge fungus. */
	LIGHT,
	/** Vines that hang from leaves or cling to logs. */
	VINE,
	/** Pale moss that hangs straight down from leaves or logs. */
	MOSS,
	/** Mangrove roots, which stand in water without a hole in it. */
	ROOT,
	/** Hangs from a leaf of a mangrove. */
	PROPAGULE,
	/** Moss on top of a root. */
	CARPET,
	/** The stems and the flowers of a chorus plant. */
	CHORUS, FLOWER;

	public boolean isWood() {
		return this == LOG_X || this == LOG_Y || this == LOG_Z || this == WOOD;
	}

	public boolean isLeaves() {
		return this == LEAVES || this == LEAVES_2 || this == LEAVES_3;
	}

	/** What hangs from the rest of the plant and holds nothing itself. */
	public boolean isHanging() {
		return this == VINE || this == MOSS || this == PROPAGULE;
	}

	public boolean holdsVines() {
		return !isHanging() && this != CARPET;
	}

	/** Trunks, branches and stems, which never replace the blocks of anyone. */
	public boolean isTrunk() {
		return isWood() || this == ROOT || this == CHORUS || this == FLOWER;
	}
}
