package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.lightning.ShockEffect;

// Creepers count down to their explosion even if they can't do anything else. Shocked ones calm down instead.
@Mixin(Creeper.class)
abstract class CreeperMixin {
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/monster/Creeper;getSwellDir()I"))
	private int qualityOfLife$calmDown(int direction) {
		return ShockEffect.isShocked((Creeper) (Object) this) ? -1 : direction;
	}
}
