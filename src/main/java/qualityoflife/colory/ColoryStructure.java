package qualityoflife.colory;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.collect.MapMaker;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import org.jspecify.annotations.Nullable;

import qualityoflife.building.Findable;

/** A small dome in the wall of a large cave. The game asks for one here and there, and it comes to the best wall around that place. */
public class ColoryStructure extends Structure implements Findable {
	public static final MapCodec<ColoryStructure> CODEC = simpleCodec(ColoryStructure::new);

	/** So far to each side of the chunk in which it starts it looks for a wall, in blocks. The distance between two such chunks keeps two of them at least 300 blocks apart. */
	private static final int REACH = 48;
	private static final int LOWEST = -50;
	/** Except for ferrite caves, which are high up in mountains. */
	private static final int HIGHEST = 50;
	/** There is at least so much above the cave that it isn't just a dent in the ground. */
	private static final int ROOF = 12;
	/** So far around it there are no springs, lakes, geodes, fossils and monster rooms, and above it even further. */
	private static final int SURROUNDINGS = 24;
	private static final int ABOVE = 40;
	/** To look for a wall takes about half a second, and the game asks several times for the same one. */
	private static final int MAX_KNOWN = 64;
	/** Two of three places have one. So none in so many of them comes about once in a hundred thousand times, and even a slow computer looks at all of them in less than half a minute. */
	private static final int PATIENCE = 12;

	/** What was found in each world. The keys are weak, so that closed worlds are forgotten. */
	private final Map<RandomState, Cache<ChunkPos, Optional<Place>>> known = new MapMaker().weakKeys().makeMap();

	/** One that fits into the land. */
	private record Place(ColorySites.Site site, ColoryModel model, long seed) {
		private BlockPos middle() {
			return new BlockPos(site.x(), site.y(), site.z());
		}
	}

	public ColoryStructure(StructureSettings settings) {
		super(settings);
	}

	@Override
	public int biomeHeight(ChunkGenerator generator, LevelHeightAccessor height) {
		return 0;
	}

	@Override
	public int reach() {
		return REACH / 16 + 1;
	}

	@Override
	public int patience() {
		return PATIENCE;
	}

	@Override
	public BlockPos middle(StructureStart start) {
		return ColoryPiece.of(start).middle();
	}

	/** @param pos anywhere in the chunk in which it starts */
	public BlockPos findMiddle(ServerLevel level, BlockPos pos) {
		StructureStart start = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(this);
		return start != null && start.isValid() ? middle(start) : pos;
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		if (!(context.chunkGenerator() instanceof NoiseBasedChunkGenerator generator)) {
			return Optional.empty();
		}

		try {
			return known.computeIfAbsent(context.randomState(), world -> CacheBuilder.newBuilder().maximumSize(MAX_KNOWN).build())
					.get(context.chunkPos(), () -> Optional.ofNullable(find(context, generator)))
					.map(place -> new GenerationStub(place.middle(), pieces -> pieces.addPiece(new ColoryPiece(place.model, place.middle(), place.site.turn(), place.seed))));
		} catch (ExecutionException problem) {
			throw new IllegalStateException(problem);
		}
	}

	private static @Nullable Place find(GenerationContext context, NoiseBasedChunkGenerator generator) {
		long seed = context.random().nextLong();
		ChunkPos chunk = context.chunkPos();
		LandAhead land = new LandAhead(context, generator);
		BoundingBox low = new BoundingBox(chunk.getMiddleBlockX() - REACH, LOWEST, chunk.getMiddleBlockZ() - REACH, chunk.getMiddleBlockX() + REACH, HIGHEST, chunk.getMiddleBlockZ() + REACH);
		BoundingBox middles = low.encapsulate(new BlockPos(low.minX(), land.highestFerriteCave(low, HIGHEST), low.minZ()));
		ColoryLand around = land.roughly(surroundings(middles));

		for (ColorySites.Site rough : new ColorySites(around, seed).find(middles.minX(), middles.minY(), middles.minZ(), middles.maxX(), middles.maxY(), middles.maxZ())) {
			ColoryLand exact = land.exactly(surroundings(new BoundingBox(new BlockPos(rough.x(), rough.y(), rough.z())).inflatedBy(2)));
			ColorySites.Site site = ColorySites.isDry(exact, rough) ? new ColorySites(exact, seed).again(rough).orElse(null) : null;

			if (site == null || !ColorySites.isDry(exact, site) || !isGood(land, site)) {
				continue;
			}

			ColoryModel model = ColoryModel.make(seed, (x, y, z) -> exact.at(site.x() + x, site.y() + y, site.z() + z), site.wayX(), site.wayZ());

			if (model != null) {
				return new Place(site, model, seed);
			}
		}

		return null;
	}

