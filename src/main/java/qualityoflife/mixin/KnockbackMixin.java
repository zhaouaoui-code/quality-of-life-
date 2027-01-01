package qualityoflife.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.katana.TwoKatanas;

@Mixin(LivingEntity.class)
abstract class KnockbackMixin {
	@Inject(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$stayInReach(double strength, double x, double z, DamageSource source, float damage, boolean blocked, CallbackInfo info) {
		if (TwoKatanas.isSecondHit(source)) {
			info.cancel();
		}
	}
}
