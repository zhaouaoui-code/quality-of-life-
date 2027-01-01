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
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import qualityoflife.katana.Slashes;

/** The way of a katana around somebody, from one side to the other. Unlike the sweep of the game it lies in the world. */
public class SwingParticle extends SingleQuadParticle {
	/** In blocks, from the fighter to the edge of the picture. */
	private static final float SIZE = 2.7F;
	private static final int LIFETIME = 6;
	/** A little down in front, or the fighter would hardly see it from above. */
	private static final float PITCH = 8.0F * Mth.DEG_TO_RAD;

	private final SpriteSet sprites;
	private final boolean isFromTheRight;
	private final Quaternionf above;
	private final Quaternionf below;
	/** From below, left and right of the picture are exchanged. */
	private boolean isSeenFromBelow;

	private SwingParticle(ClientLevel level, double x, double y, double z, Vector3f look, SpriteSet sprites, boolean isFromTheRight) {
		super(level, x, y, z, sprites.first());
		this.sprites = sprites;
		this.isFromTheRight = isFromTheRight;
		this.quadSize = SIZE;
		this.lifetime = LIFETIME;
		Vector3f right = new Vector3f(-look.z, 0.0F, look.x).normalize();
		// The picture shows the fighter in the middle, and ahead is up.
		this.above = new Quaternionf().setFromNormalized(new Matrix3f(right, look, right.cross(look, new Vector3f()))).rotateX(-PITCH);
		this.below = new Quaternionf(this.above).rotateY(Mth.PI);
		setSpriteFromAge(sprites);
	}

	static void initialize() {
		ParticleProviderRegistry.getInstance().register(Slashes.SWING_FROM_THE_RIGHT, sprites -> provider(sprites, true));
		ParticleProviderRegistry.getInstance().register(Slashes.SWING_FROM_THE_LEFT, sprites -> provider(sprites, false));
	}

	private static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites, boolean isFromTheRight) {
		return (type, level, x, y, z, xLook, yLook, zLook, random) -> new SwingParticle(level, x, y, z, new Vector3f((float) xLook, (float) yLook, (float) zLook).normalize(), sprites, isFromTheRight);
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
		this.isSeenFromBelow = false;
		extractRotatedQuad(state, camera, this.above, partialTick);
		this.isSeenFromBelow = true;
		extractRotatedQuad(state, camera, this.below, partialTick);
	}

	@Override
	protected float getU0() {
		return this.isFromTheRight != this.isSeenFromBelow ? super.getU0() : super.getU1();
	}

	@Override
	protected float getU1() {
		return this.isFromTheRight != this.isSeenFromBelow ? super.getU1() : super.getU0();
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
