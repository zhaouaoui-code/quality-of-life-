package qualityoflife.mixin;

import net.minecraft.advancements.triggers.EntityHurtPlayerTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.katana.Guard;

/** There is an advancement for stopping something with a shield. */
@Mixin(EntityHurtPlayerTrigger.class)
abstract class BlockedHitMixin {
	@Inject(method = "trigger", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$wasNoShield(ServerPlayer player, DamageSource source, float damage, float taken, boolean blocked, CallbackInfo info) {
		if (blocked && Guard.isHit(player)) {
			info.cancel();
		}
	}
}
