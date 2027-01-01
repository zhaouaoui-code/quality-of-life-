package qualityoflife.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import qualityoflife.katana.Bleeding;

/** Whoever bleeds only flashes for a moment. Otherwise they would be red all the time, and jerk as if somebody hit them. */
@Mixin(LivingEntity.class)
abstract class BleedingFlashMixin {
	private static final int FLASH = 4;

	@Shadow
	public int hurtTime;
	@Shadow
	public int hurtDuration;
	@Shadow
	@Final
	public WalkAnimationState walkAnimation;

	@WrapMethod(method = "handleDamageEvent")
	private void qualityOfLife$flash(DamageSource source, Operation<Void> handle) {
		float walk = this.walkAnimation.speed();
		handle.call(source);

		if (source.is(Bleeding.DAMAGE_TYPE)) {
			this.hurtTime = FLASH;
			this.hurtDuration = FLASH;
			this.walkAnimation.setSpeed(walk);
		}
	}
}
