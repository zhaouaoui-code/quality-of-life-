package qualityoflife.client.katana;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;

/** A light drop that flies where it is sent, and is gone when it is back at the water. The drops of the game are as dark as the water. */
public class DropParticle extends SingleQuadParticle {
	private final double surface;

	private DropParticle(ClientLevel level, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, TextureAtlasSprite sprite, RandomSource random) {
		super(level, x, y, z, sprite);
		this.surface = y;
		this.quadSize = 0.06F + random.nextFloat() * 0.05F;
		this.lifetime = 30;
		this.gravity = 1.0F;
		float light = random.nextFloat();
		setColor(0.6F + 0.35F * light, 0.8F + 0.17F * light, 1.0F);
		setParticleSpeed(xSpeed, ySpeed, zSpeed);
	}

	static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
		return (type, level, x, y, z, xSpeed, ySpeed, zSpeed, random) -> new DropParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, sprites.get(random), random);
	}

	@Override
	public void tick() {
		super.tick();

		if (this.y < this.surface) {
			remove();
		}
	}

	@Override
	protected Layer getLayer() {
		return Layer.OPAQUE;
	}
}
