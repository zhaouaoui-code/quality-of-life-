package qualityoflife.client;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** One puff of a cloud. It swells, hangs in the air, and shrinks away again. */
public class GasPuffParticle extends SingleQuadParticle {
	/** Closer to the eyes it would cover everything, in blocks. The fog does that better. */
	private static final double TOO_CLOSE = 1.4;
	private static final int SWELLING = 6;
	private static final int SHRINKING = 14;

	private GasPuffParticle(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite, RandomSource random, float size, int lifetime) {
		super(level, x, y, z, sprite);
		this.quadSize = size * (0.8F + random.nextFloat() * 0.4F);
		this.lifetime = lifetime + random.nextInt(lifetime / 2);
		this.roll = random.nextInt(4) * Mth.HALF_PI;
		this.oRoll = this.roll;
		this.hasPhysics = false;
		this.friction = 1.0F;
		this.gravity = 0.0F;
		float shade = 0.82F + random.nextFloat() * 0.18F;
		setColor(shade, shade, shade);
		setParticleSpeed((random.nextFloat() - 0.5) * 0.012, 0.002 + random.nextFloat() * 0.008, (random.nextFloat() - 0.5) * 0.012);
	}

	public static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites, float size, int lifetime) {
		return (type, level, x, y, z, xSpeed, ySpeed, zSpeed, random) -> new GasPuffParticle(level, x, y, z, sprites.get(random), random, size, lifetime);
	}

	@Override
	public float getQuadSize(float partialTick) {
		float time = this.age + partialTick;
		return this.quadSize * Mth.clamp(Math.min((time + 1.0F) / SWELLING, (this.lifetime - time) / SHRINKING), 0.0F, 1.0F);
	}

	@Override
	public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {
		if (camera.position().distanceToSqr(this.x, this.y, this.z) > TOO_CLOSE * TOO_CLOSE) {
			super.extract(state, camera, partialTick);
		}
	}

	@Override
	protected Layer getLayer() {
		return Layer.bySprite(this.sprite);
	}
}
