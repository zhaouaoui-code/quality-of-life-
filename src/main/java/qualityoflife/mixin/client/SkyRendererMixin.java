package qualityoflife.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.GasClouds;

@Mixin(SkyRenderer.class)
abstract class SkyRendererMixin {
	/** Fog does not reach what is in the sky, but smoke does. */
	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void qualityOfLife$hideInSmoke(ClientLevel level, float partialTick, Camera camera, SkyRenderState state, CallbackInfo info) {
		float hidden = GasClouds.hidesSky(partialTick);

		if (hidden <= 0.0F) {
			return;
		}

		float visible = 1.0F - hidden;
		state.rainBrightness *= visible;
		state.starBrightness *= visible;
		state.endFlashIntensity *= visible;

		if (state.sunriseAndSunsetColor != null) {
			state.sunriseAndSunsetColor = new Vector4f(state.sunriseAndSunsetColor).mul(1.0F, 1.0F, 1.0F, visible);
		}

		if (hidden > 0.5F && state.skybox == DimensionType.Skybox.END) {
			state.skybox = DimensionType.Skybox.NONE;
		}
	}
}
