package qualityoflife.client.lightning;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import qualityoflife.client.katana.DashKey;
import qualityoflife.client.katana.GuardKey;
import qualityoflife.lightning.BoltRequest;
import qualityoflife.lightning.CoilRequest;
import qualityoflife.lightning.GroundSlam;
import qualityoflife.lightning.HammerBolt;
import qualityoflife.lightning.LeapRequest;
import qualityoflife.lightning.ShockEffect;
import qualityoflife.lightning.SlamRequest;
import qualityoflife.lightning.TeslaCoilBlock;
import qualityoflife.lightning.ThorsHammerItem;

/**
 * The key for everything that a charged hammer can do. A tap slams the ground, and a second tap right after it turns that into a
 * leap into the air. Held down it gathers lightning for a bolt, and let go it shoots, like a bow. With an empty hammer it takes the charge of the tesla coil that the player looks at. It is
 * the same key as the one for the chat, which only opens if none of this is possible.
 */
public final class HammerKey {
	static final KeyMapping KEY = new KeyMapping("key.quality_of_life.ground_slam", InputConstants.Type.KEYBOARD, InputConstants.KEY_T, KeyMapping.Category.GAMEPLAY);

	/** Whoever holds it down for this many ticks wants a bolt, and no ground slam. Together with the time that the hammer needs, that is two seconds. */
	public static final int HOLD_TICKS = 8;

	/** Whoever presses it again within this many ticks after a tap wants to leap. By then the hammer is only on its way up. */
	private static final int SECOND_TAP = GroundSlam.WINDUP - 2;

	/** Right after the last charge was used the chat would be in the way of someone who pressed the key once more. In ticks. */
	private static final int PAUSE = 35;
	/** If the hammer has not begun to gather lightning after this many ticks, the server is asked again. */
	private static final int PATIENCE = 20;

	private enum Use {
		/** It is up, or the game uses it for something else. */
		NONE,
		/** It is down, and the hammer has not begun to gather lightning: it still may be a tap, or the hammer rests. */
		PRESSED,
		/** The server was asked to begin with a bolt. */
		BOLT,
		/** It is still down, but nothing happens any more until it is let go. */
		DONE
	}

	private static Use use = Use.NONE;
	/** How often it clicked since the last tick only because it is held down. */
	private static int repeats;
	/** For how many ticks it is down. */
	private static int held;
	/** Whether the hammer has begun to gather lightning. If it is interrupted, it doesn't begin again by itself. */
	private static boolean begun;
	/** For how many ticks the server has not answered. */
	private static int waiting;
	/** For how many more ticks another tap is the second one. */
	private static int secondTap;
	/** Whether the server is asked for a leap at the end of this tick. */
	private static boolean leaps;
	/** How much longer the chat stays closed. */
	private static int pause;
	/** The tesla coil whose charge the hammer gets at the end of this tick, or null. */
	private static @Nullable BlockPos coil;

	private HammerKey() {
	}

	public static void initialize() {
		KeyMappingHelper.registerKeyMapping(KEY);
		// The game looks at its own keys later in the same tick.
		ClientTickEvents.START_CLIENT_TICK.register(HammerKey::press);
		// By then the server knows where the player looks now.
		ClientTickEvents.END_CLIENT_TICK.register(HammerKey::hold);
		BoltAim.initialize();
	}

	/** Called when the keyboard repeats a key that is held down. */
	public static void repeat(KeyEvent event) {
		if (KEY.matches(event)) {
			repeats++;
		}
	}

	private static void press(Minecraft client) {
		int clicks = drain(KEY);
		int taps = clicks - repeats;
		repeats = 0;
		LocalPlayer player = client.player;

		if (player != null && HammerBolt.isAboutToShoot(player)) {
			pause = PAUSE;
		} else if (pause > 0) {
			pause--;
		}

		if (clicks == 0 || player == null || player.isSpectator()) {
			return;
		}

		// A key that is held down clicks again and again.
		if (use == Use.NONE) {
			switchSlot(client, player);
			use = DashKey.press(player, taps) || GuardKey.press(player, taps) ? Use.DONE : findUse(client, player);
			held = 0;

			// Both taps can come within the same tick.
			if (use == Use.PRESSED && (secondTap > 0 || taps > 1 && !ThorsHammerItem.rests(player))) {
				leap();
			}

			secondTap = 0;
		} else if (use == Use.PRESSED && taps > 0 && held < HOLD_TICKS && !ThorsHammerItem.rests(player)) {
			// They let go of it and pressed it again between two ticks.
			leap();
		}

		if (use != Use.NONE && isChatKey(client)) {
			drain(client.options.keyChat);
		}
	}

	private static void leap() {
		if (ClientPlayNetworking.canSend(LeapRequest.TYPE)) {
			use = Use.DONE;
			leaps = true;
			pause = PAUSE;
			secondTap = 0;
		}
	}

