package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.katana.Dash;
import qualityoflife.katana.DashWay;

@Mixin(LivingEntity.class)
abstract class DashingMixin {
	@ModifyReturnValue(method = "isPushable", at = @At("RETURN"))
	private boolean qualityOfLife$rushThrough(boolean isPushable) {
		return isPushable && !qualityOfLife$isUntouchable();
	}

	@Inject(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$stayOnTheWay(double strength, double x, double z, DamageSource source, float damage, boolean blocked, CallbackInfo info) {
		if (qualityOfLife$isUntouchable()) {
			info.cancel();
		}
	}

	@ModifyReturnValue(method = "canBeAffected", at = @At("RETURN"))
	private boolean qualityOfLife$stayHealthy(boolean canBeAffected, MobEffectInstance effect) {
		return canBeAffected && (effect.getEffect().value().isBeneficial() || !qualityOfLife$isUntouchable());
	}

	/** Fire and lava on the way don't light them. */
	@Inject(method = "igniteForTicks", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$stayCool(int ticks, CallbackInfo info) {
		if (qualityOfLife$isUntouchable()) {
			info.cancel();
		}
	}

	@ModifyReturnValue(method = "maxUpStep", at = @At("RETURN"))
	private float qualityOfLife$climb(float height) {
		DashWay way = (Object) this instanceof Player player ? player.getAttached(Dash.WAY) : null;
		return way == null ? height : way.step(height);
	}

	@Unique
	private boolean qualityOfLife$isUntouchable() {
		return (Object) this instanceof Player player && Dash.isUntouchable(player);
	}
}
