package qualityoflife.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.katana.GuardPose;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class GuardHandsMixin {
	@Inject(method = "submitHandsWithItems", at = @At("HEAD"))
	private void qualityOfLife$bringKatanasUp(float partialTick, PoseStack pose, SubmitNodeCollector collector, PlayerRenderState player, FirstPersonHandsAndItemsRenderState hands, CallbackInfo info) {
		GuardPose.bringUp(hands, player.avatarRenderState);
	}

	@WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;swingArm(FLcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/world/entity/HumanoidArm;)V"))
	private void qualityOfLife$calmSwing(FirstPersonHandsAndItemsRenderer renderer, float progress, PoseStack pose, int side, HumanoidArm arm, Operation<Void> swingArm,
			@Local(argsOnly = true) PlayerRenderState player) {
		PoseStack.Pose before = pose.last().copy();
		swingArm.call(renderer, progress, pose, side, arm);
		GuardPose.calm(player.avatarRenderState, before, pose);
	}
}