	/** Whoever takes a hammer in their hand and uses it in the same tick wants to use that one. The game would open the chat first, and forget about the slot. */
	private static void switchSlot(Minecraft client, LocalPlayer player) {
		// In creative mode these make the numbers mean something else.
		if (client.options.keySaveHotbarActivator.isDown() || client.options.keyLoadHotbarActivator.isDown()) {
			return;
		}

		for (int slot = 0; slot < client.options.keyHotbarSlots.length; slot++) {
			if (drain(client.options.keyHotbarSlots[slot]) > 0) {
				player.getInventory().setSelectedSlot(slot);
			}
		}
	}

	private static boolean isChatKey(Minecraft client) {
		return KeyMappingHelper.getBoundKeyOf(KEY).equals(KeyMappingHelper.getBoundKeyOf(client.options.keyChat));
	}

	private static Use findUse(Minecraft client, LocalPlayer player) {
		InteractionHand hand = ThorsHammerItem.findHammer(player);

		if (hand == null) {
			return Use.NONE;
		}

		if (isCharged(player, hand)) {
			return Use.PRESSED;
		}

		// A server with an older version doesn't know about this. There it is the key for the chat, as it always was.
		coil = ClientPlayNetworking.canSend(CoilRequest.TYPE) ? findCoil(client) : null;

		if (coil != null) {
			return Use.DONE;
		}

		return pause > 0 ? Use.DONE : Use.NONE;
	}

	private static void hold(Minecraft client) {
		LocalPlayer player = client.player;

		if (player == null) {
			use = Use.NONE;
			pause = 0;
			secondTap = 0;
			leaps = false;
			coil = null;
			BoltAim.forget();
			return;
		}

		// Not earlier, or the server would not know yet that the hammer is in the hand now.
		if (coil != null) {
			ClientPlayNetworking.send(new CoilRequest(coil));
			coil = null;
		}

		if (leaps) {
			ClientPlayNetworking.send(new LeapRequest());
			leaps = false;
		} else if (secondTap > 0) {
			secondTap--;
		}

		boolean charging = player.hasAttached(HammerBolt.CHARGING);

		if (use == Use.BOLT && charging) {
			begun = true;
			BoltAim.gather(player);
		} else {
			// Not yet, or not any more: they were stunned, or the hammer is in the air now.
			BoltAim.end(player);
		}

		if (client.gui.screen() != null) {
			// An open menu lets go of all keys too, but nobody wants to slam the ground or to shoot then, nor when it is closed again.
			if (use == Use.BOLT) {
				send(BoltRequest.Action.STOP);
				BoltAim.end(player);
			}

			use = use == Use.NONE ? Use.NONE : Use.DONE;
		} else if (!KEY.isDown()) {
			letGo(player);
			use = Use.NONE;
		} else if (use == Use.PRESSED && ++held >= HOLD_TICKS) {
			tryToBegin(player, charging);
		} else if (use == Use.BOLT && !begun && ++waiting >= PATIENCE) {
			// The server knew something that the client didn't, for example that the hammer still rests. It ignores this if it only is slow.
			send(BoltRequest.Action.CHARGE);
			waiting = 0;
		}
	}

	private static void letGo(LocalPlayer player) {
		if (use == Use.BOLT) {
			boolean ready = BoltAim.isReady();
			send(ready ? BoltRequest.Action.SHOOT : BoltRequest.Action.STOP);
			BoltAim.end(player);
			pause = ready ? PAUSE : pause;
		} else if (use == Use.PRESSED && held < HOLD_TICKS && isCharged(player, ThorsHammerItem.findHammer(player))
				&& !ThorsHammerItem.rests(player) && ClientPlayNetworking.canSend(SlamRequest.TYPE)) {
			ClientPlayNetworking.send(new SlamRequest());
			pause = PAUSE;
			secondTap = SECOND_TAP;
		}
	}

	/** Begins with a bolt, or waits until the hammer has rested. */
	private static void tryToBegin(LocalPlayer player, boolean charging) {
		if (!isCharged(player, ThorsHammerItem.findHammer(player))) {
			// The hammer is not in the hand any more, or the last ground slam took the last charge.
			use = Use.DONE;
		} else if (!charging && !ThorsHammerItem.rests(player) && !ShockEffect.isShocked(player)) {
			send(BoltRequest.Action.CHARGE);
			use = Use.BOLT;
			begun = false;
			waiting = 0;
		}
	}

	private static void send(BoltRequest.Action action) {
		if (ClientPlayNetworking.canSend(BoltRequest.TYPE)) {
			ClientPlayNetworking.send(new BoltRequest(action));
		}
	}

	private static boolean isCharged(LocalPlayer player, @Nullable InteractionHand hand) {
		return hand != null && ThorsHammerItem.slamsIn(player.getItemInHand(hand)) > 0;
	}

	/** The tesla coil that the player looks at from close by, or null. */
	private static @Nullable BlockPos findCoil(Minecraft client) {
		return client.level != null && client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
				&& client.level.getBlockState(hit.getBlockPos()).getBlock() instanceof TeslaCoilBlock ? hit.getBlockPos() : null;
	}

	/** Forgets all clicks of a key. Returns how many there were. */
	private static int drain(KeyMapping key) {
		int clicks = 0;

		while (key.consumeClick()) {
			clicks++;
		}

		return clicks;
	}
}
