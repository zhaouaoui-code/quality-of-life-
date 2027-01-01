package qualityoflife.katana;

/**
 * What a client expects of the next click of its player. The arms start to move with the click, and the answer of the server would
 * come too late for that.
 */
public final class ExpectedStep {
	private Step next = Step.SWING;
	/** The age of the player at the last click. */
	private int time;
	private int clicks;

	/**
	 * Called for a click that lands, as far as the client can tell.
	 *
	 * @param now the age of the player
	 * @param waited for how many ticks they waited before they clicked
	 * @return what it does, which the server has to hear before it hears of the click
	 */
	public KatanaClick click(int now, int waited) {
		Step step = now - this.time <= TwoKatanas.PATIENCE ? this.next : Step.SWING;
		this.next = step.next();
		this.time = now;
		this.clicks++;
		return new KatanaClick(this.clicks, step, waited);
	}

	/** Called for every answer of the server. */
	public void correct(KatanaNext answer, int now) {
		Step step = answer.step();

		for (int i = answer.number(); i < this.clicks; i++) {
			step = step.next();
		}

		if (step != this.next) {
			this.next = step;

			if (answer.number() == this.clicks) {
				this.time = now - answer.age();
			}
		}
	}

	public void startOver() {
		this.next = Step.SWING;
	}
}
