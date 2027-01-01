package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.coffee.Barista;

/** A café alone is no village. Zombies would besiege it at night, and raids would start there. */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
	@ModifyReturnValue(method = "isVillage(Lnet/minecraft/core/BlockPos;)Z", at = @At("RETURN"))
	private boolean qualityOfLife$cafeIsNoVillage(boolean isVillage, BlockPos pos) {
		return isVillage && Barista.isMoreThanCafe((ServerLevel) (Object) this, pos);
	}
}
