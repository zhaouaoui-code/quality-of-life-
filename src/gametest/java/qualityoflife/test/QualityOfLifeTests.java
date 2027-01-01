package qualityoflife.test;

/** What several tests share. */
final class QualityOfLifeTests {
	/**
	 * The environment of tests that finish everything in the world which still grows or is on its way. Tests in different
	 * environments never run at the same time, so they can't stop the plants or the lightning of others.
	 */
	static final String ALONE = "quality_of_life_test:alone";
	/** For tests that switch to peaceful for a while. All monsters around them vanish. */
	static final String PEACEFUL = "quality_of_life_test:peaceful";
	/** For tests that change the time of day for a while. The clock stands still in the morning until they do it, and the game puts it back after them. */
	static final String NIGHT = "quality_of_life_test:night";
	/** It stays morning there. In the others it can be any time of day, and at night villagers don't go to a workstation. */
	static final String DAY = "quality_of_life_test:day";
	/** The same a bit later, when villagers are at work. */
	static final String WORK = "quality_of_life_test:work";

	private QualityOfLifeTests() {
	}
}
