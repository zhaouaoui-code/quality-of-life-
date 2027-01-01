package qualityoflife.katana;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.ByIdMap;

import qualityoflife.QualityOfLife;

/**
 * What the client of a player tells the server about their dash. It moves them, and says where they are as always, so the server hears everything in order.
 *
 * @param number which of their dashes begins when the blades cross, so that the server can say later which one it means. 0 for everything else
 * @param yaw where they look when they rush off, and 0 for everything else
 */
public record DashMessage(Kind kind, int number, float yaw) implements CustomPacketPayload {
	public static final Type<DashMessage> TYPE = new Type<>(QualityOfLife.id("katana_dash"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DashMessage> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.idMapper(ByIdMap.continuous(Kind::ordinal, Kind.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Kind::ordinal), DashMessage::kind,
			ByteBufCodecs.VAR_INT, DashMessage::number,
			ByteBufCodecs.FLOAT, DashMessage::yaw, DashMessage::new);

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

	public DashMessage(Kind kind) {
		this(kind, 0, 0.0F);
	}

	@Override
	public Type<DashMessage> type() {
		return TYPE;
	}
}
