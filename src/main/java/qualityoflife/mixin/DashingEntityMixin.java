package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.katana.Dash;

/** Arrows fly right through someone who dashes, and nothing moves them. */
@Mixin(Entity.class)
abstract class DashingEntityMixin {
	@ModifyReturnValue(method = "canBeHitByProjectile", at = @At("RETURN"))
	private boolean qualityOfLife$flyThrough(boolean canBeHit) {
		return canBeHit && !qualityOfLife$isUntouchable();
	}

	@ModifyReturnValue(method = "ignoreExplosion", at = @At("RETURN"))
	private boolean qualityOfLife$rushThrough(boolean ignores, Explosion explosion) {
		return ignores || qualityOfLife$isUntouchable();
	}

	@Inject(method = "push(DDD)V", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$stayOnTheWay(double x, double y, double z, CallbackInfo info) {
		if (qualityOfLife$isUntouchable()) {
			info.cancel();
		}
	}

	@Unique
	private boolean qualityOfLife$isUntouchable() {
		return (Object) this instanceof Player player && Dash.isUntouchable(player);
	}
}
