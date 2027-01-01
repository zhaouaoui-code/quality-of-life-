package qualityoflife.katana;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/**
 * Tells a client what comes after a click of its player. Only the server knows whether the click landed.
 *
 * @param number the click that the server heard of last. Others may be on their way to it.
 * @param step what the next one does
 * @param age how many ticks ago the last one landed
 */
public record KatanaNext(int number, Step step, int age) implements CustomPacketPayload {
	public static final Type<KatanaNext> TYPE = new Type<>(QualityOfLife.id("katana_next"));
	public static final StreamCodec<RegistryFriendlyByteBuf, KatanaNext> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, KatanaNext::number, Step.STREAM_CODEC, KatanaNext::step, ByteBufCodecs.VAR_INT, KatanaNext::age, KatanaNext::new);

	@Override
	public Type<KatanaNext> type() {
		return TYPE;
	}
}
