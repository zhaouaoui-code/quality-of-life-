package qualityoflife.client.katana;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;

import qualityoflife.katana.Bleeding;

/** A small dark drop that falls down and is gone soon after it landed. */
public class BloodDropParticle extends SingleQuadParticle {
	private static final int ON_THE_GROUND = 8;

	private BloodDropParticle(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite, RandomSource random) {
		super(level, x, y, z, sprite);
		setSize(0.02F, 0.02F);
		this.quadSize = 0.05F + 0.025F * random.nextFloat();
		this.lifetime = 40;
		this.gravity = 0.7F;
		float light = random.nextFloat();
		setColor(0.42F + 0.13F * light, 0.03F, 0.04F);
	}

	public static void initialize() {
		ParticleProviderRegistry.getInstance().register(Bleeding.DROP, BloodDropParticle::provider);
	}

	private static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
		return (type, level, x, y, z, xSpeed, ySpeed, zSpeed, random) -> new BloodDropParticle(level, x, y, z, sprites.first(), random);
	}

	@Override
	public void tick() {
		super.tick();

		if (this.onGround && this.lifetime > this.age + ON_THE_GROUND) {
			this.lifetime = this.age + ON_THE_GROUND;
		}
	}

	@Override
	protected Layer getLayer() {
		return Layer.OPAQUE;
	}
}
