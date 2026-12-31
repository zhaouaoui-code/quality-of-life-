package qualityoflife.shroom;

import java.util.Map;
import java.util.Optional;

import com.google.common.collect.MapMaker;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import org.jspecify.annotations.Nullable;

/** One hut for each mushroom island. The game asks for it in many chunks, and {@link HutSites} chooses the only one that gets it. */
public class MushroomHutStructure extends Structure {
	public static final MapCodec<MushroomHutStructure> CODEC = simpleCodec(MushroomHutStructure::new);

	/** The door is the way out, so there should be ground in front of it. This many blocks away from the middle. */
	private static final int DOORSTEP = 12;

	/** What is known about each world. The keys are weak, so that closed worlds are forgotten. */
	private final Map<RandomState, HutSites> sites = new MapMaker().weakKeys().makeMap();

	public MushroomHutStructure(StructureSettings settings) {
		super(settings);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		ChunkPos chunk = context.chunkPos();
		int x = chunk.getMiddleBlockX();
		int z = chunk.getMiddleBlockZ();
		int seaLevel = context.chunkGenerator().getSeaLevel();

		// Almost everywhere the search ends here.
		if (!context.validBiome().test(context.biomeResolver().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(seaLevel), QuartPos.fromBlock(z)))) {
			return Optional.empty();
		}

		RandomSpreadStructurePlacement placement = isAskedByHand(context) ? null : findPlacement(context);
		HutSites.Site site;

		if (placement == null) {
			int floor = Math.max(height(context, x, z), Math.max(seaLevel, context.heightAccessor().getMinY() + 1));
			site = height(context, x, z) >= context.heightAccessor().getMinY() && fits(context, floor) ? new HutSites.Site(x, floor, z) : null;
		} else {
			site = sites.computeIfAbsent(context.randomState(), world -> new HutSites()).find(chunk.x(), chunk.z(), () -> new Land(context, placement));
		}

		if (site == null) {
			return Optional.empty();
		}

		BlockPos middle = new BlockPos(site.x(), site.floor(), site.z());
		return Optional.of(new GenerationStub(middle, pieces -> pieces.addPiece(
				new MushroomHutPiece(context.structureTemplateManager(), middle, chooseSide(context, middle)))));
	}

	/** The place command allows every biome. Then the hut is built right here, no matter whether the island has one. */
	private boolean isAskedByHand(GenerationContext context) {
		return context.registryAccess().lookupOrThrow(Registries.BIOME).listElements().anyMatch(biome -> !biomes().contains(biome) && context.validBiome().test(biome));
	}

	/** Tells in which chunks the game asks for this structure. Data packs can change it. */
	private @Nullable RandomSpreadStructurePlacement findPlacement(GenerationContext context) {
		return context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements()
				.filter(set -> set.value().structures().stream().anyMatch(entry -> entry.structure().value() == this))
				.map(set -> set.value().placement())
				.filter(RandomSpreadStructurePlacement.class::isInstance)
				.map(RandomSpreadStructurePlacement.class::cast)
				.findFirst().orElse(null);
	}

	/** A random side for the door, but not towards the water or a slope if there is a better one. */
	private static Rotation chooseSide(GenerationContext context, BlockPos middle) {
		Rotation best = Rotation.NONE;
		int least = Integer.MAX_VALUE;

		for (Rotation rotation : Rotation.getShuffled(context.random())) {
			BlockPos doorstep = middle.relative(MushroomHutPiece.doorSide(rotation), DOORSTEP);
			int step = Math.abs(height(context, doorstep.getX(), doorstep.getZ()) - middle.getY());

			if (step < least) {
				best = rotation;
				least = step;
			}

			if (step <= 1) {
				break;
			}
		}

		return best;
	}

	private static int height(GenerationContext context, int x, int z) {
		return context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
	}

	private static boolean fits(GenerationContext context, int floor) {
		return floor > context.heightAccessor().getMinY() && floor + MushroomHutPiece.HEIGHT <= context.heightAccessor().getMaxY();
	}

	@Override
	public StructureType<?> type() {
		return Shrooms.MUSHROOM_HUT;
	}

	/** The world as the generator would build it. Nothing here loads or needs a chunk. */
	private final class Land implements HutSites.Land {
		private final GenerationContext context;
		private final RandomSpreadStructurePlacement placement;
		private final BiomeResolver biomes;
		private final int seaLevel;

		private Land(GenerationContext context, RandomSpreadStructurePlacement placement) {
			this.context = context;
			this.placement = placement;
			// The one of the context is made for the surroundings of a single chunk.
			biomes = context.biomeSource().createUncachedResolver(context.randomState());
			seaLevel = context.chunkGenerator().getSeaLevel();
		}

		private boolean isRight(int x, int y, int z) {
			return biomes().contains(biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z)));
		}

		@Override
		public boolean isIsland(int chunkX, int chunkZ) {
			return isRight(chunkX * 16 + 8, seaLevel, chunkZ * 16 + 8);
		}

		@Override
		public boolean isStart(int chunkX, int chunkZ) {
			ChunkPos start = placement.getPotentialStructureChunk(context.seed(), chunkX, chunkZ);
			return start.x() == chunkX && start.z() == chunkZ && placement.applyAdditionalChunkRestrictions(chunkX, chunkZ, context.seed());
		}

		@Override
		public int height(int x, int z) {
			return MushroomHutStructure.height(context, x, z);
		}

		@Override
		public int dryHeight() {
			return seaLevel;
		}

		@Override
		public boolean fits(int x, int floor, int z) {
			return MushroomHutStructure.fits(context, floor) && isRight(x, floor, z);
		}
	}
}
