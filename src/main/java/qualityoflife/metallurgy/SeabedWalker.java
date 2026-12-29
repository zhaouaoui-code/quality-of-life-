package qualityoflife.metallurgy;

/** A player, who with {@link Alloy#SEA} armor runs on the bottom of the water instead of swimming along it. */
public interface SeabedWalker {
	/** True from touching the bottom until jumping off it. */
	boolean qualityOfLife$isOnSeabed();

	/** Called on the server for every message that says the player holds the jump key. */
	void qualityOfLife$noticeJump();
}
