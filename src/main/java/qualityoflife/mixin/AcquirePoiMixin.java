package qualityoflife.mixin;

import java.util.Set;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.AcquirePoi;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.pathfinder.Path;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.coffee.Barista;

/** Lets villagers find a French press on a counter, which is one step further away than other workstations. */
@Mixin(AcquirePoi.class)
abstract class AcquirePoiMixin {
	/** The game counts the steps through walls as well, and the most that one of the places allows is allowed for all of them. */
	@WrapOperation(method = "findPathToPois", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/village/poi/PoiType;validRange()I"))
	private static int qualityOfLife$notThroughWalls(PoiType type, Operation<Integer> range) {
		return Barista.isPress(type) ? 1 : range.call(type);
	}

	@ModifyReturnValue(method = "findPathToPois", at = @At("RETURN"))
	private static @Nullable Path qualityOfLife$findPressOnCounter(@Nullable Path path, Mob villager, Set<Pair<Holder<PoiType>, BlockPos>> places) {
		return path != null && path.canReach() ? path : Barista.findPressOnCounter(villager, places).orElse(path);
	}
}
