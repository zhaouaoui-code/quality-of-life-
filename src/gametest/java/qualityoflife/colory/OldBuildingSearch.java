package qualityoflife.colory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.PriorityQueue;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import qualityoflife.building.Findable;
import qualityoflife.building.BuildingStructure;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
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
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;

/**
 * Looks for the nearest building of a kind, also where nobody has been yet.
 *
 * <p>The locate command of the game gives up after 6400 blocks, but the next mushroom island is often further away. This
 * search goes on for much longer. It only looks at the chunks in which the game asks for a building, for the mushroom huts one
 * in each square of 64 blocks. So it can't miss an island, and it neither loads nor builds anything for that.
 *
 * <p>To work out whether there is a place for a building can take long, for a café in a savanna about 50 milliseconds, for a
 * Colory half a second. So it does that only for chunks that may have a nearer one than those that it knows, and never where
 * somebody was before.
 */
public final class OldBuildingSearch {
	/** How far it looks in each direction, in blocks. */
	private static final int RADIUS = 40000;
	/** In nanoseconds. The server waits meanwhile. The search is over much earlier unless there is hardly any building. It takes longer only for {@link Findable#isSlow slow} ones. */
	private static final long TIME_LIMIT = 2_000_000_000L;
	/** So many places of slow ones are worked out in any case. Wherever one is, the nearest Colory is among the first 15. */
	private static final int MIN_SLOW_PLACES = 24;
	private static final int AT_ONCE = 4;
	/** How far beyond the edge of the right biomes the biome is looked up as well, in the numbers of {@link Climate}. */
	private static final long MARGIN = 500L;

	private final RegistryAccess registries;
	private final ChunkGenerator generator;
	private final ChunkGeneratorStructureState state;
	private final StructureTemplateManager templates;
	private final LevelHeightAccessor height;
	private final WorldBorder border;
	private final Function<ChunkPos, @Nullable StructureStart> saved;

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

	/** @param saved what chunks say that are there already: the building that starts there, or an invalid one. Null if nobody was there yet. */
	public OldBuildingSearch(ResourceKey<Structure> key, RegistryAccess registries, ChunkGenerator generator, ChunkGeneratorStructureState state, StructureTemplateManager templates,
			LevelHeightAccessor height, WorldBorder border, Function<ChunkPos, @Nullable StructureStart> saved) {
		this.registries = registries;
		this.generator = generator;
		this.state = state;
		this.templates = templates;
		this.height = height;
		this.border = border;
		this.saved = saved;
		building = registries.lookupOrThrow(Registries.STRUCTURE).getOrThrow(key);
		placement = state.getPlacementsForStructure(building).stream().filter(RandomSpreadStructurePlacement.class::isInstance)
				.map(RandomSpreadStructurePlacement.class::cast).findFirst().orElse(null);
		climate = state.randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		biomes = generator.getBiomeSource().createResolver(climate);
		coast = findCoast(generator.getBiomeSource()).orElse(Long.MAX_VALUE);
	}

	public static OldBuildingSearch in(ServerLevel level, ResourceKey<Structure> key) {
		ServerChunkCache chunks = level.getChunkSource();
		return new OldBuildingSearch(key, level.registryAccess(), chunks.getGenerator(), chunks.getGeneratorState(), level.getStructureTemplateManager(), level, level.getWorldBorder(),
				chunk -> findSaved(level, key, chunk));
	}

	/** What the file of the world says about a chunk. To read only this takes far less time than to load the chunk. */
	public static @Nullable StructureStart findSaved(ServerLevel level, ResourceKey<Structure> key, ChunkPos chunk) {
		CollectFields fields = new CollectFields(new FieldSelector("structures", CompoundTag.TYPE, "starts"));
		level.getChunkSource().chunkScanner().scanChunk(chunk, fields).join();

		if (!(fields.getResult() instanceof CompoundTag tag)) {
			return null;
		}

		Optional<CompoundTag> start = tag.getCompoundOrEmpty("structures").getCompoundOrEmpty("starts").getCompound(key.identifier().toString());
		return start.map(saved -> StructureStart.loadStaticStart(StructurePieceSerializationContext.fromLevel(level), saved, level.getSeed())).orElse(StructureStart.INVALID_START);
	}

	/** Whether there can be such buildings at all in this world. The game knows that already from the list of its biomes. */
	public boolean isPossible() {
		return placement != null;
	}

