package qualityoflife.building;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/** A structure of which {@link BuildingSearch} finds the nearest one. */
public interface Findable {
	/** At which height a chunk is asked for its biome, before anyone looks at the height of its ground. */
	int biomeHeight(ChunkGenerator generator, LevelHeightAccessor height);

	/** How many chunks away from the one that it starts in its middle may be. */
	int reach();

	BlockPos middle(StructureStart start);
}
