package qualityoflife.katana;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/**
 * Tells a client that its player can jump off the water twice again.
 *
 * @param number the last jump before that. Those that are still on their way to the server count already.
 */
public record WaterJumpsBack(int number) implements CustomPacketPayload {
	public static final Type<WaterJumpsBack> TYPE = new Type<>(QualityOfLife.id("water_jumps_back"));
	public static final StreamCodec<RegistryFriendlyByteBuf, WaterJumpsBack> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, WaterJumpsBack::number, WaterJumpsBack::new);

	@Override
	public Type<WaterJumpsBack> type() {
		return TYPE;
	}
}
