package qualityoflife.building;

import java.util.Comparator;
import java.util.OptionalLong;
import java.util.PriorityQueue;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;

/**
 * Looks for the nearest building of a kind, also where nobody has been yet.
 *
 * <p>The locate command of the game gives up after 6400 blocks, but the next mushroom island is often further away. This
 * search goes on for much longer. It only looks at the chunks in which the game asks for a building, for the mushroom huts one
 * in each square of 64 blocks. So it can't miss an island, and it neither loads nor builds anything for that.
 */
public final class BuildingSearch {
	/** How far it looks in each direction, in blocks. */
	private static final int RADIUS = 40000;
	/** In nanoseconds. The server waits meanwhile. The search is over much earlier unless there is hardly any building. */
	private static final long TIME_LIMIT = 2_000_000_000L;
	/** A building is never this many blocks away from the chunk that it starts in. Mushroom huts may be 3 chunks away. */
	private static final int REACH = 64;
	/** How far beyond the edge of the right biomes the biome is looked up as well, in the numbers of {@link Climate}. */
	private static final long MARGIN = 500L;

	private final RegistryAccess registries;
	private final ChunkGenerator generator;
	private final ChunkGeneratorStructureState state;
	private final StructureTemplateManager templates;
	private final LevelHeightAccessor height;
	private final WorldBorder border;

	private final Holder<Structure> building;
	private final @Nullable RandomSpreadStructurePlacement placement;
	private final Climate.Sampler climate;
	private final BiomeResolver biomes;
	/** The right biomes are nowhere where the continentalness is higher than this. */
	private final long coast;

	/**
	 * What a search found.
	 *
	 * @param start the nearest building, or null if there is none
	 * @param radius how far away one would have been noticed, in blocks
	 */
	public record Result(@Nullable StructureStart start, int radius) {
	}

	public BuildingSearch(ResourceKey<Structure> key, RegistryAccess registries, ChunkGenerator generator, ChunkGeneratorStructureState state, StructureTemplateManager templates,
			LevelHeightAccessor height, WorldBorder border) {
		this.registries = registries;
		this.generator = generator;
		this.state = state;
		this.templates = templates;
		this.height = height;
		this.border = border;
		building = registries.lookupOrThrow(Registries.STRUCTURE).getOrThrow(key);
		placement = state.getPlacementsForStructure(building).stream().filter(RandomSpreadStructurePlacement.class::isInstance)
				.map(RandomSpreadStructurePlacement.class::cast).findFirst().orElse(null);
		climate = state.randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		biomes = generator.getBiomeSource().createResolver(climate);
		coast = findCoast(generator.getBiomeSource()).orElse(Long.MAX_VALUE);
	}

	public static BuildingSearch in(ServerLevel level, ResourceKey<Structure> key) {
		ServerChunkCache chunks = level.getChunkSource();
		return new BuildingSearch(key, level.registryAccess(), chunks.getGenerator(), chunks.getGeneratorState(), level.getStructureTemplateManager(), level, level.getWorldBorder());
	}

	/** Whether there can be such buildings at all in this world. The game knows that already from the list of its biomes. */
	public boolean isPossible() {
		return placement != null;
	}

	/**
	 * The nearest building inside the world border that passes, ring by ring around this place. Its height does not matter. The
	 * nearest ones are asked first, and none after the first that passes, because that can mean to load its chunks.
	 */
	public Result find(BlockPos from, Predicate<StructureStart> condition) {
		record Found(StructureStart start, double distance) {
		}

		if (placement == null) {
			return new Result(null, 0);
		}

		long end = System.nanoTime() + TIME_LIMIT;
		int cell = placement.spacing() * 16;
		int cellX = Math.floorDiv(from.getX(), cell);
		int cellZ = Math.floorDiv(from.getZ(), cell);
		double radius = Math.min(RADIUS, distanceToFarthestEdge(from));
		PriorityQueue<Found> buildings = new PriorityQueue<>(Comparator.comparingDouble(Found::distance));

		for (int ring = 0; ; ring++) {
			// All buildings of this ring and those behind it are at least this far away.
			int nearest = (ring - 1) * cell - REACH;
			boolean isOver = nearest >= radius || System.nanoTime() > end;

			while (!buildings.isEmpty() && (isOver || buildings.peek().distance <= nearest)) {
				StructureStart start = buildings.poll().start;

				if (condition.test(start)) {
					return new Result(start, nearest);
				}
			}

			if (isOver) {
				return new Result(null, Math.max(0, nearest));
			}

			for (int x = -ring; x <= ring; x++) {
				// Only the edge of the square. The rest was there before.
				for (int z = -ring; z <= ring; z += Math.abs(x) == ring ? 1 : 2 * ring) {
					StructureStart start = findIn(cellX + x, cellZ + z);

					if (start != null && border.isWithinBounds(BuildingPiece.of(start).middle())) {
						BlockPos middle = BuildingPiece.of(start).middle();
						buildings.add(new Found(start, Math.hypot(middle.getX() - from.getX(), middle.getZ() - from.getZ())));
					}
				}
			}
		}
	}

	private double distanceToFarthestEdge(BlockPos from) {
		return Math.max(Mth.absMax(border.getMinX() - from.getX(), border.getMaxX() - from.getX()), Mth.absMax(border.getMinZ() - from.getZ(), border.getMaxZ() - from.getZ()));
	}

	/** The building that starts in this square, if there is one. It is the same one that the game builds there. */
	private @Nullable StructureStart findIn(int cellX, int cellZ) {
		long seed = state.getLevelSeed();
		ChunkPos chunk = placement.getPotentialStructureChunk(seed, cellX * placement.spacing(), cellZ * placement.spacing());

		if (!hasRightBiome(chunk) || !placement.isStructureChunk(state, chunk.x(), chunk.z())) {
			return null;
		}

		StructureStart start = building.value().generate(building, Level.OVERWORLD, registries, generator, generator.getBiomeSource(), climate, state.randomState(),
				templates, seed, chunk, 0, height, building.value().biomes()::contains);
		return start.isValid() ? start : null;
	}

	/** The first question that {@link BuildingStructure} asks as well. Nearly everywhere the answer is no. */
	private boolean hasRightBiome(ChunkPos chunk) {
		int x = chunk.getMiddleBlockX();
		int y = ((BuildingStructure) building.value()).biomeHeight(generator, height);
		int z = chunk.getMiddleBlockZ();

		if (coast != Long.MAX_VALUE && Climate.quantizeCoord(climate.continentalness().sampleValue(x, QuartPos.toBlock(QuartPos.fromBlock(y)), z)) > coast) {
			return false;
		}

		return building.value().biomes().contains(biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z)));
	}

	/**
	 * Mushroom islands lie where the continentalness is lowest. To ask for this number alone is several times faster than to
	 * ask for the biome. Other biomes are nearly everywhere, and then it doesn't matter. Empty if the biomes of this world are not those of a list that the game knows.
	 */
	private OptionalLong findCoast(BiomeSource source) {
		if (!(source instanceof MultiNoiseBiomeSource noise)) {
			return OptionalLong.empty();
		}

		OptionalLong highest = registries.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).listElements().filter(list -> noise.stable(list.key()))
				.flatMap(list -> list.value().parameters().values().stream()).filter(place -> building.value().biomes().contains(place.getSecond()))
				.mapToLong(place -> place.getFirst().continentalness().max()).max();
		return highest.isPresent() ? OptionalLong.of(highest.getAsLong() + MARGIN) : highest;
	}
}
