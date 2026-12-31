package qualityoflife.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.lightning.HammerKey;

/** The game counts all clicks of a key together, and a key that is held down clicks as well. */
@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
	@Inject(method = "keyPress", at = @At("HEAD"))
	private void qualityOfLife$countRepeats(long window, int action, KeyEvent event, CallbackInfo info) {
		if (action == InputConstants.REPEAT) {
			HammerKey.repeat(event);
		}
	}
}
