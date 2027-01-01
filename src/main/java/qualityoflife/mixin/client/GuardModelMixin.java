package qualityoflife.mixin.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.katana.DashPose;
import qualityoflife.client.katana.GuardPose;

@Mixin(HumanoidModel.class)
abstract class GuardModelMixin {
	/** After everything else, also what sneaking, swimming and gliding do with the arms. */
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void qualityOfLife$crossArms(HumanoidRenderState state, CallbackInfo info) {
		GuardPose.apply((HumanoidModel<?>) (Object) this, state);
		DashPose.apply((HumanoidModel<?>) (Object) this, state);
	}
}
