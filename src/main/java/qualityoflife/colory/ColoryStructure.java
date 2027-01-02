package qualityoflife.colory;

import java.util.List;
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

	/** What was found in each world. The keys are weak, so that closed worlds are forgotten. */
	private final Map<RandomState, Cache<ChunkPos, Optional<Place>>> known = new MapMaker().weakKeys().makeMap();

	/** One that fits into the land. */
	record Place(ColorySites.Site site, ColoryModel model, long seed) {
		BlockPos middle() {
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
	public boolean isSlow() {
		return true;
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

	static @Nullable Place find(GenerationContext context, NoiseBasedChunkGenerator generator) {
		long seed = context.random().nextLong();
		ChunkPos chunk = context.chunkPos();

		try (LandAhead land = new LandAhead(context, generator, new BoundingBox(chunk.getMiddleBlockX() - REACH, LOWEST, chunk.getMiddleBlockZ() - REACH, chunk.getMiddleBlockX() + REACH, HIGHEST, chunk.getMiddleBlockZ() + REACH))) {
			Rooms rooms = new Rooms(land);
			List<ColorySites.Site> sites = Clock.time("new 5 sites far", () -> rooms.findSites(seed));

			for (boolean isLast : new boolean[] {false, true}) {
				for (ColorySites.Site far : sites) {
					if (Clock.time("new 50 takes long", () -> land.others().takesLong(surroundings(far))) == isLast) {
						Clock.count("looked at " + isLast, 1);
						Place place = look(land, rooms, far, seed);

						if (place != null) {
							Clock.count("found at " + isLast, 1);
							return place;
						}
					}
				}
			}
		}

		return null;
	}

	/** Asks what is quickly known first. */
	static @Nullable Place look(LandAhead land, Rooms rooms, ColorySites.Site far, long seed) {
		if (isTooHigh(land, far) || !Clock.time("new 6 dry far", () -> rooms.isDry(far))) {
			Clock.count("no 1: wet far", 1);
			return null;
		}
		if (!Clock.time("new 7 ground far", () -> isBelowGround(land, far, 0))) {
			Clock.count("no 2: ground far", 1);
			return null;
		}

		LandAhead.Box box = Clock.time("new 8 box", () -> land.new Box(ColorySites.around(far)));
		ColorySites sites = new ColorySites(box);
		ColorySites.Site near = Clock.time("new 9 near", () -> sites.find(far).orElse(null));

		if (near == null || !land.middles().isInside(near.x(), near.y(), near.z())) {
			Clock.count("no 3: near", 1);
			return null;
		}
		Clock.count("moved by " + (Math.abs(near.x() - far.x()) + Math.abs(near.z() - far.z())) / 2, 1);
		Clock.count("moved up by " + Math.abs(near.y() - far.y()), 1);

		box.flood();
		if (!Clock.time("new 91 dry", () -> ColorySites.isDry(box, near))) {
			Clock.count("no 4: wet", 1);
			return null;
		}

		box.carve();
		ColorySites.Site site = Clock.time("new 94 again", () -> sites.again(near).orElse(null));

		if (site == null || !ColorySites.isDry(box, site) || isTooHigh(land, site)) {
			Clock.count("no 6: tunnels", 1);
			return null;
		}
		if (!Clock.time("new 95 ground", () -> isBelowGround(land, site, 0) && isBelowGround(land, site, ColorySites.DEEP / 2) && isBelowGround(land, site, ColorySites.DEEP))) {
			Clock.count("no 7: ground", 1);
			return null;
		}

		ColoryModel model = Clock.time("new 96 model", () -> ColoryModel.make(seed, (x, y, z) -> box.at(site.x() + x, site.y() + y, site.z() + z), site.wayX(), site.wayZ()));
		Clock.count("no 9: model", model == null ? 1 : 0);
		// To ask for other structures takes longest.
		boolean isFree = model != null && !Clock.time("new 97 structures", () -> land.others().isNear(surroundings(site)));
		Clock.count("no 99: structure", model != null && !isFree ? 1 : 0);
		return isFree ? new Place(site, model, seed) : null;
	}

	/** Whether it is deep enough so far in front of it, and not in the deep dark. */
	private static boolean isBelowGround(LandAhead land, ColorySites.Site site, int deep) {
		int x = site.x(deep, 0);
		int z = site.z(deep, 0);
		return !land.biome(x, site.y(), z).is(Biomes.DEEP_DARK) && land.ground(x, z) >= site.y() + ROOF;
	}

	/** Only ferrite caves are higher up. */
	private static boolean isTooHigh(LandAhead land, ColorySites.Site site) {
		return site.y() > HIGHEST && !land.isInFerriteCave(new BlockPos(site.x(ColorySites.DEEP / 2.0, 0), site.y() + 2, site.z(ColorySites.DEEP / 2.0, 0)));
	}

	/** Where nothing else may be: itself and the cave in front of it. */
	private static BoundingBox surroundings(ColorySites.Site site) {
		BlockPos front = new BlockPos(site.x(ColorySites.DEEP, 0), site.y(), site.z(ColorySites.DEEP, 0));
		BoundingBox dome = new BoundingBox(site.x(), site.y(), site.z(), site.x(), site.y(), site.z()).inflatedBy(ColoryModel.RADIUS);
		return dome.encapsulate(new BoundingBox(front).inflatedBy(3));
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
