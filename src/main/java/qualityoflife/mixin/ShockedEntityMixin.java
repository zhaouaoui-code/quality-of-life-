package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.lightning.ShockEffect;

// A mob that can't move or think still falls, unlike one without AI, which would hang in the air.
@Mixin(LivingEntity.class)
abstract class ShockedEntityMixin {
	/** Not in isImmobile itself, because horses and foxes have their own. */
	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isImmobile()Z"))
	private boolean qualityOfLife$standStill(LivingEntity entity, Operation<Boolean> isImmobile) {
		if (!ShockEffect.isShocked(entity)) {
			return isImmobile.call(entity);
		}

		ShockEffect.hold(entity);
		return true;
	}

	/** A shocked horse does not listen to its rider, whose client would move it otherwise. */
	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getControllingPassenger()Lnet/minecraft/world/entity/LivingEntity;"))
	private @Nullable LivingEntity qualityOfLife$ignoreRider(LivingEntity entity, Operation<LivingEntity> getControllingPassenger) {
		return ShockEffect.isShocked(entity) ? null : getControllingPassenger.call(entity);
	}

	/** Endermen would teleport away from the next arrow or drop of rain. */
	@Inject(method = {
			"randomTeleport(DDDZLnet/minecraft/tags/TagKey;)Z",
			"randomTeleport(DDDZLjava/util/function/Predicate;)Z"
	}, at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$stay(CallbackInfoReturnable<Boolean> info) {
		if (ShockEffect.isShocked((LivingEntity) (Object) this)) {
			info.setReturnValue(false);
		}
	}
}
