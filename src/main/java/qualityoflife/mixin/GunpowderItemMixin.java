package qualityoflife.mixin;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.dynamite.GunpowderFuseBlock;

@Mixin(Item.class)
abstract class GunpowderItemMixin {
	/** Only gets here if the block itself did nothing, so chests still open. */
	@Inject(method = "useOn", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$pourGunpowder(UseOnContext context, CallbackInfoReturnable<InteractionResult> info) {
		if ((Object) this == Items.GUNPOWDER) {
			info.setReturnValue(GunpowderFuseBlock.pour(context));
		}
	}
}
