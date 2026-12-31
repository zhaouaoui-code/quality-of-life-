package qualityoflife.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.sensing.Sensing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.GasCloud;

@Mixin(Sensing.class)
abstract class SensingMixin {
	@Unique
	private Mob qualityOfLife$watcher;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void qualityOfLife$rememberWatcher(Mob mob, CallbackInfo info) {
		this.qualityOfLife$watcher = mob;
	}

	/** Mobs see no further through smoke than players do. */
	@Inject(method = "hasLineOfSight", at = @At("RETURN"), cancellable = true)
	private void qualityOfLife$loseInSmoke(Entity target, CallbackInfoReturnable<Boolean> info) {
		Mob watcher = this.qualityOfLife$watcher;

		if (info.getReturnValueZ() && watcher != null && GasCloud.hides(watcher.level(), watcher.getEyePosition(), target.getEyePosition())
				&& !watcher.is(Dynamite.SEES_THROUGH_SMOKE)) {
			info.setReturnValue(false);
		}
	}
}
