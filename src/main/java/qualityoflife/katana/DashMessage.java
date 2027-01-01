package qualityoflife.katana;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.ByIdMap;

import qualityoflife.QualityOfLife;

/** What the client of a player tells the server about their dash. It moves them, and says where they are as always, so the server hears everything in order. */
public record DashMessage(Kind kind) implements CustomPacketPayload {
	public static final Type<DashMessage> TYPE = new Type<>(QualityOfLife.id("katana_dash"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DashMessage> STREAM_CODEC = ByteBufCodecs.idMapper(
			ByIdMap.continuous(Kind::ordinal, Kind.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Kind::ordinal).map(DashMessage::new, DashMessage::kind).cast();

	public enum Kind {
		/** They pressed the key, but they can't dash right now. The server knows why. */
		ASKS,
		/** The blades begin to cross. */
		CROSSES,
		/** They rush off from where they are now. */
		RUSHES,
		/** They have arrived. */
		ARRIVES
	}

	@Override
	public Type<DashMessage> type() {
		return TYPE;
	}
}
