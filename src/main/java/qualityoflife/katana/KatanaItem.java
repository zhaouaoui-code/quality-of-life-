package qualityoflife.katana;

import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** The Slash Katana, a sword like one of iron. Only two katanas together are more than that, see {@link TwoKatanas} and {@link Guard}. */
public class KatanaItem extends Item {
	public KatanaItem(Properties properties) {
		super(properties);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		lines.accept(Component.translatable("tooltip.quality_of_life.katana").withStyle(ChatFormatting.GRAY));
		lines.accept(Component.translatable("tooltip.quality_of_life.katana.guard", Component.keybind("key.quality_of_life.ground_slam")).withStyle(ChatFormatting.GRAY));
		lines.accept(Component.translatable("tooltip.quality_of_life.katana.shove").withStyle(ChatFormatting.GRAY));
	}
}
