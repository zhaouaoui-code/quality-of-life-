package qualityoflife.client.coffee;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
	/** Of particles. */
	private static final double GRAVITY = 0.04;

	private final Minecraft client;
	private final ClientLevel level;
	private final RandomSource random;
	private final Player player;
	private final PanPose.Held held;
	/** Whoever pans sees the pan right in front of them, where there is no world. Everything else is measured in its pixels then. */
	private final boolean own;
	/** How large a pixel of the pan is. */
	private final double pixel;
	/** Where the pan goes into the water. */
	private final Vec3 water;

	private PanSpray(Minecraft client, Player player, Vec3 water) {
		this.client = client;
		this.level = client.level;
		this.random = this.level.getRandom();
		this.player = player;
		this.held = PanPose.held(player, player.getMainArm(), 0.0F);
		this.own = client.getCameraEntity() == player && client.options.getCameraType().isFirstPerson();
		this.pixel = this.own ? 1.0 : PanPose.farPixel(player);
		Vec3 pan = onPan(0.0F, 0.0F, 0.0F);
		this.water = this.own ? new Vec3(0.0, PanMotion.WATER, PanMotion.DIP_Z) : new Vec3(pan.x, water.y, pan.z);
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

		double gravity = this.own ? PanDrops.GRAVITY : GRAVITY;

		for (int i = 0; i < SPLASH_DROPS; i++) {
			float angle = this.random.nextFloat() * Mth.TWO_PI;
			Vec3 way = new Vec3(Mth.cos(angle), 0.0, Mth.sin(angle)).scale(this.pixel);
			double up = Math.sqrt(2.0 * gravity * this.pixel * Mth.nextDouble(this.random, 3.0, 8.0));
			add(false, this.water.add(way.scale(Mth.nextDouble(this.random, 6.0, 9.0))).add(0.0, 0.3 * this.pixel, 0.0), way.scale(Mth.nextDouble(this.random, 0.3, 0.9)).add(0.0, up, 0.0));
		}
	}

	/** Water and sand fall through the net and run over the edge. */
	private void drip(int drops, float sand) {
		Vec3 middle = onPan(0.0F, 0.0F, 0.0F);

		for (int i = 0; i < drops; i++) {
			boolean edge = this.random.nextInt(5) < 2;
			float along = Mth.randomBetween(this.random, -7.0F, 7.0F);
			float side = edge ? Math.copySign(8.5F, this.random.nextFloat() - 0.5F) : Mth.randomBetween(this.random, -6.0F, 6.0F);
			boolean across = this.random.nextBoolean();
			Vec3 from = onPan(across ? along : side, edge ? 1.0F : -2.0F, across ? side : along);
			Vec3 out = from.subtract(middle).multiply(1.0, 0.0, 1.0).scale(edge ? 0.06 + this.random.nextDouble() * 0.06 : 0.02);
			add(this.random.nextFloat() < sand, from, new Vec3(out.x, (edge ? 0.6 : -0.9) * this.pixel, out.z));
		}
	}

	private void ring(float radius) {
		if (!this.own) {
			this.level.addParticle(Coffee.PAN_RIPPLE, this.water.x, this.water.y + 0.02, this.water.z, this.pixel, radius, 0.0);
		} else if (this.client.options.particles().get() != ParticleStatus.MINIMAL) {
			this.held.drops().ring(radius);
		}
	}

	private void add(boolean sand, Vec3 from, Vec3 speed) {
		if (!this.own) {
			this.level.addParticle(sand ? Coffee.PAN_GRAIN : Coffee.PAN_DROP, from.x, from.y, from.z, speed.x, speed.y, speed.z);
			return;
		}

		ParticleStatus status = this.client.options.particles().get();

		if (status == ParticleStatus.ALL || status == ParticleStatus.DECREASED && this.random.nextBoolean()) {
			int[] colors = sand ? PanDropParticle.SAND : PanDropParticle.WATER;
			this.held.drops().add(from, speed, colors[this.random.nextInt(colors.length)], Mth.randomBetween(this.random, 0.25F, 0.42F));
		}
	}

	private void play(SoundEvent sound, float volume, float pitch) {
		Vec3 at = this.own ? this.player.getEyePosition() : onPan(0.0F, 0.0F, 0.0F);
		this.level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch * (0.9F + this.random.nextFloat() * 0.2F), false);
	}

	/** Where a point of the pan is. It is given in pixels of its model. */
	private Vec3 onPan(float x, float y, float z) {
		if (this.own) {
			return new Vec3(PanPose.inFrame(this.held).transformPosition(new Vector3f(x, y, z)));
		}

		return PanPose.inHands(this.player, this.held).add(new Vec3(x, y, z).scale(this.pixel).yRot(-this.player.getYHeadRot() * Mth.DEG_TO_RAD));
	}
}
