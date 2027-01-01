package qualityoflife.client.coffee;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/** A ring on the water that gets wider where a pan went in. */
public class PanRippleParticle extends SingleQuadParticle {
	static final int TICKS = 14;
	static final float ALPHA = 0.55F;
	/** In pixels of the pan. */
	static final float WIDER_PER_TICK = 0.75F;

	private final float pixel;
	private final float radius;

	private PanRippleParticle(ClientLevel level, double x, double y, double z, float pixel, float radius, TextureAtlasSprite sprite) {
		super(level, x, y, z, sprite);
		this.pixel = pixel;
		this.radius = radius;
		this.lifetime = TICKS;
		this.hasPhysics = false;
		setAlpha(ALPHA);
	}

	/** It doesn't move, so the numbers for its speed say how large a pixel of the pan is there, and how many of them its radius is at first. */
	static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
		return (type, level, x, y, z, pixel, radius, unused, random) -> new PanRippleParticle(level, x, y, z, (float) pixel, (float) radius, sprites.first());
	}

	@Override
	public void tick() {
		super.tick();
		setAlpha(ALPHA * (1.0F - (float) this.age / this.lifetime));
	}

	@Override
	public float getQuadSize(float partialTick) {
		return this.pixel * (this.radius + WIDER_PER_TICK * (this.age + partialTick));
	}

	/** It lies flat. */
	@Override
	public FacingCameraMode getFacingCameraMode() {
		return (rotation, camera, partialTick) -> rotation.rotationX(-Mth.HALF_PI);
	}

	@Override
	protected Layer getLayer() {
		return Layer.TRANSLUCENT;
	}
}
