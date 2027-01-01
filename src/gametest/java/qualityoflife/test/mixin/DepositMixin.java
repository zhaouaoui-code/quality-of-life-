package qualityoflife.test.mixin;

import java.util.List;

import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.coffee.Deposit;
import qualityoflife.test.PanningLuck;

@Mixin(Deposit.class)
abstract class DepositMixin {
	@Inject(method = "sift", at = @At("HEAD"), cancellable = true)
	private void qualityOfLifeTest$decide(RandomSource random, CallbackInfoReturnable<List<Deposit.Find>> info) {
		List<Deposit.Find> finds = PanningLuck.next();

		if (finds != null) {
			info.setReturnValue(finds);
		}
	}
}
