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
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.jspecify.annotations.Nullable;

import qualityoflife.building.Findable;

/**
 * Corn mazes stand beside villages of plains and forests. They start in the same chunk as the village. Nobody there knows yet where
 * its houses will be, but the game always comes to the same result, so this works out the village once more and looks for level land beside it.
 */
public class CornMazeStructure extends Structure implements Findable {
	public static final MapCodec<CornMazeStructure> CODEC = simpleCodec(CornMazeStructure::new);

	/** How many of the villages where there is room have one. */
	private static final float CHANCE = 0.75F;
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

	/** What is known about the chunks of each world that were asked, because to work out a village takes long. The keys are weak, so that closed worlds are forgotten. */
	private final Map<RandomState, Map<ChunkPos, Optional<CornMazePiece>>> mazes = new MapMaker().weakKeys().makeMap();

	public CornMazeStructure(StructureSettings settings) {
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

	/** Throws the dice first, because that takes the least time. */
	private Optional<CornMazePiece> findMaze(GenerationContext context) {
		RandomSource random = random(context);
		return random.nextFloat() < CHANCE || Boolean.getBoolean("corn.diagnose") ? findVillage(context).flatMap(village -> new Search(context, village, random).find()) : Optional.empty();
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
	private static Optional<List<StructurePiece>> findVillage(GenerationContext context) {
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
			List<StructurePiece> pieces = kind.value().findValidGenerationPoint(new GenerationContext(context.registryAccess(), context.chunkGenerator(), context.biomeSource(), context.climateSampler(),
					context.randomState(), context.structureTemplateManager(), context.seed(), context.chunkPos(), context.heightAccessor(), kind.value().biomes()::contains)).map(stub -> stub.getPiecesBuilder().build().pieces()).orElse(List.of());

			if (!pieces.isEmpty()) {
				return kind.is(CornMaze.VILLAGES) ? Optional.of(pieces) : Optional.empty();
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
			// The one of the context is made for the surroundings of a single chunk.
			biomes = context.biomeSource().createUncachedResolver(context.randomState());
		}

		/** The one that is closest to a house, if the land there is not much steeper than elsewhere. */
		private Optional<CornMazePiece> find() {
			if (Boolean.getBoolean("corn.diagnose")) {
				diagnose();
			}

			Land best = null;

			for (Place place : findPlaces()) {
				if (best != null && place.distance >= best.cost()) {
					break;
				}

				Land land = look(place);
				best = land != null && (best == null || land.cost() < best.cost()) ? land : best;
			}

			return Optional.ofNullable(best).map(this::build);
		}

		// TEMPORARY
		private void diagnose() {
			int middleX = context.chunkPos().getMiddleBlockX();
			int middleZ = context.chunkPos().getMiddleBlockZ();
			int reach = START_REACH * 16 - CornMazePiece.HALF - CornMazePiece.PLANTS;
			String[] names = {"now", "slope6", "slope7", "bump2", "bump2.5", "slope6 bump2", "slope7 bump2.5", "far40", "far40 slope6 bump2", "middle biome", "no neighbors", "gap5", "grid8", "grid8 far40", "grid8 far40 slope6 bump2", "anything dry", "anything"};
			int[] best = new int[names.length];
			java.util.Arrays.fill(best, 999);
			long start = System.nanoTime();

			for (int x = middleX - reach; x <= middleX + reach; x += GRID) {
				for (int z = middleZ - reach; z <= middleZ + reach; z += GRID) {
					Place place = new Place(x, z, 0);
					BoundingBox box = place.box();
					int house = houses.stream().mapToInt(one -> distance(box, one)).min().orElse(999);
					int any = village.stream().mapToInt(one -> distance(box, one)).min().orElse(999);

					if (house > 40 || any <= GAP - 1) {
						continue;
					}

					int lowest = 999;
					int highest = -999;
					double bump = 0.0;
					double low = 999;
					double high = -999;
					double[][] smooth = smooth(place);

					for (int i = -REACH; i <= REACH; i++) {
						for (int j = -REACH; j <= REACH; j++) {
							int height = height(x + i * GRID, z + j * GRID);
							lowest = Math.min(lowest, height);
							highest = Math.max(highest, height);
							double edge = smooth[Math.clamp(i, -BELOW, BELOW) + REACH][Math.clamp(j, -BELOW, BELOW) + REACH];
							low = Math.min(low, edge);
							high = Math.max(high, edge);
							bump = Math.max(bump, Math.abs(height - edge) - (Math.max(Math.abs(i), Math.abs(j)) > BELOW ? 1 : 0));
						}
					}

					boolean isDry = lowest >= context.chunkGenerator().getSeaLevel();
					boolean isBiome = isRightBiome(place);
					boolean isMiddle = biomes().contains(biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(300), QuartPos.fromBlock(z)));
					boolean isAlone = !hasNeighbor(new ChunkPos(x >> 4, z >> 4));
					double slope = high - low;
					boolean isGrid = (x - middleX + reach) % 8 == 0 && (z - middleZ + reach) % 8 == 0;
					boolean[] fits = {
							house <= 32 && any > GAP && slope <= 5 && bump <= 1.5 && isDry && isBiome && isAlone,
							house <= 32 && any > GAP && slope <= 6 && bump <= 1.5 && isDry && isBiome && isAlone,
							house <= 32 && any > GAP && slope <= 7 && bump <= 1.5 && isDry && isBiome && isAlone,
							house <= 32 && any > GAP && slope <= 5 && bump <= 2.0 && isDry && isBiome && isAlone,
							house <= 32 && any > GAP && slope <= 5 && bump <= 2.5 && isDry && isBiome && isAlone,
							house <= 32 && any > GAP && slope <= 6 && bump <= 2.0 && isDry && isBiome && isAlone,
							house <= 32 && any > GAP && slope <= 7 && bump <= 2.5 && isDry && isBiome && isAlone,
							any > GAP && slope <= 5 && bump <= 1.5 && isDry && isBiome && isAlone,
							any > GAP && slope <= 6 && bump <= 2.0 && isDry && isBiome && isAlone,
							house <= 32 && any > GAP && slope <= 5 && bump <= 1.5 && isDry && isMiddle && isAlone,
							house <= 32 && any > GAP && slope <= 5 && bump <= 1.5 && isDry && isBiome,
							house <= 32 && slope <= 5 && bump <= 1.5 && isDry && isBiome && isAlone,
							isGrid && house <= 32 && any > GAP && slope <= 5 && bump <= 1.5 && isDry && isBiome && isAlone,
							isGrid && any > GAP && slope <= 5 && bump <= 1.5 && isDry && isBiome && isAlone,
							isGrid && any > GAP && slope <= 6 && bump <= 2.0 && isDry && isBiome && isAlone,
							any > GAP && isDry && isBiome && isAlone,
							any > GAP && isAlone};

					for (int i = 0; i < fits.length; i++) {
						best[i] = fits[i] ? Math.min(best[i], house) : best[i];
					}
				}
			}

			StringBuilder line = new StringBuilder("CORN diagnosis " + context.seed() + " " + village.size() + " " + houses.size() + " " + heights.size() + " heights " + (System.nanoTime() - start) / 1000000 + " ms");

			for (int i = 0; i < names.length; i++) {
				line.append(";").append(names[i]).append("=").append(best[i]);
			}

			System.out.println(line);
		}

		private CornMazePiece buildHere() {
			Place place = new Place(context.chunkPos().getMiddleBlockX(), context.chunkPos().getMiddleBlockZ(), 0);
			return build(new Land(place, smooth(place), 0.0));
		}

		/** All places beside the village that touch nothing of it, the nearest ones first. */
		private List<Place> findPlaces() {
			List<Place> places = new ArrayList<>();
			int middleX = context.chunkPos().getMiddleBlockX();
			int middleZ = context.chunkPos().getMiddleBlockZ();
			int reach = START_REACH * 16 - CornMazePiece.HALF - CornMazePiece.PLANTS;

			for (int x = middleX - reach; x <= middleX + reach; x += GRID) {
				for (int z = middleZ - reach; z <= middleZ + reach; z += GRID) {
					BoundingBox box = new Place(x, z, 0).box();
					int distance = houses.stream().mapToInt(house -> distance(box, house)).min().orElse(Integer.MAX_VALUE);

					if (distance <= FURTHEST && village.stream().allMatch(part -> distance(box, part) > GAP)) {
						places.add(new Place(x, z, distance));
					}
				}
			}

			places.sort(Comparator.comparingInt(Place::distance).thenComparingInt(Place::x).thenComparingInt(Place::z));
			return places;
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

			if (!isRightBiome(place) || hasNeighbor(new ChunkPos(place.x >> 4, place.z >> 4))) {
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
			return heights.computeIfAbsent(ChunkPos.pack(x, z), key -> context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState()));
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
			return context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements().anyMatch(set -> !set.is(BuiltinStructureSets.VILLAGES) && set.value().placement() instanceof RandomSpreadStructurePlacement placement
					&& set.value().structures().stream().anyMatch(entry -> isOnSameLand(entry.structure().value())) && isNear(placement, chunk));
		}

		private boolean isOnSameLand(Structure other) {
			boolean isOnTheGround = other.step() == GenerationStep.Decoration.SURFACE_STRUCTURES || other.terrainAdaptation() == TerrainAdjustment.BURY;
			return other != CornMazeStructure.this && isOnTheGround && other.biomes().stream().anyMatch(biomes()::contains);
		}

		private boolean isNear(RandomSpreadStructurePlacement placement, ChunkPos chunk) {
			int spacing = placement.spacing();

			for (int x = Math.floorDiv(chunk.x() - OTHER_DISTANCE, spacing); x <= Math.floorDiv(chunk.x() + OTHER_DISTANCE, spacing); x++) {
				for (int z = Math.floorDiv(chunk.z() - OTHER_DISTANCE, spacing); z <= Math.floorDiv(chunk.z() + OTHER_DISTANCE, spacing); z++) {
					ChunkPos other = placement.getPotentialStructureChunk(context.seed(), x * spacing, z * spacing);

					if (other.getChessboardDistance(chunk) <= OTHER_DISTANCE && placement.applyAdditionalChunkRestrictions(other.x(), other.z(), context.seed())) {
						return true;
					}
				}
			}

			return false;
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
