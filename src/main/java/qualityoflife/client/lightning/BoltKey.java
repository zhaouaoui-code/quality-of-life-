package qualityoflife.client.lightning;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

import qualityoflife.QualityOfLife;
import qualityoflife.lightning.BoltRequest;
import qualityoflife.lightning.HammerBolt;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.ShockEffect;
import qualityoflife.lightning.ThorsHammerItem;

/** The key for a bolt of lightning. Held down it gathers lightning in the hammer, and let go it shoots, like a bow. */
public final class BoltKey {
	static final KeyMapping BOLT = new KeyMapping("key.quality_of_life.hammer_bolt", InputConstants.Type.KEYBOARD, InputConstants.KEY_R, KeyMapping.Category.GAMEPLAY);

	/** How much closer everything looks when the hammer is ready. */
	private static final float ZOOM = 0.3F;
	// The bar below the crosshair.
	private static final int BAR_WIDTH = 24;
	private static final int BAR_HEIGHT = 2;
	private static final int BAR_Y = 16;
	private static final int BORDER = 0xA0000000;
	private static final int COLOR = 0xFF6FD0FF;
	private static final int READY_COLOR = 0xFFFFFFFF;

	/** If nothing has begun after this many ticks, the server is asked again. */
	private static final int PATIENCE = 20;

	/** Whether the server was asked for it since the key was pressed. */
	private static boolean held;
	/** Whether the hammer has begun to gather lightning since then. If it is interrupted, it doesn't begin again by itself. */
	private static boolean begun;
	/** For how many ticks the server has not answered. */
	private static int waiting;
	/** Whether the player was told to let go. */
	private static boolean told;
	/** For how many ticks the hammer has gathered lightning. The server only begins when it hears of it, so it is always ahead. */
	private static int ticks;

	private BoltKey() {
	}

	public static void initialize() {
		KeyMappingHelper.registerKeyMapping(BOLT);
		// By then the server knows where the player looks now.
		ClientTickEvents.END_CLIENT_TICK.register(BoltKey::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, QualityOfLife.id("hammer_bolt"), BoltKey::drawBar);
	}

	private static void tick(Minecraft client) {
		boolean pressed = false;

		while (BOLT.consumeClick()) {
			pressed = true;
		}

		LocalPlayer player = client.player;

		if (player == null) {
			held = false;
			told = false;
			ticks = 0;
			return;
		}

		boolean charging = player.hasAttached(HammerBolt.CHARGING);

		if (!charging) {
			// Not yet, or not any more: they were stunned, or the hammer is in the air now.
			ticks = 0;
		} else if (held) {
			begun = true;

			if (++ticks == HammerBolt.CHARGE_TICKS) {
				player.sendOverlayMessage(Component.translatable("block.quality_of_life.thors_hammer.ready", Component.keybind(BOLT.getName())));
				told = true;
			}
		}

		if (held) {
			// An open menu lets go of all keys too, but nobody wants to shoot then.
			boolean interrupted = client.gui.screen() != null;

			if (interrupted || !BOLT.isDown()) {
				send(!interrupted && ticks >= HammerBolt.CHARGE_TICKS ? BoltRequest.Action.SHOOT : BoltRequest.Action.STOP);
				held = false;
				ticks = 0;
			} else if (!begun && ++waiting >= PATIENCE) {
				// The server knew something that the client didn't, for example that the hammer still rests. It ignores this if it only is slow.
				send(BoltRequest.Action.CHARGE);
				waiting = 0;
			}
		} else if (BOLT.isDown() && !charging && client.gui.screen() == null && !player.isSpectator() && ClientPlayNetworking.canSend(BoltRequest.TYPE)) {
			begin(player, pressed);
		}

		if (told && ticks == 0) {
			player.sendOverlayMessage(Component.empty());
			told = false;
		}
	}

	private static void begin(LocalPlayer player, boolean pressed) {
		InteractionHand hand = ThorsHammerItem.findHammer(player);

		if (hand == null) {
			return;
		}

		if (ThorsHammerItem.slamsIn(player.getItemInHand(hand)) == 0) {
			if (pressed) {
				player.sendOverlayMessage(Component.translatable("block.quality_of_life.thors_hammer.no_charge"));
			}
		} else if (!ThorsHammerItem.rests(player) && !ShockEffect.isShocked(player)) {
			send(BoltRequest.Action.CHARGE);
			held = true;
			begun = false;
			waiting = 0;
			ticks = 0;
		}
	}

	private static void send(BoltRequest.Action action) {
		if (ClientPlayNetworking.canSend(BoltRequest.TYPE)) {
			ClientPlayNetworking.send(new BoltRequest(action));
		}
	}

	/** How much lightning this player has gathered, from 0 to 1. */
	private static float progress(float partialTick) {
		return ticks == 0 ? 0.0F : Math.min((ticks + partialTick) / HammerBolt.CHARGE_TICKS, 1.0F);
	}

	/** Like with a drawn bow the view gets a little closer. */
	public static float zoom(Player player, float view, float strength) {
		float progress = player == Minecraft.getInstance().player ? progress(0.0F) : 0.0F;
		return view * (1.0F - ZOOM * strength * progress * progress);
	}

	private static void drawBar(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float progress = progress(delta.getGameTimeDeltaPartialTick(false));

		if (progress <= 0.0F) {
			return;
		}

		int x = (graphics.guiWidth() - BAR_WIDTH) / 2;
		int y = graphics.guiHeight() / 2 + BAR_Y;
		// It flickers when it is ready.
		int color = progress >= 1.0F && ticks / 2 % 2 == 0 ? READY_COLOR : COLOR;
		graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, BORDER);
		graphics.fill(x, y, x + Mth.ceil(progress * BAR_WIDTH), y + BAR_HEIGHT, color);
	}
}
