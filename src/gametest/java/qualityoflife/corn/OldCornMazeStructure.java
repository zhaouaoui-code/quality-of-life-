package qualityoflife.corn;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.google.common.collect.MapMaker;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.jspecify.annotations.Nullable;

import qualityoflife.building.Findable;

/**
 * Corn mazes stand beside villages of plains and forests. They start in the same chunk as the village. Nobody there knows yet where
 * its houses will be, but the game always comes to the same result, so this works out the village once more and looks for level land beside it.
 */
/** TEMPORARY: the search as it was, only to be measured and compared. */
public class OldCornMazeStructure extends Structure implements Findable {
	static long villageTime;
	static long heightTime;
	static int heightCount;
	static int placeCount;
	static int lookCount;
	static int neighborCount;
	static long biomeTime;
	static long neighborTime;
	static long placesTime;

	public static final MapCodec<OldCornMazeStructure> CODEC = simpleCodec(OldCornMazeStructure::new);

	private static final int SALT = 1120;
	/** From one place where the height of the land is looked at to the next. The game itself works it out for every fourth block and fills in the rest. */
	private static final int GRID = 4;
	/** How many of these places there are from the middle to each side of what belongs to a maze, and how many of them are below the maze itself. */
	private static final int REACH = 4;
	private static final int BELOW = CornMazePiece.HALF / GRID;
	/** How many blocks there are between the outer corn and the next house or path of the village. */
	private static final int GAP = CornMazePiece.STRIP + 1;
	/** And how many at most to the next house. */
	private static final int FURTHEST = 32;
	/** Smaller things of a village are wells, lamps and piles. */
	private static final int HOUSE = 5;
	/** How much the land below a maze may go up and down, and how far it may be from being smooth. */
	private static final int MAX_SLOPE = 5;
	private static final double MAX_BUMP = 1.5;
	/** How many blocks nearer a place may be that has one more step. */
	private static final int SLOPE_COST = 5;
	/** The game only builds what is so many chunks away from the one where it starts. */
	private static final int START_REACH = 8;
	/** How many chunks away everything else that stands on the ground has to be. */
	private static final int OTHER_DISTANCE = 3;
	/** How many chunks away other villages have to start, which reach up to 6 chunks far. */
	private static final int OTHER_VILLAGE = 8;
	/** How many blocks nearer a maze is to its own village than to any other. So the mazes of two villages never meet, wherever each of them stands. */
	private static final int NEARER = 52;
	/** Villages that start so many chunks away from its own are too far to matter for a maze. */
	private static final int NO_MATTER = 24;

	/** What is known about the chunks of each world that were asked, because to work out a village takes long. The keys are weak, so that closed worlds are forgotten. */
	private final Map<RandomState, Map<ChunkPos, Optional<CornMazePiece>>> mazes = new MapMaker().weakKeys().makeMap();

	public OldCornMazeStructure(StructureSettings settings) {
		super(settings);
	}

	/** High in the air, because there may be caves with a biome of their own below. */
	@Override
	public int biomeHeight(ChunkGenerator generator, LevelHeightAccessor height) {
		return height.getMaxY();
	}

	@Override
	public int reach() {
		return START_REACH;
	}

	@Override
	public BlockPos middle(StructureStart start) {
		return CornMazePiece.of(start).middle();
	}

	/** Where the maze stands that starts in the chunk of this block. The game itself only knows the chunk. */
	public BlockPos findMiddle(ServerLevel level, BlockPos pos) {
		StructureStart start = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(this);
		return start == null || !start.isValid() ? pos : middle(start);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		Optional<CornMazePiece> maze = isAskedByHand(context) ? Optional.of(new Search(context, List.of(), random(context)).buildHere())
				: mazes.computeIfAbsent(context.randomState(), world -> new ConcurrentHashMap<>()).computeIfAbsent(context.chunkPos(), chunk -> findMaze(context));
		return maze.map(piece -> new GenerationStub(piece.middle().atY(biomeHeight(context.chunkGenerator(), context.heightAccessor())), pieces -> pieces.addPiece(piece)));
	}

