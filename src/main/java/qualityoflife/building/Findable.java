package qualityoflife.building;

import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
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

	/**
	 * Whether there can be one that starts in this chunk. Most of them need the right biome right there.
	 *
	 * @param square the sides of the squares in which the game asks once, in chunks
	 */
	default boolean isPossible(ChunkPos start, int square, Predicate<ChunkPos> isRightBiome) {
		return isRightBiome.test(start);
	}

	/** Whether it takes long to work out a single place, and many of them have to be asked. Then the search works out several at the same time, and doesn't give up after the first few. */
	default boolean isSlow() {
		return false;
	}
}
