package qualityoflife.katana;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/** Tells the server that a player wants to cross their two katanas. */
public record GuardRequest() implements CustomPacketPayload {
	public static final Type<GuardRequest> TYPE = new Type<>(QualityOfLife.id("katana_guard"));
	public static final StreamCodec<RegistryFriendlyByteBuf, GuardRequest> STREAM_CODEC = StreamCodec.unit(new GuardRequest());

	@Override
	public Type<GuardRequest> type() {
		return TYPE;
	}
}
