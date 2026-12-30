package qualityoflife.mixin;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.PiercingWeapon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.lightning.ShockEffect;

@Mixin(PiercingWeapon.class)
abstract class PiercingWeaponMixin {
	/** No event of Fabric knows about stabs. One that was on its way when the player was stunned would still push others. */
	@Inject(method = "attack", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$dontStab(LivingEntity attacker, EquipmentSlot slot, CallbackInfo info) {
		if (ShockEffect.isShocked(attacker)) {
			info.cancel();
		}
	}
}
