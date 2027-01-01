package qualityoflife.katana;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/**
 * Tells a client that its player doesn't block, either not any more or not at all. It lifts the katanas before the server has answered.
 *
 * @param dashes whether they pressed the key with two Dash Katanas in their hands, and their client didn't know that yet. Then it lets them dash
 */
public record GuardOver(boolean dashes) implements CustomPacketPayload {
	public static final Type<GuardOver> TYPE = new Type<>(QualityOfLife.id("katana_guard_over"));
	public static final StreamCodec<RegistryFriendlyByteBuf, GuardOver> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, GuardOver::dashes, GuardOver::new);

	@Override
	public Type<GuardOver> type() {
		return TYPE;
	}
}
