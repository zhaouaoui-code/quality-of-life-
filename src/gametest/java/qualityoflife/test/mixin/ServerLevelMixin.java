package qualityoflife.test.mixin;

import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.test.SeaLevel;

@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
	@Inject(method = "getSeaLevel", at = @At("HEAD"), cancellable = true)
	private void qualityOfLifeTest$decide(CallbackInfoReturnable<Integer> info) {
		Integer level = SeaLevel.level;

		if (level != null) {
			info.setReturnValue(level);
		}
	}
}
