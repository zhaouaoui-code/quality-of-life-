package qualityoflife.mixin.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PlayerRideableJumping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.lightning.ShockEffect;

@Mixin(LocalPlayer.class)
abstract class LocalPlayerMixin {
	/** A shocked horse forgets the jump it was gathering strength for. It would jump by itself afterwards. */
	@Inject(method = "jumpableVehicle", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$dontJump(CallbackInfoReturnable<PlayerRideableJumping> info) {
		LocalPlayer player = (LocalPlayer) (Object) this;

		if (ShockEffect.isShocked(player) || player.getVehicle() instanceof LivingEntity vehicle && ShockEffect.isShocked(vehicle)) {
			info.setReturnValue(null);
		}
	}
}
