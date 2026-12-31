package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.BrokenItems;

// Nobody can put on what is broken, however they try it. To the game it is like any item that is no armor.
@Mixin(LivingEntity.class)
abstract class BrokenArmorMixin {
	/** For a click with the shift key, and for armor stands. */
	@ModifyReturnValue(method = "getEquipmentSlotForItem", at = @At("RETURN"))
	private EquipmentSlot qualityOfLife$onlyHoldBroken(EquipmentSlot slot, ItemStack stack) {
		return slot.isArmor() && BrokenItems.isBroken(stack) ? EquipmentSlot.MAINHAND : slot;
	}

	/** For the slots in the inventory. */
	@ModifyReturnValue(method = "isEquippableInSlot", at = @At("RETURN"))
	private boolean qualityOfLife$refuseBroken(boolean fits, ItemStack stack, EquipmentSlot slot) {
		return fits && !(slot.isArmor() && BrokenItems.isBroken(stack));
	}

	@ModifyReturnValue(method = "canEquipWithDispenser", at = @At("RETURN"))
	private boolean qualityOfLife$refuseBrokenFromDispenser(boolean fits, ItemStack stack) {
		return fits && !BrokenItems.isBroken(stack);
	}
}
