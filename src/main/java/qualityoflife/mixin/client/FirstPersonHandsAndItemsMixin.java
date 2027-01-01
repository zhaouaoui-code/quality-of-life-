package qualityoflife.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.coffee.PanItem;

@Mixin(FirstPersonHandsAndItems.class)
abstract class FirstPersonHandsAndItemsMixin {
	/** The hand would go down and up again although it has to bring the pan to the water. */
	@Inject(method = "itemUsed", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$keepPanUp(InteractionHand hand, CallbackInfo info) {
		LocalPlayer player = Minecraft.getInstance().player;

		if (player != null && player.isUsingItem() && player.getUseItem().getItem() instanceof PanItem) {
			info.cancel();
		}
	}
}
