package qualityoflife.shroom;

import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import qualityoflife.BrokenItems;

/** Ordinary armor, but it tells what else it does. */
public class SporeChestplateItem extends Item {
	public SporeChestplateItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		return BrokenItems.isBroken(stack) ? BrokenItems.refuse(player, stack) : super.use(level, player, hand);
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
