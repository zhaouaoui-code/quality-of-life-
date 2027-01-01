package qualityoflife.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.coffee.PanPose;
import qualityoflife.client.katana.DashPose;
import qualityoflife.client.katana.GuardPose;
import qualityoflife.client.katana.TwoKatanasPose;
import qualityoflife.client.lightning.BoltPose;
import qualityoflife.client.lightning.LeapPose;
import qualityoflife.client.lightning.SmashPose;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonHandsAndItemsRendererMixin {
	@WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;swingArm(FLcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/world/entity/HumanoidArm;)V"))
	private void qualityOfLife$smash(FirstPersonHandsAndItemsRenderer renderer, float progress, PoseStack pose, int side, HumanoidArm arm, Operation<Void> swingArm,
			@Local(argsOnly = true) PlayerRenderState player) {
		// Someone who is pulled up may just have lifted the hammer for something else.
		if (player.avatarRenderState != null && LeapPose.hold(player.avatarRenderState, arm, pose)) {
			return;
		}

		if (player.avatarRenderState == null || !TwoKatanasPose.isMoving(player.avatarRenderState, arm) && !SmashPose.hold(player.avatarRenderState, arm, pose) && !BoltPose.hold(player.avatarRenderState, arm, pose)) {
			swingArm.call(renderer, progress, pose, side, arm);
		}
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"))
	private void qualityOfLife$raise(CallbackInfo info, @Local(argsOnly = true) InteractionHand hand, @Local(argsOnly = true) PoseStack pose, @Local(argsOnly = true) PlayerRenderState player,
			@Local(argsOnly = true, ordinal = 3) float lowered) {
		pose.pushPose();
		GuardPose.raise(hand, player.avatarRenderState, pose);
		DashPose.raise(hand, player.avatarRenderState, pose);
		PoseStack.Pose crossed = pose.last().copy();
		BoltPose.raise(hand, pose);
		LeapPose.raise(hand, pose);
		PanPose.raise(hand, player.avatarRenderState, pose);
		TwoKatanasPose.raise(hand, player.avatarRenderState, lowered, pose);
		GuardPose.calm(player.avatarRenderState, crossed, pose);
	}

	@Inject(method = "submitArmWithItem", at = @At("RETURN"))
	private void qualityOfLife$lower(CallbackInfo info, @Local(argsOnly = true) PoseStack pose) {
		pose.popPose();
	}
}
