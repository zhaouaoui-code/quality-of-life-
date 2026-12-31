package qualityoflife.mixin;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.gremlin.PlacedLights;

@Mixin(BlockItem.class)
abstract class BlockItemMixin {
	@Inject(method = "placeBlock", at = @At("RETURN"))
	private void qualityOfLife$rememberLight(BlockPlaceContext context, BlockState state, CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValueZ() && context.getPlayer() != null) {
			PlacedLights.remember(context.getLevel(), context.getClickedPos(), state);
		}
	}
}
