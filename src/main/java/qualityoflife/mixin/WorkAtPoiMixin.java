package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.WorkAtPoi;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.coffee.Barista;

/** Lets a barista work over a counter. */
@Mixin(WorkAtPoi.class)
abstract class WorkAtPoiMixin {
	@ModifyExpressionValue(method = {"checkExtraStartConditions", "canStillUse"}, at = @At(value = "INVOKE", target = "closerToCenterThan(Lnet/minecraft/core/Position;D)Z"))
	private boolean qualityOfLife$workOverCounter(boolean isNear, ServerLevel level, Villager villager) {
		return isNear || Barista.reachesPress(level, villager, MemoryModuleType.JOB_SITE);
	}
}
