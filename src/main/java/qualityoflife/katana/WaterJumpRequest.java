package qualityoflife.katana;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/**
 * Tells the server that a player jumped off the water.
 *
 * @param number the client numbers them, so that it knows which of them the server has heard of
 */
public record WaterJumpRequest(int number) implements CustomPacketPayload {
	public static final Type<WaterJumpRequest> TYPE = new Type<>(QualityOfLife.id("water_jump"));
	public static final StreamCodec<RegistryFriendlyByteBuf, WaterJumpRequest> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, WaterJumpRequest::number, WaterJumpRequest::new);

	@Override
	public Type<WaterJumpRequest> type() {
		return TYPE;
	}
}
