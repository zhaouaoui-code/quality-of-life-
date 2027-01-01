package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.colory.ColoryStructure;

/** The locate command only knows in which chunk a structure starts. In the dark nobody finds a Colory that is 50 blocks away from there. */
@Mixin(ChunkGenerator.class)
abstract class ColoryLocateMixin {
	@ModifyReturnValue(method = "findNearestMapStructure", at = @At("RETURN"))
	private @Nullable Pair<BlockPos, Holder<Structure>> qualityOfLife$tellMiddle(@Nullable Pair<BlockPos, Holder<Structure>> found, ServerLevel level, HolderSet<Structure> wanted, BlockPos from, int radius, boolean isNew) {
		return found != null && found.getSecond().value() instanceof ColoryStructure colory ? found.mapFirst(start -> colory.findMiddle(level, start)) : found;
	}
}
