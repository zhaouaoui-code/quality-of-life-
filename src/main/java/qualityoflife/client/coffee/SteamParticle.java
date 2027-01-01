package qualityoflife.client.coffee;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;

/** A little steam out of the spout of a French press. It rises faster and faster and gets thinner. */
public class SteamParticle extends SingleQuadParticle {
	private static final float ALPHA = 0.7F;

	private final SpriteSet sprites;

	private SteamParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites, RandomSource random) {
		super(level, x, y, z, sprites.first());
		this.sprites = sprites;
		this.quadSize = 0.05F + random.nextFloat() * 0.04F;
		this.lifetime = 16 + random.nextInt(12);
		this.hasPhysics = false;
		this.friction = 0.98F;
		this.gravity = -0.01F;
		setAlpha(ALPHA);
		setParticleSpeed((random.nextFloat() - 0.5) * 0.01, 0.005 + random.nextFloat() * 0.008, (random.nextFloat() - 0.5) * 0.01);
		setSpriteFromAge(sprites);
	}

	static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
		return (type, level, x, y, z, xSpeed, ySpeed, zSpeed, random) -> new SteamParticle(level, x, y, z, sprites, random);
	}

	@Override
	public void tick() {
		super.tick();
		setSpriteFromAge(this.sprites);
		setAlpha(ALPHA * (1.0F - (float) this.age / this.lifetime));
	}

	@Override
	protected Layer getLayer() {
		return Layer.TRANSLUCENT;
	}
}
