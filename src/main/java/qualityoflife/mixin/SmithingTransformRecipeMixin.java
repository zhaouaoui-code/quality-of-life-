package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.metallurgy.AlloyLook;

@Mixin(SmithingTransformRecipe.class)
abstract class SmithingTransformRecipeMixin {
	@ModifyReturnValue(method = "assemble", at = @At("RETURN"))
	private ItemStack qualityOfLife$refreshAlloyLook(ItemStack result) {
		return AlloyLook.refresh(result);
	}
}
