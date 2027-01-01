package qualityoflife.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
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

@Mixin(ItemInHandLayer.class)
abstract class ItemInHandLayerMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"))
	private void qualityOfLife$rememberRoot(CallbackInfo info, @Local(argsOnly = true) PoseStack pose, @Share("root") LocalRef<PoseStack.Pose> root) {
		root.set(pose.last().copy());
	}

	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void qualityOfLife$turnHammer(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack pose,
			SubmitNodeCollector collector, int light, CallbackInfo info, @Share("root") LocalRef<PoseStack.Pose> root) {
		if (!LeapPose.turnHammer(state, arm, pose)) {
			SmashPose.turnHammer(state, arm, pose);
			BoltPose.turnHammer(state, arm, pose);
		}

		PanPose.turnPan(state, arm, root.get(), pose);
		TwoKatanasPose.turnKatana(state, arm, root.get(), pose);
		GuardPose.turnKatana(state, arm, pose);
		DashPose.turnKatana(state, arm, root.get(), pose);
	}
}
