package qualityoflife.client.coffee;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Scoop;

/** The water and sand that run out of a pan, the rings on the water, and the sounds of it, for one tick of someone who pans. */
final class PanSpray {
	private static final int SPLASH_TICKS = 5;
	private static final int SPLASH_DROPS = 26;
	/** When the pan touches the water again on its way up, and when the last of the water runs off it. */
	private static final int UP_TICKS = 9;
	private static final int OFF_TICKS = 14;
	private static final int ROUND_TICKS = 8;
	/** From here on sand falls through the net too. */
	private static final int SAND_TICKS = 15;
	private static final double SIGHT = 32.0;
	/** The hand of the player is always drawn as if this was how wide they see. */
	private static final float HAND_FOV = 70.0F;
	/** If the water is this many times further away than the pan, they look at something else. */
	private static final double REACH = 6.0;
	private static final double GRAVITY = 0.04;

	private final Minecraft client;
	private final ClientLevel level;
	private final RandomSource random;
	private final Player player;
	private final PanPose.Held held;
	private final Camera camera;
	/** Whoever pans sees the pan close to their eyes, and everything else belongs there too. */
	private final boolean own;
	/** Where the pan goes into the water, and how large a pixel of it looks there. */
	private Vec3 water;
	private double pixelOnWater;

	private PanSpray(Minecraft client, Player player, Vec3 water) {
		this.client = client;
		this.level = client.level;
		this.random = this.level.getRandom();
		this.player = player;
		this.held = PanPose.held(player, player.getMainArm(), 0.0F);
		this.camera = client.gameRenderer.mainCamera();
		this.own = client.getCameraEntity() == player && client.options.getCameraType().isFirstPerson();
		this.water = water;
		this.pixelOnWater = this.own ? 2.0 * PanPose.NEAR_PIXEL : PanPose.farPixel(player);

		if (!this.own) {
			Vec3 pan = onPan(0.0F, 0.0F, 0.0F);
			this.water = new Vec3(pan.x, water.y, pan.z);
			return;
		}

		// The real water is behind the one that the pan seems to go into.
		Vec3 eyes = this.camera.position();
		Vec3 way = fromCamera(PanPose.inView(this.held).transformPosition(new Vector3f(0.0F, PanMotion.WATER, -3.0F))).subtract(eyes);
		double further = way.y < 0.0 ? (water.y - eyes.y) / way.y : 0.0;
		Vec3 behind = eyes.add(way.scale(further));

		if (further > 0.0 && further < REACH && this.level.getFluidState(BlockPos.containing(behind.x, water.y - 0.05, behind.z)).is(FluidTags.WATER)) {
			this.water = behind;
			this.pixelOnWater = further * PanPose.NEAR_PIXEL;
		}
	}

	private static boolean isNear(Minecraft client, Player player) {
		return client.gameRenderer.mainCamera().position().closerThan(player.position(), SIGHT);
	}

	static void spray(Minecraft client, Player player, Scoop scoop, int ticks) {
		if (!isNear(client, player)) {
			return;
		}

		PanSpray spray = new PanSpray(client, player, scoop.water());

		if (ticks == SPLASH_TICKS) {
			spray.splash();
		} else if (ticks == UP_TICKS) {
			spray.ring(3.0F);
		} else if (ticks == OFF_TICKS) {
			spray.ring(5.0F);
		}

		if (ticks >= UP_TICKS && ticks < Scoop.FIND_TICKS) {
			spray.drip(ticks < SAND_TICKS ? 7 : 5, ticks < SAND_TICKS ? 0.0F : 0.45F);
		}

		if (ticks > Scoop.LIFT_TICKS && ticks < Scoop.FIND_TICKS && ticks % ROUND_TICKS == 1) {
			// There is less and less gravel in it.
			spray.play(SoundEvents.PLAYER_SWIM, 0.15F, 1.3F);
			spray.play(ticks < (Scoop.LIFT_TICKS + Scoop.FIND_TICKS) / 2 ? SoundEvents.BRUSH_GRAVEL : SoundEvents.BRUSH_SAND, 0.6F, 1.0F);
		}
	}

