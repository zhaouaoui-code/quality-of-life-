package qualityoflife.lightning;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.InteractionHand;

/**
 * Lightning that a player gathers in the hammer for a bolt. Everyone who sees them knows about it.
 *
 * @param hand the hand with the hammer
 * @param start the game time when they began
 * @param released whether they let go already, so that it shoots as soon as it can
 */
public record BoltCharge(InteractionHand hand, long start, boolean released) {
	public static final StreamCodec<RegistryFriendlyByteBuf, BoltCharge> STREAM_CODEC = StreamCodec.composite(
			InteractionHand.STREAM_CODEC, BoltCharge::hand, ByteBufCodecs.VAR_LONG, BoltCharge::start, ByteBufCodecs.BOOL, BoltCharge::released, BoltCharge::new);

	BoltCharge release() {
		return new BoltCharge(this.hand, this.start, true);
	}
}
