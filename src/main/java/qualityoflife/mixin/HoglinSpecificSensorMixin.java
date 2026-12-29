package qualityoflife.mixin;

import java.util.Optional;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.sensing.HoglinSpecificSensor;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.HoglinRepellent;

@Mixin(HoglinSpecificSensor.class)
abstract class HoglinSpecificSensorMixin {
	@ModifyReturnValue(method = "findNearestRepellent", at = @At("RETURN"))
	private Optional<BlockPos> qualityOfLife$includeHeldFungus(Optional<BlockPos> block, ServerLevel level, Hoglin hoglin) {
		return HoglinRepellent.closest(level, hoglin, block);
	}
}
