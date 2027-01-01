package qualityoflife.katana;

import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** The same as the other katana, except for what two of them do when they are crossed, see {@link Dash}. */
public class DashKatanaItem extends Item {
	public DashKatanaItem(Properties properties) {
		super(properties);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		lines.accept(Component.translatable("tooltip.quality_of_life.katana").withStyle(ChatFormatting.GRAY));
		lines.accept(Component.translatable("tooltip.quality_of_life.katana.dash", Component.keybind("key.quality_of_life.ground_slam")).withStyle(ChatFormatting.GRAY));
		lines.accept(Component.translatable("tooltip.quality_of_life.katana.bleed").withStyle(ChatFormatting.GRAY));
		lines.accept(Component.translatable("tooltip.quality_of_life.katana.dash_enchantments").withStyle(ChatFormatting.GRAY));
	}
}
