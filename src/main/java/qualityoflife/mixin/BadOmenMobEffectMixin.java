package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.coffee.Barista;

/** A café alone is no village that somebody raids. */
@Mixin(targets = "net.minecraft.world.effect.BadOmenMobEffect")
abstract class BadOmenMobEffectMixin {
	@ModifyExpressionValue(method = "applyEffectTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isVillage(Lnet/minecraft/core/BlockPos;)Z"))
	private boolean qualityOfLife$noRaidInCafes(boolean isVillage, ServerLevel level, LivingEntity entity) {
		return isVillage && Barista.isMoreThanCafe(level, entity.blockPosition());
	}
}
