package qualityoflife.client.katana;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.katana.Dash;
import qualityoflife.katana.DashMessage;
import qualityoflife.katana.DashOver;
import qualityoflife.katana.DashWay;
import qualityoflife.katana.Guard;

/** Lets the player dash with two katanas as soon as the key goes down, and tells the server about it. */
public final class DashKey {
	/**
	 * How far ahead somebody is when the player sees the cuts, in blocks. A moment later they are past them. From outside it looks as if
	 * the blades didn't reach that far.
	 */
	private static final double AHEAD = 1.6;
	private static final double AHEAD_FROM_OUTSIDE = 0.3;

	/** What the server hears at the end of this tick, or null. */
	private static @Nullable DashMessage says;
	/** The number of the last dash. */
	private static int dashes;

	private DashKey() {
	}

	public static void initialize() {
		// By then the server knows what is in the hands.
		ClientTickEvents.END_CLIENT_TICK.register(DashKey::tick);
		ClientPlayNetworking.registerGlobalReceiver(DashOver.TYPE, (over, context) -> {
			if (over.number() == dashes) {
				context.player().removeAttached(Dash.WAY);
			}
		});
		ClientPreAttackCallback.EVENT.register((client, player, clicks) -> Dash.isOn(player));
	}

	/**
	 * Called when the key clicks, before it does anything else.
	 *
	 * @param taps how often it went down, without the clicks of a key that is held down
	 * @return whether it is for the katanas. Then the chat stays closed, also if they can't dash right now.
	 */
	public static boolean press(LocalPlayer player, int taps) {
		if (Dash.isOn(player)) {
			return true;
		}

		// A server with an older version doesn't know about this.
		if (!Dash.holdsIt(player) || !ClientPlayNetworking.canSend(DashMessage.TYPE)) {
			return false;
		}

		if (taps > 0) {
			boolean starts = Dash.canMove(player) && !player.hasAttached(Dash.IN_THE_AIR) && !player.hasAttached(Dash.RESTING)
					&& !player.getCooldowns().isOnCooldown(player.getMainHandItem()) && !Guard.isTooHungry(player);
			says = starts ? new DashMessage(DashMessage.Kind.CROSSES, ++dashes, 0.0F) : new DashMessage(DashMessage.Kind.ASKS);

			if (starts) {
				player.setAttached(Dash.WAY, new DashWay());
				player.setAttached(Dash.IN_THE_AIR, true);
				// The server says so too, but until then they could do it again.
				player.getCooldowns().addCooldown(player.getMainHandItem(), DashWay.TICKS + Dash.REST);
				player.level().playLocalSound(player, Dash.CROSS_SOUND, SoundSource.PLAYERS, 1.0F, 1.0F);
			}
		}

		return true;
	}

	/**
	 * Called instead of everything else that moves the player.
	 *
	 * @return false as long as the blades only cross
	 */
	public static boolean rush(LocalPlayer player, DashWay way) {
		if (!way.isRushing()) {
			if (!way.cross()) {
				return false;
			}

			way.start(player, player.getYRot());
			ClientPlayNetworking.send(new DashMessage(DashMessage.Kind.RUSHES, 0, player.getYRot()));
			player.level().playLocalSound(player, Dash.RUSH_SOUND, SoundSource.PLAYERS, 1.0F, 1.0F);
		}

		Vec3 before = player.position();
		way.move(player);
		player.setDeltaMovement(way.speed(player));
		showCuts(player, way, before);
		return true;
	}

	private static void showCuts(LocalPlayer player, DashWay way, Vec3 before) {
		double ahead = Minecraft.getInstance().options.getCameraType().isFirstPerson() ? AHEAD : AHEAD_FROM_OUTSIDE;

		for (Entity enemy : Dash.findPassed(player, before, player.position().add(way.ahead(ahead)))) {
			if (way.cut.size() < Dash.MOST_VICTIMS && way.cut.add(enemy)) {
				Vec3 chest = Dash.chestOf(enemy);
				player.level().addParticle(Dash.CROSS, chest.x, chest.y, chest.z, enemy.getBbWidth(), 0.0, 0.0);

				for (float pitch : Dash.CUT_PITCHES) {
					player.level().playLocalSound(enemy, Dash.CUT_SOUND, SoundSource.PLAYERS, 1.0F, pitch);
				}
			}
		}
	}

	private static void tick(Minecraft client) {
		LocalPlayer player = client.player;

		if (player == null) {
			says = null;
			return;
		}

		if (says != null) {
			ClientPlayNetworking.send(says);
			says = null;
		}

		DashWay way = player.getAttached(Dash.WAY);

		if (way != null && (way.isOver() || !player.isAlive() || player.isPassenger())) {
			player.removeAttached(Dash.WAY);
			ClientPlayNetworking.send(new DashMessage(DashMessage.Kind.ARRIVES));
		}

		Dash.land(player);
	}
}
