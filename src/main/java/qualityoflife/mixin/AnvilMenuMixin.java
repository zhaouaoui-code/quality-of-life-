package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.BrokenItems;
import qualityoflife.lightning.Lightning;

@Mixin(AnvilMenu.class)
abstract class AnvilMenuMixin {
	/** Each repair makes the next one more expensive, and after six the anvil refuses. What never disappears would then be broken forever. */
	@Inject(method = "createResult", at = @At("HEAD"))
	private void qualityOfLife$alwaysRepair(CallbackInfo info) {
		AnvilMenu anvil = (AnvilMenu) (Object) this;

		for (int slot : new int[] {AnvilMenu.INPUT_SLOT, AnvilMenu.ADDITIONAL_SLOT}) {
			ItemStack item = anvil.getSlot(slot).getItem();

			if (item.is(BrokenItems.NEVER_DISAPPEAR) && item.getOrDefault(DataComponents.REPAIR_COST, 0) > 0) {
				item.set(DataComponents.REPAIR_COST, 0);
			}
		}
	}

	/** The game repairs a quarter of the durability with each item. An end rod only repairs an eighth of Thor's Hammer. */
	@ModifyExpressionValue(method = "createResult", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getMaxDamage()I"))
	private int qualityOfLife$repairLess(int maxDamage) {
		AnvilMenu anvil = (AnvilMenu) (Object) this;
		ItemStack item = anvil.getSlot(AnvilMenu.INPUT_SLOT).getItem();
		boolean less = item.is(Lightning.THORS_HAMMER.asItem()) && anvil.getSlot(AnvilMenu.ADDITIONAL_SLOT).getItem().is(Items.END_ROD);
		return less ? maxDamage / 2 : maxDamage;
	}
}
