package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.lightning.Lightning;

/** The game repairs a quarter of the durability with each item, but a single end rod is enough for Thor's Hammer. */
@Mixin(AnvilMenu.class)
abstract class AnvilMenuMixin {
	@ModifyExpressionValue(method = "createResult", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getMaxDamage()I"))
	private int qualityOfLife$repairAtOnce(int maxDamage) {
		AnvilMenu anvil = (AnvilMenu) (Object) this;
		ItemStack item = anvil.getSlot(AnvilMenu.INPUT_SLOT).getItem();
		boolean atOnce = item.is(Lightning.THORS_HAMMER.asItem()) && anvil.getSlot(AnvilMenu.ADDITIONAL_SLOT).getItem().is(Items.END_ROD);
		return atOnce ? 4 * maxDamage : maxDamage;
	}
}
