package qualityoflife.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.coffee.CoffeeWood;

@Mixin(ModelBlockRenderer.class)
abstract class ModelBlockRendererMixin {
	/** Without cutout leaves the game fills the holes of all leaves. The twigs that hang out of coffee leaves would be plain squares. */
	@ModifyReturnValue(method = "forceOpaque", at = @At("RETURN"))
	private static boolean qualityOfLife$keepHolesBetweenTwigs(boolean opaque, boolean cutoutLeaves, BlockState state) {
		return opaque && !state.is(CoffeeWood.LEAVES);
	}
}
