package qualityoflife.building;

import java.util.Optional;

import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;

/** A structure that is a single building. */
public abstract class BuildingStructure extends Structure {
	protected BuildingStructure(StructureSettings settings) {
		super(settings);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		ChunkPos chunk = context.chunkPos();
		int y = biomeHeight(context.chunkGenerator(), context.heightAccessor());

		// Almost everywhere the search ends here.
		if (!context.validBiome().test(context.biomeResolver().getNoiseBiome(QuartPos.fromBlock(chunk.getMiddleBlockX()), QuartPos.fromBlock(y), QuartPos.fromBlock(chunk.getMiddleBlockZ())))) {
			return Optional.empty();
		}

		return findPlace(context).map(piece -> new GenerationStub(piece.middle(), pieces -> pieces.addPiece(piece)));
	}

	/** At which height a chunk is asked for its biome, before anyone looks at the height of its ground. */
	protected abstract int biomeHeight(ChunkGenerator generator, LevelHeightAccessor height);

	/** How many chunks away from the one that it starts in the building may stand. */
	protected abstract int reach();

	/** The building that starts in this chunk, if there is a place for it. */
	protected abstract Optional<? extends BuildingPiece> findPlace(GenerationContext context);

	/** The place command allows every biome. Then the building has to be right here. */
	protected boolean isAskedByHand(GenerationContext context) {
		return context.registryAccess().lookupOrThrow(Registries.BIOME).listElements().anyMatch(biome -> !biomes().contains(biome) && context.validBiome().test(biome));
	}

	/** How high the topmost solid block is, or would be without any structures. */
	protected static int height(GenerationContext context, int x, int z) {
		return context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
	}
}
