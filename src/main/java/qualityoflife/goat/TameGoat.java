package qualityoflife.goat;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;

/**
 * What a tame goat remembers.
 *
 * @param owner whom it follows
 * @param stays whether it was told to wait where it is
 */
public record TameGoat(EntityReference<LivingEntity> owner, boolean stays) {
	public static final Codec<TameGoat> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			EntityReference.<LivingEntity>codec().fieldOf("owner").forGetter(TameGoat::owner),
			Codec.BOOL.optionalFieldOf("stays", false).forGetter(TameGoat::stays)
	).apply(instance, TameGoat::new));
	public static final StreamCodec<RegistryFriendlyByteBuf, TameGoat> STREAM_CODEC = StreamCodec.composite(
			EntityReference.<LivingEntity>streamCodec(), TameGoat::owner, ByteBufCodecs.BOOL, TameGoat::stays, TameGoat::new);
}
