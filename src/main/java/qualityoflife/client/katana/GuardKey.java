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
 * With a Slash Katana in each hand, the key of the hammer crosses them. The arms come up at once, without waiting for the server,
 * which says no only if it knows something that the client doesn't. With one of each the arms stay down, and the server says why.
 * Right after a swap of the hands it may know better what they hold, and then they block or dash as soon as it has answered.
 */
public final class GuardKey {
	/** If the server hasn't said anything for so many ticks, it never will. */
	private static final int PATIENCE = Guard.TICKS;
	/** What is in the hands comes together with the answer of the server, but it can be a little later. In ticks. */
	private static final int LATE = 5;
	/** If the hands haven't been swapped after so many ticks, they never will. */
	private static final int SWAP = 20;

	/** Whether the server is asked at the end of this tick. */
	private static boolean asks;
	/** For how many ticks the server has not answered. */
	private static int waiting;
	/** For how many more ticks they dash as soon as they hold two Dash Katanas. */
	private static int dashes;
	/** For how many more ticks a katana can be on its way into the other hand, and the slot that it comes from. Only the server swaps the hands. */
	private static int swapping;
	private static int slot;

	private GuardKey() {
	}

	public static void initialize() {
		// By then the server knows what is in the hands.
		ClientTickEvents.END_CLIENT_TICK.register(GuardKey::tick);
		ClientPlayNetworking.registerGlobalReceiver(GuardOver.TYPE, (over, context) -> {
			context.player().removeAttached(Guard.EXPECTED);
			dashes = over.dashes() ? LATE : dashes;
		});
		// This also stops a hand that is already digging.
		ClientPreAttackCallback.EVENT.register((client, player, clicks) -> Guard.isOn(player));
	}

	/** Called when the server is asked to swap the hands. */
	public static void swapHands(LocalPlayer player) {
		swapping = player.getMainHandItem().is(Katanas.KATANAS) ? SWAP : 0;
		slot = player.getInventory().getSelectedSlot();
	}

	/** Whether a katana is on its way into the other hand, and they have taken another one in this hand. In its old slot one still sees it, but it isn't there any more. */
	private static boolean getsTwo(LocalPlayer player) {
		return swapping > 0 && player.getInventory().getSelectedSlot() != slot && player.getMainHandItem().is(Katanas.KATANAS);
	}

	/**
	 * Called when the key clicks, before it does anything else.
	 *
	 * @param taps how often it went down, without the clicks of a key that is held down
	 * @return whether it is for the katanas. Then the chat stays closed, also if they can't be crossed right now.
	 */
	public static boolean press(LocalPlayer player, int taps) {
		boolean holdsIt = Guard.holdsIt(player);

		// A server with an older version doesn't know about this.
		if (!holdsIt && !TwoKatanas.holdsOneOfEach(player) && !getsTwo(player) || !ClientPlayNetworking.canSend(GuardRequest.TYPE)) {
			return false;
		}

		if (taps > 0 && !Guard.isOn(player) && !ShockEffect.isShocked(player)) {
			asks = true;

			if (holdsIt && !player.getCooldowns().isOnCooldown(player.getMainHandItem()) && !Guard.isTooHungry(player)) {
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
			dashes = 0;
			swapping = 0;
			return;
		}

		if (asks) {
			ClientPlayNetworking.send(new GuardRequest());
			asks = false;
		}

		if (swapping > 0) {
			swapping--;
		}

		if (dashes > 0) {
			dashes = DashKey.press(player, 1) ? 0 : dashes - 1;
		}

		if (player.hasAttached(Guard.EXPECTED) && (player.hasAttached(Guard.CROSSED) || !Guard.holdsIt(player) || ++waiting >= PATIENCE)) {
			player.removeAttached(Guard.EXPECTED);
		}
	}
}
