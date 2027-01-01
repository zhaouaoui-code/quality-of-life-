package qualityoflife.katana;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/**
 * Tells the server how the player moves their two katanas at the click that comes right after this.
 *
 * @param number the client numbers them, so that it knows which of them the server has heard of
 * @param waited for how many ticks the player waited before they clicked
 */
public record KatanaClick(int number, Step step, int waited) implements CustomPacketPayload {
	public static final Type<KatanaClick> TYPE = new Type<>(QualityOfLife.id("katana_click"));
	public static final StreamCodec<RegistryFriendlyByteBuf, KatanaClick> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, KatanaClick::number, Step.STREAM_CODEC, KatanaClick::step, ByteBufCodecs.VAR_INT, KatanaClick::waited, KatanaClick::new);

	@Override
	public Type<KatanaClick> type() {
		return TYPE;
	}
}
