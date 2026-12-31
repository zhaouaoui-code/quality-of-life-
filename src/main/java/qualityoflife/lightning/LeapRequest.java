package qualityoflife.lightning;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/** Tells the server that a player tapped the key twice, and wants the hammer to pull them up. */
public record LeapRequest() implements CustomPacketPayload {
	public static final Type<LeapRequest> TYPE = new Type<>(QualityOfLife.id("hammer_leap"));
	public static final StreamCodec<RegistryFriendlyByteBuf, LeapRequest> STREAM_CODEC = StreamCodec.unit(new LeapRequest());

	@Override
	public Type<LeapRequest> type() {
		return TYPE;
	}
}
