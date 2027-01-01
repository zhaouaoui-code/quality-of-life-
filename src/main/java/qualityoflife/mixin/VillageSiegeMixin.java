package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.VillageSiege;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.coffee.Barista;

/** A café alone is no village that zombies besiege at night. */
@Mixin(VillageSiege.class)
abstract class VillageSiegeMixin {
	@WrapOperation(method = "tryToSetupSiege", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isVillage(Lnet/minecraft/core/BlockPos;)Z"))
	private boolean qualityOfLife$noSiegeOfCafes(ServerLevel level, BlockPos pos, Operation<Boolean> isVillage) {
		return isVillage.call(level, pos) && Barista.isMoreThanCafe(level, pos);
	}
}
