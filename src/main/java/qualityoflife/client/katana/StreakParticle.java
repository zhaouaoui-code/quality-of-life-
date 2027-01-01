package qualityoflife.client.katana;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import qualityoflife.katana.Dash;

/** A thin light line beside somebody who rushes past. It stays where it is, and fades. */
public class StreakParticle extends SingleQuadParticle {
	private static final int LIFETIME = 5;
	private static final float BRIGHTNESS = 0.7F;

	private final Vector3f way;

	/** @param way from its middle to its end */
	private StreakParticle(ClientLevel level, double x, double y, double z, Vector3f way, TextureAtlasSprite sprite) {
		super(level, x, y, z, sprite);
		this.quadSize = way.length();
		this.way = way.normalize();
		this.lifetime = LIFETIME;
		setAlpha(BRIGHTNESS);
	}

	public static void initialize() {
		ParticleProviderRegistry.getInstance().register(Dash.STREAK, StreakParticle::provider);
	}

	private static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
		return (type, level, x, y, z, xWay, yWay, zWay, random) -> new StreakParticle(level, x, y, z, new Vector3f((float) xWay, (float) yWay, (float) zWay), sprites.first());
	}

	@Override
	public void tick() {
		if (this.age++ >= this.lifetime) {
			remove();
		}
	}

	@Override
	public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {
		Vec3 eyes = camera.position().subtract(this.x, this.y, this.z);
		Vector3f right = this.way.cross((float) eyes.x, (float) eyes.y, (float) eyes.z, new Vector3f());

		if (right.lengthSquared() > 1.0E-4F) {
			right.normalize();
			setAlpha(BRIGHTNESS * Math.max(1.0F - (this.age + partialTick) / (this.lifetime + 1.0F), 0.0F));
			extractRotatedQuad(state, camera, new Quaternionf().setFromNormalized(new Matrix3f(right, this.way, right.cross(this.way, new Vector3f()))), partialTick);
		}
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
