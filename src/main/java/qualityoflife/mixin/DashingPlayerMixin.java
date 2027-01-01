package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.katana.Dash;

/** Bushes and powder snow on the way don't slow them down, and neither does an edge if they sneak. */
@Mixin(Player.class)
abstract class DashingPlayerMixin {
	@Inject(method = "makeStuckInBlock", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$rushThrough(BlockState state, Vec3 speed, CallbackInfo info) {
		if (Dash.isUntouchable((Player) (Object) this)) {
			info.cancel();
		}
	}

	@ModifyReturnValue(method = "isStayingOnGroundSurface", at = @At("RETURN"))
	private boolean qualityOfLife$rushOffEdges(boolean stays) {
		return stays && !Dash.isOn((Player) (Object) this);
	}
}
