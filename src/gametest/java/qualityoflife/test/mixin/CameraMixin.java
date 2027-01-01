package qualityoflife.test.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.test.SideCamera;

@Mixin(Camera.class)
abstract class CameraMixin {
	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Shadow
	protected abstract void setPosition(Vec3 pos);

	/** The game does this when it looks at the player from outside. */
	@Inject(method = "move", at = @At("TAIL"))
	private void qualityOfLifeTest$standStill(float forward, float up, float side, CallbackInfo info) {
		if (SideCamera.place != null) {
			setRotation(SideCamera.yaw, SideCamera.pitch);
			setPosition(SideCamera.place);
		}
	}
}
