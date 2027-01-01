package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.katana.Step;
import qualityoflife.lightning.GroundSlam;
import qualityoflife.lightning.HammerBolt;

@Mixin(LivingEntity.SwingState.class)
abstract class SwingStateMixin {
	@Shadow
	private LivingEntity.@Nullable SwingDescription currentSwing;

	@Shadow
	private int ticks;

	@Shadow
	public abstract boolean isSwinging();

	/** The game shows every swing a tick later than it is. The cuts of somebody else would come after everything that they do. */
	@ModifyReturnValue(method = "getAnimation", at = @At("RETURN"))
	private float qualityOfLife$cutInTime(float progress, float partialTick) {
		return this.currentSwing == null || !isSwinging() || Step.of(this.currentSwing.animation()) == null ? progress : Mth.clamp((this.ticks + partialTick) / this.currentSwing.durationTicks(), 0.0F, 1.0F);
	}

	/** Two katanas may still have to cut once more. Another swing, as the game starts one at every click, would stop them in the middle. */
	@Inject(method = "startIfAble", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$finishCuts(InteractionHand hand, SwingAnimation next, int ticks, CallbackInfoReturnable<Boolean> info) {
		if (this.currentSwing != null && isSwinging() && Step.of(this.currentSwing.animation()) != null && !qualityOfLife$startsAtOnce(next)) {
			info.setReturnValue(false);
		}
	}

	// Right after a blow vanilla would leave the arm where it is, and neither a ground slam, nor a bolt, nor the next step of two katanas could be seen coming.
	@ModifyExpressionValue(method = "startIfAble", at = @At(value = "FIELD", ordinal = 0, opcode = Opcodes.GETFIELD,
			target = "Lnet/minecraft/world/entity/LivingEntity$SwingState;currentSwing:Lnet/minecraft/world/entity/LivingEntity$SwingDescription;"))
	private LivingEntity.@Nullable SwingDescription qualityOfLife$startSlam(LivingEntity.@Nullable SwingDescription current, @Local(argsOnly = true) SwingAnimation next) {
		return qualityOfLife$startsAtOnce(next) ? null : current;
	}

	@Unique
	private static boolean qualityOfLife$startsAtOnce(SwingAnimation next) {
		return next.equals(GroundSlam.SMASH) || next.equals(HammerBolt.SHOT) || Step.of(next) != null;
	}
}
