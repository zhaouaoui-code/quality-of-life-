package qualityoflife.coffee;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.TooltipDisplay;

/** A cup of coffee in a bottle. It tells what it does like a potion. */
public class CoffeeItem extends Item {
	private final int ticks;

	public CoffeeItem(int ticks, Properties properties) {
		super(properties);
		this.ticks = ticks;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		PotionContents.addPotionTooltip(List.of(new MobEffectInstance(Coffee.COFFEE_RUSH, this.ticks)), lines, 1.0F, context.tickRate());
		lines.accept(Component.translatable("tooltip.quality_of_life.coffee").withStyle(ChatFormatting.GRAY));
	}
}
