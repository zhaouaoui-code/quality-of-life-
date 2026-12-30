package qualityoflife.lightning;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import qualityoflife.QualityOfLife;

/** Tells the server that a player with an empty hammer pressed the key for a ground slam while looking at this tesla coil. */
public record CoilRequest(BlockPos coil) implements CustomPacketPayload {
	public static final Type<CoilRequest> TYPE = new Type<>(QualityOfLife.id("charge_at_coil"));
	public static final StreamCodec<RegistryFriendlyByteBuf, CoilRequest> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, CoilRequest::coil, CoilRequest::new);

	@Override
	public Type<CoilRequest> type() {
		return TYPE;
	}
}
