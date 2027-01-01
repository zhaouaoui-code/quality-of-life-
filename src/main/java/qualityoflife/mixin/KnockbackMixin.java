package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

import qualityoflife.katana.TwoKatanas;

@Mixin(LivingEntity.class)
abstract class KnockbackMixin {
	@WrapMethod(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V")
	private void qualityOfLife$stayInReach(double strength, double x, double z, DamageSource source, float damage, boolean blocked, Operation<Void> push) {
		double softer = TwoKatanas.soften((LivingEntity) (Object) this, source, strength);

		if (softer == strength || softer > 0.0) {
			push.call(softer, x, z, source, damage, blocked);
		}
	}
}
