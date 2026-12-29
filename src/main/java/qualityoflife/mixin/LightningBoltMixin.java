package qualityoflife.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.lightning.LightningNetwork;

// A bolt does this once, on the server, when it strikes. Lightning goes on from there through copper wires.
@Mixin(LightningBolt.class)
abstract class LightningBoltMixin {
	@Shadow
	protected abstract BlockPos getStrikePosition();

	@Inject(method = "powerLightningRod", at = @At("TAIL"))
	private void qualityOfLife$strikeWires(CallbackInfo info) {
		if (((LightningBolt) (Object) this).level() instanceof ServerLevel level) {
			LightningNetwork.strike(level, getStrikePosition());
		}
	}
}
