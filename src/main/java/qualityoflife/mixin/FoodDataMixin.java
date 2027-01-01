package qualityoflife.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.apple.SilverHunger;

@Mixin(FoodData.class)
abstract class FoodDataMixin {
	@Shadow
	private float exhaustionLevel;

	@Inject(method = "tick", at = @At("HEAD"))
	private void qualityOfLife$takeSilverFirst(ServerPlayer player, CallbackInfo info) {
		this.exhaustionLevel = SilverHunger.absorb(player, this.exhaustionLevel);
	}
}
