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
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import qualityoflife.katana.Dash;

/** The traces of two blades that cut at once, in the shape of an X. It shows its face to whoever looks at it, in front of who was cut. */
public class DashCutParticle extends SingleQuadParticle {
	private static final int LIFETIME = 3;
	/** How far each of them is from upright. */
	private static final float SLANT = 35.0F * Mth.DEG_TO_RAD;
	/** Half as long as a cut is from a few blocks away. Near the eyes it is smaller, or nobody would see the way. */
	private static final float SIZE = 1.1F;
	private static final float SMALLEST = 0.45F;
	private static final float PER_BLOCK = 0.5F;
	/** In blocks. Nearer than that one sees nothing of it, and it fades on the way. */
	private static final float GONE = 0.7F;
	private static final float FADES = 0.6F;
	/** How far in front of somebody it is. */
	private static final double IN_FRONT = 0.3;

	private final SpriteSet sprites;
	/** How wide the one is who was cut. */
	private final double width;
	/** In how many ticks it appears. */
	private int delay;
	private boolean isMirrored;

	private DashCutParticle(ClientLevel level, double x, double y, double z, double width, int delay, SpriteSet sprites) {
		super(level, x, y, z, sprites.first());
		this.sprites = sprites;
		this.width = width;
		this.delay = delay;
		this.lifetime = LIFETIME;
		setSpriteFromAge(sprites);
	}

	public static void initialize() {
		ParticleProviderRegistry.getInstance().register(Dash.CROSS, DashCutParticle::provider);
	}

	private static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
		return (type, level, x, y, z, width, delay, unused, random) -> new DashCutParticle(level, x, y, z, width, (int) Math.round(delay), sprites);
	}

	@Override
	public void tick() {
		if (this.delay > 0) {
			this.delay--;
		} else if (this.age++ >= this.lifetime) {
			remove();
		} else {
			setSpriteFromAge(this.sprites);
		}
	}

	@Override
	public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {
		if (this.delay > 0) {
			return;
		}

		Vec3 way = new Vec3(this.x, this.y, this.z).subtract(camera.position());
		double distance = way.length();
		Vec3 place = way.scale(Math.max(distance - 0.5 * this.width - IN_FRONT, 0.5 * distance) / distance);
		setAlpha(Mth.clamp(((float) distance - GONE) / FADES, 0.0F, 1.0F));
		this.quadSize = Mth.clamp(PER_BLOCK * (float) distance, SMALLEST, SIZE);

		for (int side = -1; side <= 1; side += 2) {
			this.isMirrored = side < 0;
			extractRotatedQuad(state, new Quaternionf(camera.rotation()).rotateZ(side * SLANT), (float) place.x, (float) place.y, (float) place.z, partialTick);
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
