package qualityoflife.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.metallurgy.SeabedWalker;

// Two messages can arrive within one tick, and then only the last would count.
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
	@Inject(method = "setLastClientInput", at = @At("HEAD"))
	private void qualityOfLife$noticeJump(Input input, CallbackInfo info) {
		if (input.jump()) {
			((SeabedWalker) this).qualityOfLife$noticeJump();
		}
	}
}
