package qualityoflife.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.PrimedTnt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.dynamite.FireTntBlock;

@Mixin(PrimedTnt.class)
abstract class PrimedTntMixin {
	/** Not when the game rule keeps it from exploding. */
	@Inject(method = "explode", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
			target = "Lnet/minecraft/world/level/Level;explode(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;"
					+ "Lnet/minecraft/world/level/ExplosionDamageCalculator;DDDFZLnet/minecraft/world/level/Level$ExplosionInteraction;)V"))
	private void qualityOfLife$leaveFire(CallbackInfo info) {
		PrimedTnt tnt = (PrimedTnt) (Object) this;

		if (tnt.level() instanceof ServerLevel level) {
			FireTntBlock.scatterFlames(level, tnt);
		}
	}
}
