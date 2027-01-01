package qualityoflife.test;

/** What several tests share. */
final class QualityOfLifeTests {
	/**
	 * The environment of tests that finish everything in the world which still grows or is on its way. Tests in different
	 * environments never run at the same time, so they can't stop the plants or the lightning of others. It starts in the morning.
	 */
	static final String ALONE = "quality_of_life_test:alone";
	/** For tests that switch to peaceful for a while. All monsters around them vanish. */
	static final String PEACEFUL = "quality_of_life_test:peaceful";
	/** For tests that change the time of day for a while. They start in the morning, and the game puts the clock back after them. */
	static final String NIGHT = "quality_of_life_test:night";
	/** For villagers that need a job, which starts in the morning. At night they don't go to a workstation, and it can be any time of day when the other tests run. */
	static final String DAY = "quality_of_life_test:day";

	private QualityOfLifeTests() {
	}
}
