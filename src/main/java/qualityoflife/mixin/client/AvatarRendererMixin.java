package qualityoflife.mixin.client;

import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.coffee.PanPose;
import qualityoflife.client.katana.GuardPose;
import qualityoflife.client.katana.TwoKatanasPose;
import qualityoflife.client.lightning.BoltPose;
import qualityoflife.client.lightning.LeapPose;

@Mixin(AvatarRenderer.class)
abstract class AvatarRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
	private void qualityOfLife$gatherLightning(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo info) {
		BoltPose.extract(avatar, state, partialTick);
		LeapPose.extract(avatar, state, partialTick);
		PanPose.extract(avatar, state, partialTick);
		TwoKatanasPose.extract(avatar, state, partialTick);
		GuardPose.extract(avatar, state, partialTick);
	}
}
