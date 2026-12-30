package qualityoflife.lightning;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/** Tells the server that a player pressed the key for a ground slam. */
public record SlamRequest() implements CustomPacketPayload {
	public static final Type<SlamRequest> TYPE = new Type<>(QualityOfLife.id("ground_slam"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SlamRequest> STREAM_CODEC = StreamCodec.unit(new SlamRequest());

	@Override
	public Type<SlamRequest> type() {
		return TYPE;
	}
}
