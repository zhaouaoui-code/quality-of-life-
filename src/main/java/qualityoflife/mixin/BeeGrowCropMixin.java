package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.corn.Corn;
import qualityoflife.corn.CornCropBlock;

@Mixin(targets = "net.minecraft.world.entity.animal.bee.Bee$BeeGrowCropGoal")
abstract class BeeGrowCropMixin {
	private static final int SPARKLES = 15;

	@Shadow
	@Final
	Bee this$0;

	/** A bee with pollen looks at the two blocks below it, and would only let one half of corn grow. */
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState qualityOfLife$growCorn(Level level, BlockPos pos, Operation<BlockState> getBlockState) {
		BlockState state = getBlockState.call(level, pos);

		if (state.is(Corn.CROP) && !getBlockState.call(level, pos.above()).is(Corn.CROP) && CornCropBlock.grow(level, pos, 1)) {
			level.levelEvent(LevelEvent.PARTICLES_BEE_GROWTH, pos, SPARKLES);
			((BeeAccessor) this.this$0).qualityOfLife$countGrownCrop();
		}

		return state;
	}
}
