package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.metallurgy.SeabedWalker;

// Vanilla turns gravity off for anyone sprinting in water, which would lift a runner off the bottom.
@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
	@WrapOperation(method = "getFluidFallingAdjustedMovement",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isSprinting()Z"))
	private boolean qualityOfLife$keepRunnersDown(LivingEntity entity, Operation<Boolean> isSprinting) {
		return isSprinting.call(entity) && !(entity instanceof SeabedWalker walker && walker.qualityOfLife$isOnSeabed());
	}
}
