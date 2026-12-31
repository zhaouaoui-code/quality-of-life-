package qualityoflife.dynamite;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** What fills the air for a while. */
public enum Gas implements Filling {
	/** Of basalt dust. Nobody can see through it. */
	SMOKE,
	/** Of sulfur powder. Whoever breathes it gets dizzy. */
	SULFUR;

	@Override
	public ParticleOptions sparks() {
		return this == SMOKE ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMALL_FLAME;
	}

	SoundEvent sound() {
		return this == SMOKE ? Dynamite.SMOKE_SPREADS : Dynamite.SULFUR_SPREADS;
	}

	@Override
	public void spill(ServerLevel level, Vec3 center, Amount amount, @Nullable Entity owner) {
		switch (amount) {
			case TNT -> GasCloud.release(level, center, this, 6.0F, 400);
			case STICK -> GasCloud.release(level, center, this, 3.5F, 200);
			case BOMB -> GasCloud.release(level, center, this, 4.5F, 300);
		}
	}
}
