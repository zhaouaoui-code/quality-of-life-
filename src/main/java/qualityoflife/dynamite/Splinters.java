package qualityoflife.dynamite;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Of iron, for mining: they cut deep into stone, and leave ores in the wall. */
public enum Splinters implements Filling {
	IRON;

	/** Stone has 6. With this, TNT breaks about 3 times as much of it. */
	private static final float WHOLE_HARDNESS = 1.5F;
	/** A stick is much weaker, so stone has to be softer for it to break about 3 times as much too. */
	private static final float STICK_HARDNESS = 0.3F;

	@Override
	public ParticleOptions sparks() {
		return ParticleTypes.CRIT;
	}

	@Override
	public ExplosionDamageCalculator blast(Amount amount, @Nullable ExplosionDamageCalculator usual) {
		return new MiningBlast(usual == null ? new ExplosionDamageCalculator() : usual, amount == Amount.TNT ? WHOLE_HARDNESS : STICK_HARDNESS);
	}

	@Override
	public void spill(ServerLevel level, Vec3 center, Amount amount, @Nullable Entity owner) {
		level.sendParticles(ParticleTypes.CRIT, center.x, center.y + 0.3, center.z, amount == Amount.TNT ? 60 : 20, 0.3, 0.3, 0.3, 0.8);
	}
}
