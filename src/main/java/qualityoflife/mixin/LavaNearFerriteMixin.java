package qualityoflife.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.LakeFeature;
import net.minecraft.world.level.levelgen.feature.SpringFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.ferrite.FerriteCaveStructure;

/** No springs of lava and no lakes in and around ferrite caves, or their thermite would burn before anyone has seen it. */
@Mixin({LakeFeature.class, SpringFeature.class})
abstract class LavaNearFerriteMixin {
	@Inject(method = "place", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$stayAway(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> info) {
		boolean isWater = (Object) this instanceof SpringFeature spring && !spring.state().is(FluidTags.LAVA);

		if (!isWater && FerriteCaveStructure.isNear(level, pos)) {
			info.setReturnValue(false);
		}
	}
}
