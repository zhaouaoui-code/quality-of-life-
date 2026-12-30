package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.elemental.ElementalHome;

/** Lets grazes appear in woodland mansions, and waves in ocean monuments. */
@Mixin(ChunkGenerator.class)
abstract class ChunkGeneratorMixin {
	@ModifyReturnValue(method = "getMobsAt", at = @At("RETURN"))
	private WeightedList<SpawnerData> qualityOfLife$addElementals(WeightedList<SpawnerData> mobs, Level level, StructureManager structures, MobCategory category, BlockPos pos) {
		return category == MobCategory.MONSTER ? ElementalHome.addTo(mobs, structures, pos) : mobs;
	}
}