	/** Every village with level land beside it has one. That is about two of three. */
	Optional<CornMazePiece> findMaze(GenerationContext context) {
		long time = System.nanoTime();
		Optional<List<StructurePiece>> pieces = findVillage(context);
		villageTime += System.nanoTime() - time;
		return pieces.flatMap(village -> new Search(context, village, random(context)).find());
	}

	private static RandomSource random(GenerationContext context) {
		WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
		random.setLargeFeatureWithSalt(context.seed(), context.chunkPos().x(), context.chunkPos().z(), SALT);
		return random;
	}

	/** The place command allows every biome. Then the maze has to be right here. */
	private boolean isAskedByHand(GenerationContext context) {
		return context.registryAccess().lookupOrThrow(Registries.BIOME).listElements().anyMatch(biome -> !biomes().contains(biome) && context.validBiome().test(biome));
	}

	/** What the village of this chunk is made of, if there is one and it is of the right kind. The game throws the same dice to choose the kind. */
	static Optional<List<StructurePiece>> findVillage(GenerationContext context) {
		List<StructureSet.StructureSelectionEntry> kinds = new ArrayList<>(context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).get(BuiltinStructureSets.VILLAGES).map(set -> set.value().structures()).orElse(List.of()));
		WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
		random.setLargeFeatureSeed(context.seed(), context.chunkPos().x(), context.chunkPos().z());

		while (!kinds.isEmpty()) {
			int dice = kinds.size() == 1 ? 0 : random.nextInt(kinds.stream().mapToInt(StructureSet.StructureSelectionEntry::weight).sum());
			int chosen = 0;

			while ((dice -= kinds.get(chosen).weight()) >= 0) {
				chosen++;
			}

			Holder<Structure> kind = kinds.remove(chosen).structure();
			Optional<GenerationStub> village = kind.value().findValidGenerationPoint(new GenerationContext(context.registryAccess(), context.chunkGenerator(), context.biomeSource(), context.climateSampler(),
					context.randomState(), context.structureTemplateManager(), context.seed(), context.chunkPos(), context.heightAccessor(), kind.value().biomes()::contains));

			if (village.isPresent()) {
				return village.filter(stub -> kind.is(CornMaze.VILLAGES)).map(stub -> stub.getPiecesBuilder().build().pieces());
			}
		}

