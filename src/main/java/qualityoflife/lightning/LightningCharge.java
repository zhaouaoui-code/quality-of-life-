package qualityoflife.lightning;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;

/**
 * What a tesla coil has put into a weapon.
 *
 * @param left how many hits can still strike like lightning
 * @param full how many there were right after charging
 */
public record LightningCharge(int left, int full) {
	public static final Codec<LightningCharge> CODEC = RecordCodecBuilder.<LightningCharge>create(charge -> charge.group(
			ExtraCodecs.POSITIVE_INT.fieldOf("left").forGetter(LightningCharge::left),
			ExtraCodecs.POSITIVE_INT.fieldOf("full").forGetter(LightningCharge::full)
	).apply(charge, LightningCharge::new)).validate(charge -> charge.left <= charge.full
			? DataResult.success(charge)
			: DataResult.error(() -> "More lightning strikes left than a full charge has"));
	public static final StreamCodec<ByteBuf, LightningCharge> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, LightningCharge::left,
			ByteBufCodecs.VAR_INT, LightningCharge::full,
			LightningCharge::new);
}
