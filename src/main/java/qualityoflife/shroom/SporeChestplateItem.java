package qualityoflife.shroom;

import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import qualityoflife.BrokenItems;

/** Ordinary armor, but it tells what else it does. */
public class SporeChestplateItem extends Item {
	public SporeChestplateItem(Properties properties) {
		super(properties);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		BrokenItems.addTooltip(stack, lines);

		// A broken one does not help.
		if (!BrokenItems.isBroken(stack)) {
			lines.accept(Component.translatable(getDescriptionId() + ".help").withStyle(ChatFormatting.GRAY));
		}
	}
}
