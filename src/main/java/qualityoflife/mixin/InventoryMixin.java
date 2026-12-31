package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.RecipeBookItems;
import qualityoflife.lightning.ReturningHammers;

@Mixin(Inventory.class)
abstract class InventoryMixin {
	@Shadow
	@Final
	public Player player;

	@ModifyReturnValue(method = "findSlotMatchingCraftingIngredient", at = @At("RETURN"))
	private int qualityOfLife$findRightPotion(int slot, Holder<Item> item, ItemStack existing) {
		return RecipeBookItems.correct((Inventory) (Object) this, slot, item, existing);
	}

	@ModifyReturnValue(method = "isUsableForCrafting", at = @At("RETURN"))
	private static boolean qualityOfLife$useEnchanted(boolean usable, ItemStack stack) {
		return usable || RecipeBookItems.allows(stack);
	}

	/** Someone who died drops everything but their hammers. */
	@Inject(method = "dropAll", at = @At("HEAD"))
	private void qualityOfLife$keepHammers(CallbackInfo callback) {
		if (this.player instanceof ServerPlayer owner) {
			ReturningHammers.keepAll(owner);
		}
	}
}