	/** What is left in the pan falls out when someone lets go. */
	static void spill(Minecraft client, Player player, Scoop scoop) {
		if (isNear(client, player)) {
			new PanSpray(client, player, scoop.water()).drip(16, 0.7F);
		}
	}

	private void splash() {
		play(SoundEvents.BUCKET_FILL, 0.5F, 1.2F);
		play(SoundEvents.PLAYER_SPLASH, 0.12F, 1.5F);
		ring(4.0F);

		for (int i = 0; i < SPLASH_DROPS; i++) {
			float angle = this.random.nextFloat() * Mth.TWO_PI;
			Vec3 way = new Vec3(Mth.cos(angle), 0.0, Mth.sin(angle)).scale(this.pixelOnWater);
			double up = Math.sqrt(2.0 * GRAVITY * this.pixelOnWater * Mth.nextDouble(this.random, 3.0, 8.0));
			add(Coffee.PAN_DROP, this.water.add(way.scale(Mth.nextDouble(this.random, 6.0, 9.0))).add(0.0, 0.01, 0.0), way.scale(Mth.nextDouble(this.random, 0.3, 0.9)).add(0.0, up, 0.0),
					(float) (this.pixelOnWater / PanPose.NEAR_PIXEL));
		}
	}

	/** Water and sand fall through the net and run over the edge. */
	private void drip(int drops, float sand) {
		Vec3 middle = onPan(0.0F, 0.0F, 0.0F);

		for (int i = 0; i < drops; i++) {
			boolean edge = this.random.nextInt(5) < 2;
			float along = Mth.randomBetween(this.random, -7.0F, 7.0F);
			float side = edge ? Math.copySign(7.5F, this.random.nextFloat() - 0.5F) : Mth.randomBetween(this.random, -6.0F, 6.0F);
			boolean across = this.random.nextBoolean();
			Vec3 from = onPan(across ? along : side, edge ? 1.0F : -2.0F, across ? side : along);
			Vec3 out = from.subtract(middle).multiply(1.0, 0.0, 1.0).scale(edge ? 0.06 + this.random.nextDouble() * 0.06 : 0.02);
			add(this.random.nextFloat() < sand ? Coffee.PAN_GRAIN : Coffee.PAN_DROP, from, new Vec3(out.x, edge ? 0.02 : -0.03, out.z), 1.0F);
		}
	}

	private void ring(float radius) {
		if (this.client.options.particles().get() != ParticleStatus.MINIMAL) {
			this.level.addParticle(Coffee.PAN_RIPPLE, this.water.x, this.water.y + 0.02, this.water.z, this.pixelOnWater, radius, 0.0);
		}
	}

	private void add(SimpleParticleType type, Vec3 from, Vec3 speed, float scale) {
		ParticleStatus status = this.client.options.particles().get();

		if (status == ParticleStatus.MINIMAL || status == ParticleStatus.DECREASED && this.random.nextBoolean()) {
			return;
		}

		Particle particle = this.client.particleEngine.createParticle(type, from.x, from.y, from.z, speed.x, speed.y, speed.z);

		if (particle != null) {
			particle.scale(scale);
		}
	}

	private void play(SoundEvent sound, float volume, float pitch) {
		Vec3 at = this.own ? this.player.getEyePosition() : onPan(0.0F, 0.0F, 0.0F);
		this.level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch * (0.9F + this.random.nextFloat() * 0.2F), false);
	}

	/** Where a point of the pan is in the world. It is given in pixels of its model. */
	private Vec3 onPan(float x, float y, float z) {
		if (this.own) {
			return fromCamera(PanPose.inView(this.held).mul(PanPose.inFrame(this.held)).transformPosition(new Vector3f(x, y, z)));
		}

		return PanPose.inHands(this.player, this.held).add(new Vec3(x, y, z).scale(PanPose.farPixel(this.player)).yRot(-this.player.getYHeadRot() * Mth.DEG_TO_RAD));
	}

	/** From where the hand is drawn to where it is in the world. */
	private Vec3 fromCamera(Vector3f point) {
		float wider = (float) (Math.tan(Math.toRadians(this.camera.getFov() / 2.0F)) / Math.tan(Math.toRadians(HAND_FOV / 2.0F)));
		return this.camera.position().add(new Vec3(point.mul(wider, wider, 1.0F).rotate(this.camera.rotation())));
	}
}
