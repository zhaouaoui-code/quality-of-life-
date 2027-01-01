package qualityoflife.client.coffee;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;

/** A drop or a grain of sand that falls out of a pan and is gone in the water. */
public class PanDropParticle extends SingleQuadParticle {
	private static final int[] WATER = {0x78AFEB, 0x96C8F5, 0x5A96E1};
	private static final int[] SAND = {0xA58A5C, 0x866E46};

	private PanDropParticle(ClientLevel level, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, TextureAtlasSprite sprite, int[] colors, RandomSource random) {
		super(level, x, y, z, sprite);
		this.quadSize = 0.015F + random.nextFloat() * 0.01F;
		this.lifetime = 24;
		this.gravity = 1.0F;
		int color = colors[random.nextInt(colors.length)];
		setColor(ARGB.redFloat(color), ARGB.greenFloat(color), ARGB.blueFloat(color));
		setParticleSpeed(xSpeed, ySpeed, zSpeed);
	}

	static ParticleProvider<SimpleParticleType> water(SpriteSet sprites) {
		return (type, level, x, y, z, xSpeed, ySpeed, zSpeed, random) -> new PanDropParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, sprites.first(), WATER, random);
	}

	static ParticleProvider<SimpleParticleType> sand(SpriteSet sprites) {
		return (type, level, x, y, z, xSpeed, ySpeed, zSpeed, random) -> new PanDropParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, sprites.first(), SAND, random);
	}

	@Override
	public void tick() {
		super.tick();

		if (this.onGround || this.yd < 0.0 && this.level.getFluidState(BlockPos.containing(this.x, this.y, this.z)).is(FluidTags.WATER)) {
			remove();
		}
	}

	@Override
	protected Layer getLayer() {
		return Layer.OPAQUE;
	}
}
