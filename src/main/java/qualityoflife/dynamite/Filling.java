package qualityoflife.dynamite;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** What is mixed into an explosive, and gets out when it goes off. */
public interface Filling {
	/** What flies off a burning fuse. */
	ParticleOptions sparks();

	/** What the explosion breaks, and whom it hurts. The game has nothing special in mind if there is no usual one. */
	default @Nullable ExplosionDamageCalculator blast(Amount amount, @Nullable ExplosionDamageCalculator usual) {
		return usual;
	}

	/** After the explosion, so that it also gets into the crater. */
	void spill(ServerLevel level, Vec3 center, Amount amount, @Nullable Entity owner);

	enum Amount {
		/** Of a whole block. */
		TNT,
		/** Of one of the four sticks that a block makes. */
		STICK,
		/** Of a bomb with nothing else in it. */
		BOMB
	}
}
