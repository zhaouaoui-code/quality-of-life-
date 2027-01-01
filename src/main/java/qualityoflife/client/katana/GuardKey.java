package qualityoflife.client.katana;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import qualityoflife.katana.Guard;
import qualityoflife.katana.GuardOver;
import qualityoflife.katana.GuardRequest;
import qualityoflife.katana.Katanas;
import qualityoflife.katana.TwoKatanas;
import qualityoflife.lightning.ShockEffect;

/**
 * With a katana in each hand, the key of the hammer crosses them. The arms come up at once, without waiting for the server, which
 * says no only if it knows something that the client doesn't.
 */
public final class GuardKey {
	/** If the server hasn't said anything for so many ticks, it never will. */
	private static final int PATIENCE = Guard.TICKS;

	/** Whether the server is asked at the end of this tick. */
	private static boolean asks;
	/** For how many ticks the server has not answered. */
	private static int waiting;

	private GuardKey() {
	}

	public static void initialize() {
		// By then the server knows what is in the hands.
		ClientTickEvents.END_CLIENT_TICK.register(GuardKey::tick);
		ClientPlayNetworking.registerGlobalReceiver(GuardOver.TYPE, (over, context) -> context.player().removeAttached(Guard.EXPECTED));
		// This also stops a hand that is already digging.
		ClientPreAttackCallback.EVENT.register((client, player, clicks) -> Guard.isOn(player));
	}

	/**
	 * Called when the key clicks, before it does anything else.
	 *
	 * @param taps how often it went down, without the clicks of a key that is held down
	 * @return whether it is for the katanas. Then the chat stays closed, also if they can't be crossed right now.
	 */
	public static boolean press(LocalPlayer player, int taps) {
		// A server with an older version doesn't know about this.
		if (!TwoKatanas.holdsTwo(player) || !player.getMainHandItem().is(Katanas.KATANA) || !ClientPlayNetworking.canSend(GuardRequest.TYPE)) {
			return false;
		}

		// Rowing keeps both hands busy, as with a shield.
		if (taps > 0 && !Guard.isOn(player) && !player.isHandsBusy() && !ShockEffect.isShocked(player)) {
			asks = true;

			if (!player.getCooldowns().isOnCooldown(player.getMainHandItem()) && !Guard.isTooHungry(player)) {
				player.setAttached(Guard.EXPECTED, true);
				player.setSprinting(false);
				waiting = 0;
			}
		}

		return true;
	}

	private static void tick(Minecraft client) {
		LocalPlayer player = client.player;

		if (player == null) {
			asks = false;
			return;
		}

		if (asks) {
			ClientPlayNetworking.send(new GuardRequest());
			asks = false;
		}

		if (player.hasAttached(Guard.EXPECTED) && (player.hasAttached(Guard.CROSSED) || !TwoKatanas.holdsTwo(player) || ++waiting >= PATIENCE)) {
			player.removeAttached(Guard.EXPECTED);
		}
	}
}
