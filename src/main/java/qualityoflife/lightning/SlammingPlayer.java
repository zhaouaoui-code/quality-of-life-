package qualityoflife.lightning;

import net.minecraft.world.InteractionHand;

/** Every player on the server. Between lifting the hammer and the hit they have to remember that they are at it. */
public interface SlammingPlayer {
	void qualityOfLife$startSlam(InteractionHand hand);

	boolean qualityOfLife$isSlamming();

	/** Something else happens instead. */
	void qualityOfLife$stopSlam();
}
