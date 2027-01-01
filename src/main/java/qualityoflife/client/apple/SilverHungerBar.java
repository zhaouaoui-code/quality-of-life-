package qualityoflife.client.apple;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudStatusBarHeightRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

import qualityoflife.QualityOfLife;
import qualityoflife.apple.SilverHunger;

/** The silver drumsticks in a row of their own, right above the normal ones. Whatever the game has above those moves up. */
public final class SilverHungerBar {
	private static final Identifier ID = QualityOfLife.id("silver_hunger");
	private static final Identifier FULL = QualityOfLife.id("hud/silver_hunger_full");
	private static final Identifier HALF = QualityOfLife.id("hud/silver_hunger_half");
	/** The dark shape behind each of the normal ones. */
	private static final Identifier BEHIND = Identifier.withDefaultNamespace("hud/food_empty");
	private static final int ROW = 10;
	private static final int SIZE = 9;
	private static final int STEP = 8;
	/** From the middle of the screen to where the row begins on the right. */
	private static final int HALF_WIDTH = 91;
	private static final int MOST = 10;

	private SilverHungerBar() {
	}

	public static void initialize() {
		HudStatusBarHeightRegistry.addRight(ID, player -> points(player) > 0 ? ROW : 0);
		HudElementRegistry.attachElementAfter(VanillaHudElements.FOOD_BAR, ID, SilverHungerBar::draw);
	}

	/** None in creative mode, where there is no hunger to see either. */
	private static int points(Player player) {
		return Minecraft.getInstance().gameMode.canHurtPlayer() ? SilverHunger.left(player) : 0;
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker time) {
		if (!(Minecraft.getInstance().getCameraEntity() instanceof Player player)) {
			return;
		}

		int points = points(player);
		int y = graphics.guiHeight() - HudStatusBarHeightRegistry.getHeight(ID);

		for (int i = 0; i < MOST && 2 * i < points; i++) {
			int x = graphics.guiWidth() / 2 + HALF_WIDTH - SIZE - i * STEP;
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BEHIND, x, y, SIZE, SIZE);
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, 2 * i + 1 < points ? FULL : HALF, x, y, SIZE, SIZE);
		}
	}
}
