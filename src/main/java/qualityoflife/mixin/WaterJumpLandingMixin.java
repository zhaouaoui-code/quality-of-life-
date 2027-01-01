package qualityoflife.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.katana.WaterJumps;

@Mixin(ServerPlayer.class)
abstract class WaterJumpLandingMixin {
	/** The game asks this for every message about where a player is. */
	@Inject(method = "checkFallDamage", at = @At("HEAD"))
	private void qualityOfLife$land(double y, boolean onGround, BlockState state, BlockPos pos, CallbackInfo info) {
		if (onGround) {
			WaterJumps.land((ServerPlayer) (Object) this);
		}
	}
}