		return Optional.empty();
	}

	@Override
	public StructureType<?> type() {
		return CornMaze.STRUCTURE;
	}

	/** Looks for a place for one maze. */
	private final class Search {
		private final GenerationContext context;
		private final List<BoundingBox> village;
		private final List<BoundingBox> houses;
		private final List<ChunkPos> otherVillages;
		private final BiomeResolver biomes;
		private final RandomSource random;
		/** The topmost block of the land where somebody has already looked. */
		private final Map<Long, Integer> heights = new HashMap<>();

		/** The middle of a maze, and how far its outer corn is from the next house. */
		private record Place(int x, int z, int distance) {
			BoundingBox box() {
				return new BoundingBox(x - CornMazePiece.HALF, 0, z - CornMazePiece.HALF, x + CornMazePiece.HALF, 0, z + CornMazePiece.HALF);
			}
		}

		private record Land(Place place, double[][] smooth, double slope) {
			double cost() {
				return place.distance + SLOPE_COST * slope;
			}
		}

		private Search(GenerationContext context, List<StructurePiece> pieces, RandomSource random) {
			this.context = context;
			this.random = random;
			village = pieces.stream().map(StructurePiece::getBoundingBox).toList();
			houses = pieces.stream().filter(piece -> piece instanceof PoolElementStructurePiece part && part.getElement().getProjection() == StructureTemplatePool.Projection.RIGID)
					.map(StructurePiece::getBoundingBox).filter(box -> Math.min(box.getXSpan(), box.getZSpan()) >= HOUSE).toList();
			// To work them out as well would take long. It is enough that the game asks for one there.
			otherVillages = context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).get(BuiltinStructureSets.VILLAGES).stream().flatMap(set -> starts(set.value().placement(), context.chunkPos(), NO_MATTER))
					.filter(start -> !start.equals(context.chunkPos())).toList();
			// The one of the context is made for the surroundings of a single chunk.
			biomes = context.biomeSource().createUncachedResolver(context.randomState());
		}

		/** The one that is closest to a house, if the land there is not much steeper than elsewhere. */
		private Optional<CornMazePiece> find() {
			Land best = null;

			long start = System.nanoTime();
			List<Place> places = findPlaces();
			placesTime += System.nanoTime() - start;
			placeCount += places.size();

			for (Place place : places) {
				if (best != null && place.distance >= best.cost()) {
					break;
				}

				lookCount++;
				Land land = look(place);
				best = land != null && (best == null || land.cost() < best.cost()) ? land : best;
			}

			return Optional.ofNullable(best).map(this::build);
		}

		private CornMazePiece buildHere() {
			Place place = new Place(context.chunkPos().getMiddleBlockX(), context.chunkPos().getMiddleBlockZ(), 0);
			return build(new Land(place, smooth(place), 0.0));
		}

		/** All places beside the village that touch nothing of it or of another one, the nearest ones first. */
		private List<Place> findPlaces() {
			List<Place> places = new ArrayList<>();
			int middleX = context.chunkPos().getMiddleBlockX();
			int middleZ = context.chunkPos().getMiddleBlockZ();
			int reach = START_REACH * 16 - CornMazePiece.HALF - CornMazePiece.PLANTS;

			for (int x = middleX - reach; x <= middleX + reach; x += GRID) {
				for (int z = middleZ - reach; z <= middleZ + reach; z += GRID) {
					BoundingBox box = new Place(x, z, 0).box();
					int distance = houses.stream().mapToInt(house -> distance(box, house)).min().orElse(Integer.MAX_VALUE);

					if (distance <= FURTHEST && village.stream().allMatch(part -> distance(box, part) > GAP) && isFarFromOthers(x, z)) {
						places.add(new Place(x, z, distance));
					}
				}
			}

			places.sort(Comparator.comparingInt(Place::distance).thenComparingInt(Place::x).thenComparingInt(Place::z));
			return places;
		}

		/** Whether no other village and no maze of one can be there. */
		private boolean isFarFromOthers(int x, int z) {
			double own = distanceTo(context.chunkPos(), x, z);
			return otherVillages.stream().allMatch(other -> other.getChessboardDistance(x >> 4, z >> 4) >= OTHER_VILLAGE && distanceTo(other, x, z) >= own + NEARER);
		}

		private static double distanceTo(ChunkPos chunk, int x, int z) {
			return Math.hypot(chunk.getMiddleBlockX() - x, chunk.getMiddleBlockZ() - z);
		}

		/** From wall to wall, over the corner if need be. */
		private static int distance(BoundingBox one, BoundingBox other) {
			int x = Math.max(0, Math.max(one.minX() - other.maxX(), other.minX() - one.maxX()));
			int z = Math.max(0, Math.max(one.minZ() - other.maxZ(), other.minZ() - one.maxZ()));
			return Math.max(x, z);
		}

		/** The land of a place, or null if it is too steep, wet, of the wrong kind or too close to something else. */
		private @Nullable Land look(Place place) {
			double lowest = Integer.MAX_VALUE;
			double highest = Integer.MIN_VALUE;

			for (int i = -REACH; i <= REACH; i += 2) {
				for (int j = -REACH; j <= REACH; j += 2) {
					int height = height(place.x + i * GRID, place.z + j * GRID);
					lowest = Math.min(lowest, height);
					highest = Math.max(highest, height);

					if (highest - lowest > MAX_SLOPE + 1 || height < context.chunkGenerator().getSeaLevel()) {
						return null;
					}
				}
			}

			long start = System.nanoTime();
			boolean isRight = isRightBiome(place);
			biomeTime += System.nanoTime() - start;

			if (!isRight) {
				return null;
			}

			start = System.nanoTime();
			boolean hasOther = hasNeighbor(new ChunkPos(place.x >> 4, place.z >> 4));
			neighborTime += System.nanoTime() - start;
			neighborCount++;

			if (hasOther) {
				return null;
			}

			double[][] smooth = smooth(place);
			lowest = Integer.MAX_VALUE;
			highest = Integer.MIN_VALUE;

			for (int i = -REACH; i <= REACH; i++) {
				for (int j = -REACH; j <= REACH; j++) {
					int height = height(place.x + i * GRID, place.z + j * GRID);
					double edge = smooth[Math.clamp(i, -BELOW, BELOW) + REACH][Math.clamp(j, -BELOW, BELOW) + REACH];

					if (height < context.chunkGenerator().getSeaLevel() || Math.abs(height - edge) > MAX_BUMP + (Math.max(Math.abs(i), Math.abs(j)) > BELOW ? 1 : 0)) {
						return null;
					}

					lowest = Math.min(lowest, edge);
					highest = Math.max(highest, edge);
				}
			}

			return highest - lowest > MAX_SLOPE ? null : new Land(place, smooth, highest - lowest);
		}

		private int height(int x, int z) {
			return heights.computeIfAbsent(ChunkPos.pack(x, z), key -> {
				long time = System.nanoTime();
				int height = context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
				heightTime += System.nanoTime() - time;
				heightCount++;
				return height;
			});
		}

		/** Each place with what is around it, which takes single bumps away. */
		private double[][] smooth(Place place) {
			double[][] smooth = new double[2 * REACH + 1][2 * REACH + 1];

			for (int i = -REACH; i <= REACH; i++) {
				for (int j = -REACH; j <= REACH; j++) {
					for (int k = 0; k < 9; k++) {
						int stepX = k % 3 - 1;
						int stepZ = k / 3 - 1;
						smooth[i + REACH][j + REACH] += height(place.x + (i + stepX) * GRID, place.z + (j + stepZ) * GRID) * (2 - Math.abs(stepX)) * (2 - Math.abs(stepZ)) / 16.0;
					}
				}
			}

			return smooth;
		}

		/** In the middle and at all sides, so that it doesn't reach into a river or a cherry grove. */
		private boolean isRightBiome(Place place) {
			int y = QuartPos.fromBlock(biomeHeight(context.chunkGenerator(), context.heightAccessor()));
			return IntStream.range(0, 9).allMatch(i -> biomes().contains(biomes.getNoiseBiome(QuartPos.fromBlock(place.x + (i % 3 - 1) * REACH * GRID), y, QuartPos.fromBlock(place.z + (i / 3 - 1) * REACH * GRID))));
		}

		/** Whether another building may be next to this chunk. It is enough that the game asks for one there. */
		private boolean hasNeighbor(ChunkPos chunk) {
			return context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements().anyMatch(set -> !set.is(BuiltinStructureSets.VILLAGES)
					&& set.value().structures().stream().anyMatch(entry -> isOnSameLand(entry.structure().value())) && starts(set.value().placement(), chunk, OTHER_DISTANCE).findAny().isPresent());
		}

		private boolean isOnSameLand(Structure other) {
			boolean isOnTheGround = other.step() == GenerationStep.Decoration.SURFACE_STRUCTURES || other.terrainAdaptation() == TerrainAdjustment.BURY;
			return !(other instanceof CornMazeStructure) && isOnTheGround && other.biomes().stream().anyMatch(biomes()::contains);
		}

		/** The chunks around this one in which the game asks for something. */
		private Stream<ChunkPos> starts(StructurePlacement structures, ChunkPos chunk, int distance) {
			if (!(structures instanceof RandomSpreadStructurePlacement placement)) {
				return Stream.empty();
			}

			int spacing = placement.spacing();
			return IntStream.rangeClosed(Math.floorDiv(chunk.x() - distance, spacing), Math.floorDiv(chunk.x() + distance, spacing)).boxed()
					.flatMap(x -> IntStream.rangeClosed(Math.floorDiv(chunk.z() - distance, spacing), Math.floorDiv(chunk.z() + distance, spacing)).mapToObj(z -> placement.getPotentialStructureChunk(context.seed(), x * spacing, z * spacing)))
					.filter(start -> start.getChessboardDistance(chunk) <= distance && placement.applyAdditionalChunkRestrictions(start.x(), start.z(), context.seed()));
		}

		private CornMazePiece build(Land land) {
			Place place = land.place;
			Direction entrance = Direction.Plane.HORIZONTAL.stream().min(Comparator.comparingDouble(side -> distanceToHouse(place.x + side.getStepX() * (CornMazePiece.HALF + GAP), place.z + side.getStepZ() * (CornMazePiece.HALF + GAP)))).orElseThrow();
			int[][] ground = new int[MazePlan.SIZE][MazePlan.SIZE];

			for (int x = 0; x < MazePlan.SIZE; x++) {
				for (int z = 0; z < MazePlan.SIZE; z++) {
					BlockPos pos = new BlockPos(x - CornMazePiece.HALF, 0, z - CornMazePiece.HALF).rotate(CornMazePiece.rotation(entrance));
					ground[x][z] = (int) Math.round(heightBetween(land.smooth, pos.getX() / (double) GRID + REACH, pos.getZ() / (double) GRID + REACH));
				}
			}

			flatten(ground);
			int middle = ground[CornMazePiece.HALF][CornMazePiece.HALF];
			byte[] heights = new byte[MazePlan.SIZE * MazePlan.SIZE];

			for (int i = 0; i < heights.length; i++) {
				heights[i] = (byte) (ground[i % MazePlan.SIZE][i / MazePlan.SIZE] - middle);
			}

			BoundingBox around = place.box().inflatedBy(CornMazePiece.PLANTS + 16, 0, CornMazePiece.PLANTS + 16);
			return new CornMazePiece(new BlockPos(place.x, middle, place.z), entrance, random.nextLong(), heights, village.stream().filter(part -> part.intersects(around.minX(), around.minZ(), around.maxX(), around.maxZ())).toList());
		}

		private double distanceToHouse(int x, int z) {
			return houses.stream().mapToDouble(house -> Math.hypot(Math.max(0, Math.max(house.minX() - x, x - house.maxX())), Math.max(0, Math.max(house.minZ() - z, z - house.maxZ())))).min().orElse(0.0);
		}

		private static double heightBetween(double[][] heights, double x, double z) {
			int cornerX = (int) x;
			int cornerZ = (int) z;
			return Mth.lerp2(x - cornerX, z - cornerZ, heights[cornerX][cornerZ], heights[cornerX + 1][cornerZ], heights[cornerX][cornerZ + 1], heights[cornerX + 1][cornerZ + 1]);
		}

		/** Lowers what is more than one block higher than something beside it, until one can walk everywhere. */
		private static void flatten(int[][] ground) {
			boolean isSteep = true;

			while (isSteep) {
				isSteep = false;

				for (int x = 0; x < MazePlan.SIZE; x++) {
					for (int z = 0; z < MazePlan.SIZE; z++) {
						int lowest = Integer.MAX_VALUE;

						for (Direction side : Direction.Plane.HORIZONTAL) {
							int otherX = x + side.getStepX();
							int otherZ = z + side.getStepZ();
							lowest = otherX < 0 || otherZ < 0 || otherX >= MazePlan.SIZE || otherZ >= MazePlan.SIZE ? lowest : Math.min(lowest, ground[otherX][otherZ]);
						}

						if (ground[x][z] > lowest + 1) {
							ground[x][z] = lowest + 1;
							isSteep = true;
						}
					}
				}
			}
		}
	}

	@Override
	public boolean isPossible(ChunkPos start, int square, Predicate<ChunkPos> isRightBiome) {
		// A village may start at the edge of its biome.
		return ChunkPos.rangeClosed(start, 1).anyMatch(isRightBiome);
	}
}
