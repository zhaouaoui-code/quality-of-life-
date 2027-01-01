package qualityoflife.client.katana;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import qualityoflife.katana.PurestIronBoots;
import qualityoflife.katana.WaterJumpRequest;
import qualityoflife.katana.WaterJumpSplash;
import qualityoflife.katana.WaterJumps;
import qualityoflife.katana.WaterJumpsBack;

/** Lifts the player off the water when they press the jump key with {@link PurestIronBoots} on, without waiting for the server. */
public final class WaterJumper {
	/** The speed that a jump adds where the player steers. For runners it is what a jump from the ground gives them. */
	private static final double PUSH = 0.1;
	private static final double RUNNING_PUSH = 0.2;
	/** Touching the water ends a sprint. Whoever was still running this many ticks ago goes on running. */
	private static final int RUNNING_TICKS = 10;

	/** How many jumps the server was told about since the player joined. */
	private static int asked;
	/** The number of the last one that they can do now. */
	private static int last = WaterJumps.MOST;
	/** For how many more ticks they count as running. */
	private static int running;

	private WaterJumper() {
	}

	public static void initialize() {
		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> {
			asked = 0;
			last = WaterJumps.MOST;
			running = 0;
		});
		ClientTickEvents.END_CLIENT_TICK.register(WaterJumper::tick);
		ParticleProviderRegistry.getInstance().register(WaterJumps.DROP, DropParticle::provider);
		ClientPlayNetworking.registerGlobalReceiver(WaterJumpsBack.TYPE, (back, context) -> last = Math.max(last, back.number() + WaterJumps.MOST));
		ClientPlayNetworking.registerGlobalReceiver(WaterJumpSplash.TYPE, (splash, context) -> show(context.player().level(), splash));
	}

	private static void tick(Minecraft client) {
		LocalPlayer player = client.player;

		if (player == null) {
			return;
		}

		if (player.onGround() || player.isPassenger()) {
			last = asked + WaterJumps.MOST;
		}

		if (player.isSprinting()) {
			running = RUNNING_TICKS;
		} else if (running > 0) {
			running--;
		}
	}

	/**
	 * Called when the jump key goes down.
	 *
	 * @param power the speed of a jump from the ground
	 * @return whether the player jumped off the water
	 */
	public static boolean tryToJump(LocalPlayer player, double power) {
		if (asked >= last || power <= 0.0 || !ClientPlayNetworking.canSend(WaterJumpRequest.TYPE)) {
			return false;
		}

		double surface = WaterJumps.findSurface(player, 0.0);

		if (Double.isNaN(surface)) {
			return false;
		}

		asked++;
		ClientPlayNetworking.send(new WaterJumpRequest(asked));
		show(player.level(), new WaterJumpSplash(player.position(), surface, asked == last));
		boolean runs = player.isSprinting() || running > 0 && player.input.hasForwardImpulse();
		double depth = Math.max(surface - player.getY(), 0.0);
		// They are longer in the air if they come from below, and should not get further than someone who presses the key in time.
		double push = runs ? Math.max(RUNNING_PUSH - 0.1 * depth, PUSH) : PUSH;
		Vec3 way = player.getDeltaMovement().add(steer(player).scale(push));
		player.setDeltaMovement(way.x, Math.max(way.y, speed(power, depth)), way.z);
		player.setSprinting(runs);
		player.resetFallDistance();
		return true;
	}

	/** Where the keys move the player. */
	private static Vec3 steer(LocalPlayer player) {
		Vec2 keys = player.input.getMoveVector();
		float turn = player.getYRot() * Mth.DEG_TO_RAD;
		double sin = Math.sin(turn);
		double cos = Math.cos(turn);
		return new Vec3(keys.x * cos - keys.y * sin, 0.0, keys.y * cos + keys.x * sin);
	}

	/** A jump begins at the surface of the water. From inside of it, it has to be faster to get as high. */
	private static double speed(double power, double depth) {
		double height = height(power) + depth;
		double speed = power;

		while (height(speed) < height) {
			speed += 0.01;
		}

		return speed;
	}

	/** How high someone gets who leaves the ground with this speed. */
	private static double height(double speed) {
		double height = 0.0;

		for (double rest = speed; rest > 0.0; rest = (rest - LocalPlayer.DEFAULT_BASE_GRAVITY) * 0.98) {
			height += rest;
		}

		return height;
	}

	/** A ring of drops jumps up from the water. If that is far below the player, a few fall off their feet as well. */
	private static void show(Level level, WaterJumpSplash splash) {
		RandomSource random = level.getRandom();
		Vec3 feet = splash.feet();
		double surface = splash.surface() + 0.05;

		for (int i = 0; i < 40; i++) {
			double turn = Mth.TWO_PI * i / 40.0;
			double x = Math.cos(turn);
			double z = Math.sin(turn);
			double speed = 0.08 + random.nextDouble() * 0.05;
			level.addParticle(WaterJumps.DROP, feet.x + x * 0.35, surface, feet.z + z * 0.35, x * speed, 0.16 + random.nextDouble() * 0.1, z * speed);
			// Without a speed upwards, these fly exactly where they are sent.
			level.addParticle(ParticleTypes.SPLASH, feet.x + x * 0.35, surface, feet.z + z * 0.35, x * 0.17, 0.0, z * 0.17);
		}

		if (feet.y > surface + 1.0) {
			for (int i = 0; i < 8; i++) {
				level.addParticle(ParticleTypes.FALLING_WATER, feet.x + (random.nextDouble() - 0.5) * 0.5, feet.y, feet.z + (random.nextDouble() - 0.5) * 0.5, 0.0, 0.0, 0.0);
			}
		}

		level.playLocalSound(feet.x, feet.y, feet.z, SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.5F, splash.isSecond() ? 1.5F : 1.2F, false);
	}
}
