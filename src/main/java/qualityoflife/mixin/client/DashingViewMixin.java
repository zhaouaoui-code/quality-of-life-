package qualityoflife.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.client.katana.DashPose;

@Mixin(EntityRenderDispatcher.class)
abstract class DashingViewMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$lookThrough(Entity entity, Frustum frustum, double x, double y, double z, float partialTick, CallbackInfoReturnable<Boolean> info) {
		if (DashPose.isPassing(Minecraft.getInstance(), entity, x, y, z)) {
			info.setReturnValue(false);
		}
	}
}
