package qualityoflife.mixin;

import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.RecipeBookItems;

@Mixin(StackedItemContents.class)
abstract class StackedItemContentsMixin {
	@Inject(method = "accountSimpleStack", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$countOnlyRightPotions(ItemStack stack, CallbackInfo callback) {
		if (RecipeBookItems.ignores(stack)) {
			callback.cancel();
		}
	}
}
