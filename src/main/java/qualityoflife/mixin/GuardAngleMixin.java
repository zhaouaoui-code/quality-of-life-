package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.component.BlocksAttacks;
import org.spongepowered.asm.mixin.Mixin;

import qualityoflife.katana.Guard;

@Mixin(BlocksAttacks.class)
abstract class GuardAngleMixin {
	@WrapMethod(method = "resolveBlockedDamage")
	private float qualityOfLife$comesFromTheFront(DamageSource source, float damage, double angle, Operation<Float> resolve) {
		return resolve.call(source, damage, Guard.angleOf(source, angle));
	}
}
