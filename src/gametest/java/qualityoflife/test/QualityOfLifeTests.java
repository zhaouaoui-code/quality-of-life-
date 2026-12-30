package qualityoflife.test;

/** What several tests share. */
final class QualityOfLifeTests {
	/**
	 * The environment of tests that finish everything in the world which still grows or is on its way. Tests in different
	 * environments never run at the same time, so they can't stop the plants or the lightning of others.
	 */
	static final String ALONE = "quality_of_life_test:alone";

	private QualityOfLifeTests() {
	}
}
