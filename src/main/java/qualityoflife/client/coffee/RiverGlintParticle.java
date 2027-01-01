package qualityoflife.client.coffee;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** A short sparkle on the water. */
public class RiverGlintParticle extends SingleQuadParticle {
	private final SpriteSet sprites;

	private RiverGlintParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites, RandomSource random) {
		super(level, x, y, z, sprites.first());
		this.sprites = sprites;
		this.quadSize = 0.16F + random.nextFloat() * 0.06F;
		// Half of it would be under the water.
		setPos(x, y + this.quadSize * 0.7F, z);
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		this.lifetime = 14 + random.nextInt(6);
		this.hasPhysics = false;
		setSpriteFromAge(sprites);
	}

	static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
		return (type, level, x, y, z, xSpeed, ySpeed, zSpeed, random) -> new RiverGlintParticle(level, x, y, z, sprites, random);
	}

	@Override
	public void tick() {
		super.tick();
		setSpriteFromAge(this.sprites);
	}

	@Override
	public float getQuadSize(float partialTick) {
		return this.quadSize * Mth.sin(Math.min((this.age + partialTick) / this.lifetime, 1.0F) * Mth.PI);
	}

	@Override
	protected int getLightCoords(float partialTick) {
		return LightCoordsUtil.FULL_BRIGHT;
	}

	@Override
	protected Layer getLayer() {
		return Layer.TRANSLUCENT;
	}
}
