package qualityoflife.mixin.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.coffee.PanPose;
import qualityoflife.client.katana.TwoKatanasPose;
import qualityoflife.client.lightning.BoltPose;
import qualityoflife.client.lightning.LeapPose;
import qualityoflife.client.lightning.SmashPose;

@Mixin(HumanoidModel.class)
abstract class HumanoidModelMixin {
	@Inject(method = "setupAttackAnimation", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$smash(HumanoidRenderState state, CallbackInfo info) {
		if (PanPose.apply((HumanoidModel<?>) (Object) this, state) || LeapPose.apply((HumanoidModel<?>) (Object) this, state) || SmashPose.apply((HumanoidModel<?>) (Object) this, state) || BoltPose.apply((HumanoidModel<?>) (Object) this, state)) {
			info.cancel();
		}
	}

	// The game has nothing more to do here as long as the swing of the other arm stands at 0.
	@Inject(method = "setupAttackAnimation", at = @At("RETURN"))
	private void qualityOfLife$finishSwing(HumanoidRenderState state, CallbackInfo info) {
		TwoKatanasPose.apply((HumanoidModel<?>) (Object) this, state);
	}
}
