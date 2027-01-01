package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.apple.PurestIronApples;

/** An apple of purest iron cures them like a golden one. */
@Mixin(ZombieVillager.class)
abstract class ZombieVillagerMixin {
	@WrapOperation(method = "mobInteract", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;is(Ljava/lang/Object;)Z"))
	private boolean qualityOfLife$takePurestIronApple(ItemStack stack, Object item, Operation<Boolean> original) {
		return original.call(PurestIronApples.asGolden(stack), item);
	}
}
