package qualityoflife.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.ExplosionDamageCalculator;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.dynamite.FilledTntBlock;

@Mixin(PrimedTnt.class)
abstract class PrimedTntMixin {
	@ModifyArg(method = "explode", index = 2, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;explode(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;"
					+ "Lnet/minecraft/world/level/ExplosionDamageCalculator;DDDFZLnet/minecraft/world/level/Level$ExplosionInteraction;)V"))
	private @Nullable ExplosionDamageCalculator qualityOfLife$breakLikeKind(@Nullable ExplosionDamageCalculator usual) {
		return FilledTntBlock.blast((PrimedTnt) (Object) this, usual);
	}

	/** Not when the game rule keeps it from exploding. */
	@Inject(method = "explode", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
			target = "Lnet/minecraft/world/level/Level;explode(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;"
					+ "Lnet/minecraft/world/level/ExplosionDamageCalculator;DDDFZLnet/minecraft/world/level/Level$ExplosionInteraction;)V"))
	private void qualityOfLife$spillFilling(CallbackInfo info) {
		PrimedTnt tnt = (PrimedTnt) (Object) this;

		if (tnt.level() instanceof ServerLevel level) {
			FilledTntBlock.spill(level, tnt);
		}
	}
}
