package qualityoflife.katana;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/**
 * Tells a client that its player can't dash, or not any further.
 *
 * @param number which of their dashes it is about. On a slow connection the next one may have begun already.
 */
public record DashOver(int number) implements CustomPacketPayload {
	public static final Type<DashOver> TYPE = new Type<>(QualityOfLife.id("katana_dash_over"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DashOver> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, DashOver::number, DashOver::new);

	@Override
	public Type<DashOver> type() {
		return TYPE;
	}
}