	/** What one has to know about the land to judge the places in this box. */
	private static BoundingBox surroundings(BoundingBox middles) {
		return new BoundingBox(middles.minX() - ColorySites.SURROUNDINGS, middles.minY() - ColorySites.BELOW, middles.minZ() - ColorySites.SURROUNDINGS,
				middles.maxX() + ColorySites.SURROUNDINGS, middles.maxY() + ColorySites.ABOVE, middles.maxZ() + ColorySites.SURROUNDINGS);
	}

	/** Below the ground, not in the deep dark, and with nothing else in the same cave. */
	private static boolean isGood(LandAhead land, ColorySites.Site site) {
		if (site.y() > HIGHEST && !land.isInFerriteCave(new BlockPos(site.x(ColorySites.DEEP / 2.0, 0), site.y() + 2, site.z(ColorySites.DEEP / 2.0, 0)))) {
			return false;
		}

		for (int deep = 0; deep <= ColorySites.DEEP; deep += ColorySites.DEEP / 2) {
			if (land.ground(site.x(deep, 0), site.z(deep, 0)) < site.y() + ROOF || land.biome(site.x(deep, 0), site.y(), site.z(deep, 0)).is(Biomes.DEEP_DARK)) {
				return false;
			}
		}

		BlockPos front = new BlockPos(site.x(ColorySites.DEEP, 0), site.y(), site.z(ColorySites.DEEP, 0));
		BoundingBox dome = new BoundingBox(site.x(), site.y(), site.z(), site.x(), site.y(), site.z()).inflatedBy(ColoryModel.RADIUS);
		return !land.hasStructure(dome.encapsulate(new BoundingBox(front).inflatedBy(3)));
	}

	/** Its neighbors have to know about it, see {@link #isNear}. And whatever grows there in the end, each of them puts right what it did to the wall. */
	@Override
	public BoundingBox adjustBoundingBox(BoundingBox box) {
		return super.adjustBoundingBox(box).inflatedBy(SURROUNDINGS);
	}

	@Override
	public void afterPlace(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, PiecesContainer pieces) {
		((ColoryPiece) pieces.pieces().getFirst()).build(level, chunk);
	}

	/** Whether there is a Colory so near to this place that water or lava could run to it, or a geode cut into it. */
	public static boolean isNear(WorldGenLevel level, BlockPos pos) {
		Structure colory = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(Colory.KEY).map(Holder::value).orElse(null);

		if (colory == null || level.getChunk(pos).getReferencesForStructure(colory).isEmpty()) {
			return false;
		}

		StructureManager structures = level.getLevel().structureManager();
		return (level instanceof WorldGenRegion region ? structures.forWorldGenRegion(region) : structures).startsForStructure(pos.getX() >> 4, pos.getZ() >> 4, colory).stream()
				.map(start -> ColoryPiece.of(start).getBoundingBox()).anyMatch(box -> box.inflatedBy(SURROUNDINGS, SURROUNDINGS, SURROUNDINGS).encapsulate(box.moved(0, ABOVE, 0)).isInside(pos));
	}

	@Override
	public StructureType<?> type() {
		return Colory.TYPE;
	}
}
