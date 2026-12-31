package qualityoflife.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.client.lightning.BoltPose;
import qualityoflife.client.lightning.SmashPose;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonHandsAndItemsRendererMixin {
	@WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;swingArm(FLcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/world/entity/HumanoidArm;)V"))
	private void qualityOfLife$smash(FirstPersonHandsAndItemsRenderer renderer, float progress, PoseStack pose, int side, HumanoidArm arm, Operation<Void> swingArm,
			@Local(argsOnly = true) PlayerRenderState player) {
		if (player.avatarRenderState == null || !SmashPose.hold(player.avatarRenderState, arm, pose) && !BoltPose.hold(player.avatarRenderState, arm, pose)) {
			swingArm.call(renderer, progress, pose, side, arm);
		}
	}
}
