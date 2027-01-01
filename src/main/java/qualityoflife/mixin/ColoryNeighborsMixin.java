package qualityoflife.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.FossilFeature;
import net.minecraft.world.level.levelgen.feature.GeodeFeature;
import net.minecraft.world.level.levelgen.feature.LakeFeature;
import net.minecraft.world.level.levelgen.feature.LargeDripstoneFeature;
import net.minecraft.world.level.levelgen.feature.MonsterRoomFeature;
import net.minecraft.world.level.levelgen.feature.SpringFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.colory.ColoryStructure;

/** No water or lava runs over a Colory, and nothing large cuts into it or hides it. */
@Mixin({FossilFeature.class, GeodeFeature.class, LakeFeature.class, LargeDripstoneFeature.class, MonsterRoomFeature.class, SpringFeature.class})
abstract class ColoryNeighborsMixin {
	@Inject(method = "place", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$keepDistance(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> info) {
		if (ColoryStructure.isNear(level, pos)) {
			info.setReturnValue(false);
		}
	}
}
