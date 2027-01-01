package qualityoflife.test.mixin;

import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.test.ActionBar;

@Mixin(Hud.class)
abstract class HudMixin {
	@Inject(method = "setOverlayMessage", at = @At("HEAD"))
	private void qualityOfLifeTest$remember(Component message, boolean animated, CallbackInfo info) {
		ActionBar.text = message.getString();
	}
}
