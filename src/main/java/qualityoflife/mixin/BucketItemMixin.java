package qualityoflife.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.gremlin.PlacedLights;

@Mixin(BucketItem.class)
abstract class BucketItemMixin {
	/** Lava that someone poured out is a light that they placed. If there was no room, it went somewhere else, and this is called for that too. */
	@Inject(method = "emptyContents", at = @At("RETURN"))
	private void qualityOfLife$rememberLava(LivingEntity user, Level level, BlockPos pos, BlockHitResult hit, CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValueZ() && ((BucketItem) (Object) this).getContent() == Fluids.LAVA) {
			BlockState state = level.getBlockState(pos);

			if (state.is(Blocks.LAVA)) {
				PlacedLights.remember(level, pos, state);
			}
		}
	}
}
