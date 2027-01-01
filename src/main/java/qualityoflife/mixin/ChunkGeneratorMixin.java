package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.corn.CornMazeStructure;
import qualityoflife.elemental.ElementalHome;

/** Lets grazes appear in woodland mansions, and waves in ocean monuments. Corn mazes are found where they are and not where their village starts. */
@Mixin(ChunkGenerator.class)
abstract class ChunkGeneratorMixin {
	@ModifyReturnValue(method = "getMobsAt", at = @At("RETURN"))
	private WeightedList<SpawnerData> qualityOfLife$addElementals(WeightedList<SpawnerData> mobs, Level level, StructureManager structures, MobCategory category, BlockPos pos) {
		return category == MobCategory.MONSTER ? ElementalHome.addTo(mobs, structures, pos) : mobs;
	}

	@ModifyReturnValue(method = "findNearestMapStructure", at = @At("RETURN"))
	private @Nullable Pair<BlockPos, Holder<Structure>> qualityOfLife$findMaze(@Nullable Pair<BlockPos, Holder<Structure>> found, ServerLevel level, HolderSet<Structure> wanted, BlockPos from, int radius, boolean isNew) {
		return found != null && found.getSecond().value() instanceof CornMazeStructure maze ? found.mapFirst(chunk -> maze.findMiddle(level, chunk)) : found;
	}
}
