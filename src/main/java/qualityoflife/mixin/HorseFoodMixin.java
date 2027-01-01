package qualityoflife.mixin;

import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import qualityoflife.apple.PurestIronApples;

/** Horses, donkeys and mules eat apples of purest iron, and get as much out of them as of golden ones. */
@Mixin(AbstractHorse.class)
abstract class HorseFoodMixin {
	@ModifyVariable(method = "handleEating", at = @At("HEAD"), argsOnly = true)
	private ItemStack qualityOfLife$eatPurestIronApple(ItemStack food) {
		return PurestIronApples.asGolden(food);
	}
}
