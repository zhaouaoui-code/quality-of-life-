package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.RecipeBookItems;

@Mixin(Inventory.class)
abstract class InventoryMixin {
	@ModifyReturnValue(method = "findSlotMatchingCraftingIngredient", at = @At("RETURN"))
	private int qualityOfLife$findRightPotion(int slot, Holder<Item> item, ItemStack existing) {
		return RecipeBookItems.correct((Inventory) (Object) this, slot, item, existing);
	}
}
