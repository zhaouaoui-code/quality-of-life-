package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.katana.TwoKatanas;
import qualityoflife.lightning.GroundSlam;
import qualityoflife.lightning.HammerBolt;

// Right after a blow vanilla would leave the arm where it is, and neither a ground slam, nor a bolt, nor the second of two katanas could be seen coming.
@Mixin(LivingEntity.SwingState.class)
abstract class SwingStateMixin {
	@ModifyExpressionValue(method = "startIfAble", at = @At(value = "FIELD", ordinal = 0, opcode = Opcodes.GETFIELD,
			target = "Lnet/minecraft/world/entity/LivingEntity$SwingState;currentSwing:Lnet/minecraft/world/entity/LivingEntity$SwingDescription;"))
	private LivingEntity.@Nullable SwingDescription qualityOfLife$startSlam(LivingEntity.@Nullable SwingDescription current, @Local(argsOnly = true) SwingAnimation next) {
		return next.equals(GroundSlam.SMASH) || next.equals(HammerBolt.SHOT) || next.equals(TwoKatanas.SECOND_SWING) ? null : current;
	}
}
