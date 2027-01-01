package qualityoflife.test.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.katana.DashCutParticle;
import qualityoflife.test.CutsSeen;

@Mixin(DashCutParticle.class)
abstract class DashCutParticleMixin {
	@Inject(method = "<init>", at = @At("TAIL"))
	private void qualityOfLifeTest$count(CallbackInfo info) {
		CutsSeen.count++;
	}
}
