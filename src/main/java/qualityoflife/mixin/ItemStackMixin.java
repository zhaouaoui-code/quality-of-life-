package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.metallurgy.Alloy;
import qualityoflife.metallurgy.Metallurgy;

// Named here rather than in the recipes, so a swift diamond piece is renamed when upgraded to netherite.
@Mixin(ItemStack.class)
abstract class ItemStackMixin {
	@ModifyReturnValue(method = "getItemName", at = @At("RETURN"))
	private Component qualityOfLife$addAlloyName(Component name) {
		Alloy alloy = ((ItemStack) (Object) this).get(Metallurgy.ALLOY);
		return alloy == null ? name : alloy.nameArmor(name);
	}
}
