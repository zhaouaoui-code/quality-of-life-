package qualityoflife.client.lightning;

import java.util.List;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ExtractItemDecorationsCallback;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import qualityoflife.lightning.BatteryBlock;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.ChargedWeapons;
import qualityoflife.lightning.LightningCharge;

/** Shows how much lightning is left in an item: a second bar in the slot of a weapon, and a line in the tooltip. */
public final class LightningMeter {
	private static final int COLOR = 0x6FD0FF;
	private static final int BLACK = 0xFF000000;
	// The same place and size as the durability bar.
	private static final int BAR_X = 2;
	private static final int BAR_Y = 13;
	private static final int BAR_WIDTH = 13;
	private static final int BAR_HEIGHT = 2;

	private LightningMeter() {
	}

	public static void initialize() {
		ExtractItemDecorationsCallback.EVENT.register(LightningMeter::drawBar);
		ItemTooltipCallback.EVENT.register(LightningMeter::addTooltip);
	}

	private static void drawBar(GuiGraphicsExtractor graphics, Font font, ItemStack stack, int slotX, int slotY) {
		LightningCharge charge = ChargedWeapons.chargeOf(stack);

		if (charge == null) {
			return;
		}

		int x = slotX + BAR_X;
		int y = slotY + BAR_Y - (stack.isBarVisible() ? BAR_HEIGHT : 0);
		int filled = Mth.clamp(Math.round((float) charge.left() * BAR_WIDTH / charge.full()), 1, BAR_WIDTH);
		graphics.fill(RenderPipelines.GUI, x, y, x + BAR_WIDTH, y + BAR_HEIGHT, BLACK);
		graphics.fill(RenderPipelines.GUI, x, y, x + filled, y + 1, ARGB.opaque(COLOR));
	}

	private static void addTooltip(ItemStack stack, Item.TooltipContext context, TooltipFlag flag, List<Component> lines) {
		LightningCharge charge = ChargedWeapons.chargeOf(stack);

		if (charge != null) {
			addLine(stack, Lightning.CHARGE, lines, Component.translatable("tooltip.quality_of_life.lightning_strikes", charge.left(), charge.full()));
		}

		Integer batteryCharge = stack.get(Lightning.BATTERY_CHARGE);

		if (batteryCharge != null) {
			addLine(stack, Lightning.BATTERY_CHARGE, lines, Component.translatable("tooltip.quality_of_life.battery_charge", BatteryBlock.describe(batteryCharge)));
		}
	}

	private static void addLine(ItemStack stack, DataComponentType<?> component, List<Component> lines, MutableComponent line) {
		// A stack without a tooltip has an empty list that can't be changed.
		if (!lines.isEmpty() && stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT).shows(component)) {
			lines.add(1, line.withColor(COLOR));
		}
	}
}
