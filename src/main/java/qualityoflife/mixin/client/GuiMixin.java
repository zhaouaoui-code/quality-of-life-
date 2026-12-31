package qualityoflife.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.lightning.HammerKey;

// Whoever takes a hammer in their hand and presses its key in the same tick wants to use it, and not to chat.
@Mixin(Gui.class)
abstract class GuiMixin {
	@Inject(method = "openChatScreen", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$useHammer(ChatComponent.ChatMethod method, CallbackInfo info) {
		if (method == ChatComponent.ChatMethod.MESSAGE && HammerKey.keepsChatClosed(Minecraft.getInstance())) {
			info.cancel();
		}
	}
}
