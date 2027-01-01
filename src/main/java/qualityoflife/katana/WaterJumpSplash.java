package qualityoflife.katana;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;

/**
 * Lets everybody around see that somebody jumped off the water.
 *
 * @param feet where they were
 * @param surface how high the water below them is
 * @param isSecond whether it was the second jump, which sounds higher
 */
public record WaterJumpSplash(Vec3 feet, double surface, boolean isSecond) implements CustomPacketPayload {
	public static final Type<WaterJumpSplash> TYPE = new Type<>(QualityOfLife.id("water_jump_splash"));
	public static final StreamCodec<RegistryFriendlyByteBuf, WaterJumpSplash> STREAM_CODEC = StreamCodec.composite(
			Vec3.STREAM_CODEC, WaterJumpSplash::feet, ByteBufCodecs.DOUBLE, WaterJumpSplash::surface, ByteBufCodecs.BOOL, WaterJumpSplash::isSecond, WaterJumpSplash::new);

	@Override
	public Type<WaterJumpSplash> type() {
		return TYPE;
	}
}
