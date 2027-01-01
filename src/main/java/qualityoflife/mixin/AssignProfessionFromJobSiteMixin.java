package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.AssignProfessionFromJobSite;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.coffee.Barista;

/** Lets a villager become a barista over a counter. */
@Mixin(AssignProfessionFromJobSite.class)
abstract class AssignProfessionFromJobSiteMixin {
	/** In any method, because the game asks for it in a lambda, whose name is chosen by the compiler. */
	@ModifyExpressionValue(method = "*", at = @At(value = "INVOKE", target = "closerToCenterThan(Lnet/minecraft/core/Position;D)Z"))
	private static boolean qualityOfLife$takeJobOverCounter(boolean isNear, @Local(argsOnly = true) ServerLevel level, @Local(argsOnly = true) Villager villager) {
		return isNear || Barista.reachesPress(level, villager, MemoryModuleType.POTENTIAL_JOB_SITE);
	}
}
