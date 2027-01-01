package qualityoflife.client.katana;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import qualityoflife.katana.Slashes;

/** The thin trace of a blade in the air, which always shows its face to whoever looks at it. */
public class CutParticle extends SingleQuadParticle {
	private static final int LIFETIME = 4;

	private final SpriteSet sprites;
	/** Where the cut comes from, which is up in the picture. */
	private final Vector3f up;
	private boolean isMirrored;

	private CutParticle(ClientLevel level, double x, double y, double z, Vector3f cut, SpriteSet sprites) {
		super(level, x, y, z, sprites.first());
		this.sprites = sprites;
		this.quadSize = cut.length();
		this.up = cut.normalize(-1.0F, new Vector3f());
		this.lifetime = LIFETIME;
		setSpriteFromAge(sprites);
	}

	static void initialize() {
		ParticleProviderRegistry.getInstance().register(Slashes.CUT, CutParticle::provider);
		ParticleProviderRegistry.getInstance().register(Slashes.LAST_CUT, CutParticle::provider);
	}

	private static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
		return (type, level, x, y, z, xCut, yCut, zCut, random) -> new CutParticle(level, x, y, z, new Vector3f((float) xCut, (float) yCut, (float) zCut), sprites);
	}

	@Override
	public void tick() {
		if (this.age++ >= this.lifetime) {
			remove();
		} else {
			setSpriteFromAge(this.sprites);
		}
	}

	@Override
	public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {
		Vec3 way = camera.position().subtract(this.x, this.y, this.z);
		Vector3f right = this.up.cross((float) way.x, (float) way.y, (float) way.z, new Vector3f());

		// Otherwise it points right at them, and there is nothing to see.
		if (right.lengthSquared() > 1.0E-4F) {
			right.normalize();
			// It is bent upwards, whichever side it comes from.
			this.isMirrored = right.y < 0.0F;
			extractRotatedQuad(state, camera, new Quaternionf().setFromNormalized(new Matrix3f(right, this.up, right.cross(this.up, new Vector3f()))), partialTick);
		}
	}

	@Override
	protected float getU0() {
		return this.isMirrored ? super.getU1() : super.getU0();
	}

	@Override
	protected float getU1() {
		return this.isMirrored ? super.getU0() : super.getU1();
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
