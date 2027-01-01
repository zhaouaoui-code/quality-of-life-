package qualityoflife.ferrite;

/** What grows above a cave. */
enum CaveGrove {
	CHERRY(0.85),
	/** They lie far from each other anyway, and have fewer caves. */
	PALE(0.21);

	/** How many of the groves have a cave, as far as there is a good place for it. */
	final double share;

	CaveGrove(double share) {
		this.share = share;
	}
}
