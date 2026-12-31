package qualityoflife.client.lightning;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

import qualityoflife.QualityOfLife;
import qualityoflife.lightning.HammerBolt;

/** What a player sees while they gather lightning for a bolt: a bar, a closer view, and when they can let go. {@link HammerKey} counts. */
public final class BoltAim {
	/** How much closer everything looks when the hammer is ready. */
	private static final float ZOOM = 0.3F;
	// The bar below the crosshair.
	private static final int BAR_WIDTH = 24;
	private static final int BAR_HEIGHT = 2;
	private static final int BAR_Y = 16;
	private static final int BORDER = 0xA0000000;
	private static final int COLOR = 0xFF6FD0FF;
	private static final int READY_COLOR = 0xFFFFFFFF;

	/** For how many ticks the hammer has gathered lightning. The server only begins when it hears of it, so it is always ahead. */
	private static int ticks;
	/** Whether the player was told to let go. */
	private static boolean told;

	private BoltAim() {
	}

	static void initialize() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, QualityOfLife.id("hammer_bolt"), BoltAim::drawBar);
	}

	/** One more tick. */
	static void gather(LocalPlayer player) {
		if (++ticks == HammerBolt.CHARGE_TICKS) {
			player.sendOverlayMessage(Component.translatable("block.quality_of_life.thors_hammer.ready", Component.keybind(HammerKey.KEY.getName())));
			told = true;
		}
	}

	static boolean isReady() {
		return ticks >= HammerBolt.CHARGE_TICKS;
	}

	/** They let go, or can't go on. */
	static void end(LocalPlayer player) {
		ticks = 0;

		if (told) {
			player.sendOverlayMessage(Component.empty());
			told = false;
		}
	}

	/** They left the world. */
	static void forget() {
		ticks = 0;
		told = false;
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
