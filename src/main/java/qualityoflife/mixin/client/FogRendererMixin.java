package qualityoflife.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.client.GasClouds;

@Mixin(FogRenderer.class)
abstract class FogRendererMixin {
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void qualityOfLife$fillWithSmoke(Camera camera, int renderDistance, DeltaTracker delta, float darkness, ClientLevel level, CallbackInfoReturnable<FogData> info) {
		GasClouds.addFog(info.getReturnValue(), delta.getGameTimeDeltaPartialTick(false));
	}
}