	/**
	 * The nearest building inside the world border that passes, from this place. Its height does not matter. The nearest ones are
	 * asked first, and none after the first that passes, because that can mean to load its chunks.
	 */
	public Result find(BlockPos from, Predicate<StructureStart> condition) {
		/** A building, or a chunk that may have one which is at least this far away. */
		record Place(ChunkPos chunk, @Nullable StructureStart start, double distance) {
		}

		if (placement == null) {
			return new Result(null, 0);
		}

		long end = System.nanoTime() + TIME_LIMIT;
		int cell = placement.spacing() * 16;
		int reach = structure().reach() * 16;
		int cellX = Math.floorDiv(from.getX(), cell);
		int cellZ = Math.floorDiv(from.getZ(), cell);
		double radius = Math.min(RADIUS, distanceToFarthestEdge(from));
		PriorityQueue<Place> places = new PriorityQueue<>(Comparator.comparingDouble(Place::distance));
		int workedOut = 0;

		for (int ring = 0; ; ring++) {
			// All buildings of this ring and those behind it are at least this far away.
			int nearest = (ring - 1) * cell - reach;
			boolean isLast = nearest >= radius || isOver(end, workedOut);
			double known = nearest;

			while (!places.isEmpty() && (isLast || places.peek().distance <= nearest)) {
				Place place = places.poll();

				if (place.start != null) {
					if (condition.test(place.start)) {
						return new Result(place.start, nearest);
					}
				} else if (isOver(end, workedOut)) {
					isLast = true;
					known = Math.min(known, place.distance);
				} else {
					List<ChunkPos> chunks = new ArrayList<>(List.of(place.chunk));

					while (structure().isSlow() && chunks.size() < AT_ONCE && !places.isEmpty() && places.peek().start == null) {
						chunks.add(places.poll().chunk);
					}

					List<StructureStart> starts = new ArrayList<>();
					List<ChunkPos> unknown = new ArrayList<>();

					for (ChunkPos chunk : chunks) {
						StructureStart start = saved.apply(chunk);

						if (start == null) {
							unknown.add(chunk);
						} else {
							starts.add(start);
						}
					}

					workedOut += unknown.size();
					starts.addAll(unknown.parallelStream().map(this::workOut).toList());

					for (StructureStart start : starts) {
						if (start.isValid() && border.isWithinBounds(structure().middle(start))) {
							BlockPos middle = structure().middle(start);
							places.add(new Place(start.getChunkPos(), start, Math.hypot(middle.getX() - from.getX(), middle.getZ() - from.getZ())));
						}
					}
				}
			}

			if (isLast) {
				return new Result(null, (int) Math.max(0.0, known));
			}

			for (int x = -ring; x <= ring; x++) {
				// Only the edge of the square. The rest was there before.
				for (int z = -ring; z <= ring; z += Math.abs(x) == ring ? 1 : 2 * ring) {
					ChunkPos chunk = placement.getPotentialStructureChunk(state.getLevelSeed(), (cellX + x) * placement.spacing(), (cellZ + z) * placement.spacing());

					if (structure().isPossible(chunk, placement.spacing(), this::hasRightBiome) && placement.isStructureChunk(state, chunk.x(), chunk.z())) {
						places.add(new Place(chunk, null, Math.hypot(Math.max(0, Math.abs(chunk.getMiddleBlockX() - from.getX()) - reach), Math.max(0, Math.abs(chunk.getMiddleBlockZ() - from.getZ()) - reach))));
					}
				}
			}
		}
	}

	/** Chunks that are saved take next to no time, so they don't count as worked out. In old worlds there are many of them, and the first buildings are behind them. */
	private boolean isOver(long end, int workedOut) {
		return System.nanoTime() > end && (!structure().isSlow() || workedOut >= MIN_SLOW_PLACES);
	}

	private double distanceToFarthestEdge(BlockPos from) {
		return Math.max(Mth.absMax(border.getMinX() - from.getX(), border.getMaxX() - from.getX()), Mth.absMax(border.getMinZ() - from.getZ(), border.getMaxZ() - from.getZ()));
	}

	private Findable structure() {
		return (Findable) building.value();
	}

	/** The building that starts in this chunk. It is the same one that the game builds there. */
	private StructureStart workOut(ChunkPos chunk) {
		return building.value().generate(building, Level.OVERWORLD, registries, generator, generator.getBiomeSource(), climate, state.randomState(), templates, state.getLevelSeed(), chunk, 0, height,
				building.value().biomes()::contains);
	}

	/** The first question that {@link BuildingStructure} asks as well. Nearly everywhere the answer is no. */
	private boolean hasRightBiome(ChunkPos chunk) {
		int x = chunk.getMiddleBlockX();
		int y = structure().biomeHeight(generator, height);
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
