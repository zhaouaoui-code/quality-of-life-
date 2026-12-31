package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.dynamite.FilledTntBlock;

@Mixin(FireBlock.class)
abstract class FireBlockMixin {
	/** Fire has already taken the place of the block when it lights the TNT, so the TNT could not find out what it was. */
	@WrapOperation(method = "checkBurnOut", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/TntBlock;prime(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z"))
	private boolean qualityOfLife$lightFireTnt(Level level, BlockPos pos, Operation<Boolean> prime, @Local BlockState burned) {
		return burned.getBlock() instanceof FilledTntBlock block && level instanceof ServerLevel serverLevel
				? block.light(serverLevel, pos, GameEvent.PRIME_FUSE) : prime.call(level, pos);
	}
}
