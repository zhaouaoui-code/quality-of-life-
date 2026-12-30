package qualityoflife.client.lightning;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import qualityoflife.lightning.CoilRequest;
import qualityoflife.lightning.SlamRequest;
import qualityoflife.lightning.TeslaCoilBlock;
import qualityoflife.lightning.ThorsHammerItem;

/**
 * The key for a ground slam, which also charges an empty hammer at the tesla coil that the player looks at. It is the same
 * as the one for the chat, which only opens if neither is possible.
 */
public final class HammerKey {
	static final KeyMapping SLAM = new KeyMapping("key.quality_of_life.ground_slam", InputConstants.Type.KEYBOARD, InputConstants.KEY_T, KeyMapping.Category.GAMEPLAY);

	/** Right after the last slam the chat would be in the way of someone who pressed the key once more. In ticks. */
	private static final int PAUSE = 35;

	/** How much longer the chat stays closed. */
	private static int pause;
	/** Whether the key was not let go since it was used here. */
	private static boolean held;

	private HammerKey() {
	}

	public static void initialize() {
		KeyMappingHelper.registerKeyMapping(SLAM);
		// The game looks at its own keys later in the same tick.
		ClientTickEvents.START_CLIENT_TICK.register(HammerKey::slam);
	}

	private static void slam(Minecraft client) {
		boolean pressed = drain(SLAM);
		LocalPlayer player = client.player;

		if (pause > 0) {
			pause--;
		}

		if (!SLAM.isDown()) {
			held = false;
		}

		if (!pressed || player == null || player.isSpectator()) {
			return;
		}

		// A key that is held down clicks again and again.
		if (!held) {
			InteractionHand hand = ThorsHammerItem.findHammer(player);
			boolean charged = hand != null && ThorsHammerItem.slamsIn(player.getItemInHand(hand)) > 0;

			// A server with an older version doesn't know about this. There it is the key for the chat, as it always was.
			BlockPos coil = hand == null || charged || !ClientPlayNetworking.canSend(CoilRequest.TYPE) ? null : findCoil(client);

			if (hand == null || !charged && coil == null && pause == 0) {
				return;
			}

			if (coil != null) {
				ClientPlayNetworking.send(new CoilRequest(coil));
			}

			if (charged && !ThorsHammerItem.rests(player) && ClientPlayNetworking.canSend(SlamRequest.TYPE)) {
				ClientPlayNetworking.send(new SlamRequest());
				pause = PAUSE;
			}

			held = SLAM.isDown();
		}

		if (KeyMappingHelper.getBoundKeyOf(SLAM).equals(KeyMappingHelper.getBoundKeyOf(client.options.keyChat))) {
			drain(client.options.keyChat);
		}
	}

	/** The tesla coil that the player looks at from close by, or null. */
	private static @Nullable BlockPos findCoil(Minecraft client) {
		return client.level != null && client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
				&& client.level.getBlockState(hit.getBlockPos()).getBlock() instanceof TeslaCoilBlock ? hit.getBlockPos() : null;
	}

	/** Forgets all clicks of a key. Returns whether there were any. */
	private static boolean drain(KeyMapping key) {
		boolean clicked = false;

		while (key.consumeClick()) {
			clicked = true;
		}

		return clicked;
	}
}
