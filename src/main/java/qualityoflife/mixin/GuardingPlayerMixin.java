package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.katana.Guard;

@Mixin(ServerPlayer.class)
abstract class GuardingPlayerMixin {
	@WrapMethod(method = "hurtServer")
	private boolean qualityOfLife$guard(ServerLevel level, DamageSource source, float damage, Operation<Boolean> hurt) {
		return Guard.hurt((ServerPlayer) (Object) this, () -> hurt.call(level, source, damage));
	}

	@Inject(method = "awardStat(Lnet/minecraft/stats/Stat;I)V", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$wasNoShield(Stat<?> stat, int amount, CallbackInfo info) {
		if (stat.getValue() == Stats.DAMAGE_BLOCKED_BY_SHIELD && Guard.isHit((ServerPlayer) (Object) this)) {
			info.cancel();
		}
	}
}
