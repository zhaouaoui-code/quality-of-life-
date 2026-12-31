package qualityoflife.lightning;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/** Tells the server what a player who wants a lightning bolt does with the key. */
public record BoltRequest(Action action) implements CustomPacketPayload {
	public static final Type<BoltRequest> TYPE = new Type<>(QualityOfLife.id("hammer_bolt"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BoltRequest> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.idMapper(Action::byId, Action::ordinal), BoltRequest::action, BoltRequest::new);

	public enum Action {
		/** They let go too early, or can't go on. */
		STOP,
		/** They hold it down long enough that it can't be a tap. */
		CHARGE,
		/** They let go after long enough. */
		SHOOT;

		private static Action byId(int id) {
			return id >= 0 && id < values().length ? values()[id] : STOP;
		}
	}

	@Override
	public Type<BoltRequest> type() {
		return TYPE;
	}
}
