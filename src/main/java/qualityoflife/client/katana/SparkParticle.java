package qualityoflife.client.katana;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import qualityoflife.katana.Guard;

/** A spark from two blades. It falls down and cools off. */
public class SparkParticle extends SingleQuadParticle {
	/** As large as a pixel of the katana, which is much nearer if it is one's own. */
	private static final float SIZE = 0.022F;
	private static final double FAR = 2.0;

	private SparkParticle(ClientLevel level, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, TextureAtlasSprite sprite, RandomSource random) {
		super(level, x, y, z, sprite);
		double distance = Math.sqrt(Minecraft.getInstance().gameRenderer.mainCamera().position().distanceToSqr(x, y, z));
		float scale = (float) Mth.clamp(distance / FAR, 0.35, 1.0);
		this.quadSize = scale * SIZE * (0.8F + 0.5F * random.nextFloat());
		this.lifetime = 5 + random.nextInt(5);
		this.gravity = 0.45F * scale;
		this.hasPhysics = false;
		setColor(1.0F, 0.95F, 0.7F);
		setParticleSpeed(xSpeed, ySpeed, zSpeed);
	}

	public static void initialize() {
		ParticleProviderRegistry.getInstance().register(Guard.SPARK, SparkParticle::provider);
	}

	private static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
		return (type, level, x, y, z, xSpeed, ySpeed, zSpeed, random) -> new SparkParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, sprites.get(random), random);
	}

	@Override
	public void tick() {
		super.tick();
		float age = (float) this.age / this.lifetime;
		setColor(1.0F, 0.95F - 0.5F * age, 0.7F - 0.55F * age);
	}

	@Override
	protected int getLightCoords(float partialTick) {
		return LightCoordsUtil.FULL_BRIGHT;
	}

	@Override
	protected Layer getLayer() {
		return Layer.OPAQUE;
	}
}
