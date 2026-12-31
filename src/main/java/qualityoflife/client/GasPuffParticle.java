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
	/** Closer to the eyes it would cover everything, in blocks, so it gets smaller until it is gone. The fog does that better. */
	private static final double TOO_CLOSE = 1.0;
	private static final double CLOSE = 1.8;
	private static final int SWELLING = 6;
	private static final int SHRINKING = 14;

	private float closeness = 1.0F;

	private GasPuffParticle(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite, RandomSource random, float size, float alpha, int lifetime) {
		super(level, x, y, z, sprite);
		setAlpha(alpha);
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

	public static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites, float size, float alpha, int lifetime) {
		return (type, level, x, y, z, xSpeed, ySpeed, zSpeed, random) -> new GasPuffParticle(level, x, y, z, sprites.get(random), random, size, alpha, lifetime);
	}

	@Override
	public float getQuadSize(float partialTick) {
		float time = this.age + partialTick;
		return this.quadSize * this.closeness * Mth.clamp(Math.min((time + 1.0F) / SWELLING, (this.lifetime - time) / SHRINKING), 0.0F, 1.0F);
	}

	@Override
	public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {
		double distance = Math.sqrt(camera.position().distanceToSqr(this.x, this.y, this.z));
		this.closeness = (float) Mth.clamp((distance - TOO_CLOSE) / (CLOSE - TOO_CLOSE), 0.0, 1.0);

		if (this.closeness > 0.0F) {
			super.extract(state, camera, partialTick);
		}
	}

	@Override
	protected Layer getLayer() {
		return this.alpha < 1.0F ? Layer.TRANSLUCENT : Layer.OPAQUE;
	}
}
