package qualityoflife.shroom;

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

import qualityoflife.QualityOfLife;

/**
 * Looks for the nearest mushroom hut, also where nobody has been yet.
 *
 * <p>The locate command of the game gives up after 6400 blocks, but the next mushroom island is often further away. This
 * search goes on for much longer. It only looks at the chunks in which the game asks for a hut, one in each square of 64
 * blocks. So it can't miss an island, and it neither loads nor builds anything for that.
 */
public final class HutSearch {
	private static final ResourceKey<Structure> HUT = ResourceKey.create(Registries.STRUCTURE, QualityOfLife.id("mushroom_hut"));

	/** How far it looks in each direction, in blocks. */
	private static final int RADIUS = 40000;
	/** In nanoseconds. The server waits meanwhile. The search is over much earlier unless there is hardly any hut. */
	private static final long TIME_LIMIT = 2_000_000_000L;
	/** A hut is never this many blocks away from the chunk that it starts in. {@link HutSites} allows 3 chunks. */
	private static final int REACH = 64;
	/** How far beyond the edge of the mushroom islands the biome is looked up as well, in the numbers of {@link Climate}. */
	private static final long MARGIN = 500L;

	private final RegistryAccess registries;
	private final ChunkGenerator generator;
	private final ChunkGeneratorStructureState state;
	private final StructureTemplateManager templates;
	private final LevelHeightAccessor height;
	private final WorldBorder border;

	private final Holder<Structure> hut;
	private final @Nullable RandomSpreadStructurePlacement placement;
	private final Climate.Sampler climate;
	private final BiomeResolver biomes;
	/** There are no mushroom islands where the continentalness is higher than this. */
	private final long coast;

	/**
	 * What a search found.
	 *
	 * @param hut the nearest hut, or null if there is none
	 * @param radius how far away one would have been noticed, in blocks
	 */
	public record Result(@Nullable StructureStart hut, int radius) {
	}

	public HutSearch(RegistryAccess registries, ChunkGenerator generator, ChunkGeneratorStructureState state, StructureTemplateManager templates,
			LevelHeightAccessor height, WorldBorder border) {
		this.registries = registries;
		this.generator = generator;
		this.state = state;
		this.templates = templates;
		this.height = height;
		this.border = border;
		hut = registries.lookupOrThrow(Registries.STRUCTURE).getOrThrow(HUT);
		placement = state.getPlacementsForStructure(hut).stream().filter(RandomSpreadStructurePlacement.class::isInstance)
				.map(RandomSpreadStructurePlacement.class::cast).findFirst().orElse(null);
		climate = state.randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		biomes = generator.getBiomeSource().createResolver(climate);
		coast = findCoast(generator.getBiomeSource()).orElse(Long.MAX_VALUE);
	}

	public static HutSearch in(ServerLevel level) {
		ServerChunkCache chunks = level.getChunkSource();
		return new HutSearch(level.registryAccess(), chunks.getGenerator(), chunks.getGeneratorState(), level.getStructureTemplateManager(), level, level.getWorldBorder());
	}

	/** Whether there can be huts at all in this world. The game knows that already from the list of its biomes. */
	public boolean hasIslands() {
		return placement != null;
	}

	/**
	 * The nearest hut inside the world border that passes, ring by ring around this place. Its height does not matter. The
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
		PriorityQueue<Found> huts = new PriorityQueue<>(Comparator.comparingDouble(Found::distance));

		for (int ring = 0; ; ring++) {
			// All huts of this ring and those behind it are at least this far away.
			int nearest = (ring - 1) * cell - REACH;
			boolean isOver = nearest >= radius || System.nanoTime() > end;

			while (!huts.isEmpty() && (isOver || huts.peek().distance <= nearest)) {
				StructureStart start = huts.poll().start;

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

					if (start != null && border.isWithinBounds(middle(start))) {
						BlockPos middle = middle(start);
						huts.add(new Found(start, Math.hypot(middle.getX() - from.getX(), middle.getZ() - from.getZ())));
					}
				}
			}
		}
	}

	/** The middle of the floor of a hut. */
	public static BlockPos middle(StructureStart hut) {
		return ((MushroomHutPiece) hut.getPieces().getFirst()).middle();
	}

	private double distanceToFarthestEdge(BlockPos from) {
		return Math.max(Mth.absMax(border.getMinX() - from.getX(), border.getMaxX() - from.getX()), Mth.absMax(border.getMinZ() - from.getZ(), border.getMaxZ() - from.getZ()));
	}

	/** The hut that starts in this square, if there is one. It is the same one that the game builds there. */
	private @Nullable StructureStart findIn(int cellX, int cellZ) {
		long seed = state.getLevelSeed();
		ChunkPos chunk = placement.getPotentialStructureChunk(seed, cellX * placement.spacing(), cellZ * placement.spacing());

		if (!isIsland(chunk) || !placement.isStructureChunk(state, chunk.x(), chunk.z())) {
			return null;
		}

		StructureStart start = hut.value().generate(hut, Level.OVERWORLD, registries, generator, generator.getBiomeSource(), climate, state.randomState(),
				templates, seed, chunk, 0, height, hut.value().biomes()::contains);
		return start.isValid() ? start : null;
	}

	/** The first question that {@link MushroomHutStructure} asks as well. Nearly everywhere the answer is no. */
	private boolean isIsland(ChunkPos chunk) {
		int x = chunk.getMiddleBlockX();
		int y = generator.getSeaLevel();
		int z = chunk.getMiddleBlockZ();

		if (coast != Long.MAX_VALUE && Climate.quantizeCoord(climate.continentalness().sampleValue(x, QuartPos.toBlock(QuartPos.fromBlock(y)), z)) > coast) {
			return false;
		}

		return hut.value().biomes().contains(biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z)));
	}

	/**
	 * Mushroom islands lie where the continentalness is lowest. To ask for this number alone is several times faster than to
	 * ask for the biome. Empty if the biomes of this world are not those of a list that the game knows.
	 */
	private OptionalLong findCoast(BiomeSource source) {
		if (!(source instanceof MultiNoiseBiomeSource noise)) {
			return OptionalLong.empty();
		}

		OptionalLong highest = registries.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).listElements().filter(list -> noise.stable(list.key()))
				.flatMap(list -> list.value().parameters().values().stream()).filter(place -> hut.value().biomes().contains(place.getSecond()))
				.mapToLong(place -> place.getFirst().continentalness().max()).max();
		return highest.isPresent() ? OptionalLong.of(highest.getAsLong() + MARGIN) : highest;
	}
}
