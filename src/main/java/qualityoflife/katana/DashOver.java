package qualityoflife.katana;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/** Tells a client that its player can't dash, or not any further. */
public record DashOver() implements CustomPacketPayload {
	public static final Type<DashOver> TYPE = new Type<>(QualityOfLife.id("katana_dash_over"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DashOver> STREAM_CODEC = StreamCodec.unit(new DashOver());

	@Override
	public Type<DashOver> type() {
		return TYPE;
	}
}
