package qualityoflife.coffee;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import org.jspecify.annotations.Nullable;

import qualityoflife.building.BuildingPiece;
import qualityoflife.building.BuildingStructure;

/** Cafés stand on flat land, not next to a village or anything else. They are always in the middle of a chunk, so that nothing of them is in another one. */
public class CafeStructure extends BuildingStructure {
	public static final MapCodec<CafeStructure> CODEC = simpleCodec(CafeStructure::new);

	/** How many chunks away from its start chunk a café may stand if the land there is flatter. */
	private static final int REACH = 2;
	/** Where the height of the land is looked at, to both sides of the middle. The outer ones are just outside of the walls. */
	private static final int[] STEPS = {-7, -4, 0, 4, 7};
	/** All of these places, the corners first. Most land that is too steep shows it there. */
	private static final List<Vec3i> SPOTS = IntStream.range(0, STEPS.length * STEPS.length).mapToObj(i -> new Vec3i(i % STEPS.length, 0, i / STEPS.length))
			.sorted(Comparator.comparingInt(spot -> -Math.abs(STEPS[spot.getX()]) - Math.abs(STEPS[spot.getZ()]))).toList();
	/** The way to the door is looked at as well, from here to there, counted from the middle. There may be a hole in it. */
	private static final int WAY_START = 5;
	private static final int WAY_END = 11;
	/** How far to the side of the middle the door is. */
	private static final int DOOR_SIDE = 1;
	private static final int MAX_STEP = 2;
	/** How many blocks the land may go up and down below a café. Less than that is good enough to look no further. */
	private static final int MAX_SLOPE = 3;
	private static final int GOOD_SLOPE = 1;
	/** Narrow caves come up to the surface between these places. How far to both sides of the middle there is none, and how close one looks for them. */
	private static final int HOLE_DISTANCE = 8;
	private static final int HOLE_STEP = 2;
	/** How many chunks away the next village or outpost has to be, whose houses reach far, and how many everything else. */
	private static final int VILLAGE_DISTANCE = 7;
	private static final int OTHER_DISTANCE = 3;

	private record Site(BlockPos middle, Rotation rotation, int slope) {
	}

	public CafeStructure(StructureSettings settings) {
		super(settings);
	}

	/** High in the air, because there may be caves with a biome of their own below. */
	@Override
	protected int biomeHeight(ChunkGenerator generator, LevelHeightAccessor height) {
		return height.getMaxY();
	}

	@Override
	protected Optional<CafePiece> findPlace(GenerationContext context) {
		Site site = isAskedByHand(context) ? look(context, context.chunkPos(), Integer.MAX_VALUE) : findSite(context);
		return site == null ? Optional.empty() : Optional.of(new CafePiece(context.structureTemplateManager(), site.middle, site.rotation));
	}

	/** The start chunk itself, or the flattest place around it. */
	private @Nullable Site findSite(GenerationContext context) {
		List<ChunkPos> chunks = ChunkPos.rangeClosed(context.chunkPos(), REACH).sorted(Comparator.<ChunkPos>comparingInt(chunk -> chunk.distanceSquared(context.chunkPos()))
				.thenComparingInt(ChunkPos::x).thenComparingInt(ChunkPos::z)).toList();
		Site best = null;

		for (ChunkPos chunk : chunks) {
			Site site = isRight(context, chunk) && !hasNeighbor(context, chunk) ? look(context, chunk, best == null ? MAX_SLOPE : best.slope - 1) : null;
			best = site == null ? best : site;

			if (best != null && best.slope <= GOOD_SLOPE) {
				break;
			}
		}

		return best;
	}

	private boolean isRight(GenerationContext context, ChunkPos chunk) {
		int y = biomeHeight(context.chunkGenerator(), context.heightAccessor());
		return biomes().contains(context.biomeResolver().getNoiseBiome(QuartPos.fromBlock(chunk.getMiddleBlockX()), QuartPos.fromBlock(y), QuartPos.fromBlock(chunk.getMiddleBlockZ())));
	}

	/** Whether another building, such as a village, may be next to this chunk. It is enough that the game asks for one there. */
	private boolean hasNeighbor(GenerationContext context, ChunkPos chunk) {
		return context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements().anyMatch(set -> set.value().placement() instanceof RandomSpreadStructurePlacement placement
				&& set.value().structures().stream().anyMatch(entry -> isOnSameLand(entry.structure().value()))
				&& isNear(placement, context.seed(), chunk, isVillage(set) ? VILLAGE_DISTANCE : OTHER_DISTANCE));
	}

	private boolean isOnSameLand(Structure other) {
		return other != this && other.step() == GenerationStep.Decoration.SURFACE_STRUCTURES && other.biomes().stream().anyMatch(biomes()::contains);
	}

	private static boolean isVillage(Holder<StructureSet> set) {
		return set.is(BuiltinStructureSets.VILLAGES) || set.is(BuiltinStructureSets.PILLAGER_OUTPOSTS);
	}

	private static boolean isNear(RandomSpreadStructurePlacement placement, long seed, ChunkPos chunk, int distance) {
		int spacing = placement.spacing();

		for (int x = Math.floorDiv(chunk.x() - distance, spacing); x <= Math.floorDiv(chunk.x() + distance, spacing); x++) {
			for (int z = Math.floorDiv(chunk.z() - distance, spacing); z <= Math.floorDiv(chunk.z() + distance, spacing); z++) {
				ChunkPos other = placement.getPotentialStructureChunk(seed, x * spacing, z * spacing);

				if (other.getChessboardDistance(chunk) <= distance && placement.applyAdditionalChunkRestrictions(other.x(), other.z(), seed)) {
					return true;
				}
			}
		}

		return false;
	}

	/** A café in the middle of this chunk whose floor is as high as the ground in front of its door. Null if the land is too steep or wet. */
	private static @Nullable Site look(GenerationContext context, ChunkPos chunk, int maxSlope) {
		int x = chunk.getMiddleBlockX();
		int z = chunk.getMiddleBlockZ();
		boolean isAnywhere = maxSlope == Integer.MAX_VALUE;
		int[][] heights = new int[STEPS.length][STEPS.length];
		int lowest = Integer.MAX_VALUE;
		int highest = Integer.MIN_VALUE;

		for (Vec3i spot : SPOTS) {
			int height = height(context, x + STEPS[spot.getX()], z + STEPS[spot.getZ()]);
			heights[spot.getX()][spot.getZ()] = height;
			lowest = Math.min(lowest, height);
			highest = Math.max(highest, height);

			if (lowest < (isAnywhere ? context.heightAccessor().getMinY() + 1 : context.chunkGenerator().getSeaLevel()) || highest - lowest > maxSlope) {
				return null;
			}
		}

		Site best = null;
		int least = Integer.MAX_VALUE;

		for (Rotation rotation : Rotation.getShuffled(context.random())) {
			Direction door = BuildingPiece.doorSide(rotation);
			int floor = heights[2 + 2 * door.getStepX()][2 + 2 * door.getStepZ()];
			BlockPos way = new BlockPos(x, floor, z).relative(door.getCounterClockWise(), DOOR_SIDE);
			int step = IntStream.rangeClosed(WAY_START, WAY_END).mapToObj(distance -> way.relative(door, distance)).mapToInt(pos -> Math.abs(height(context, pos.getX(), pos.getZ()) - floor)).max().getAsInt();
			int bumps = Arrays.stream(heights).flatMapToInt(Arrays::stream).map(height -> Math.abs(height - floor)).sum() + 5 * step;

			if (bumps < least && (isAnywhere || step <= MAX_STEP) && floor + CafePiece.HEIGHT <= context.heightAccessor().getMaxY()) {
				best = new Site(new BlockPos(x, floor, z), rotation, highest - lowest);
				least = bumps;
			}
		}

		return best == null || !isAnywhere && hasHole(context, x, z, lowest - MAX_SLOPE) ? null : best;
	}

	/** Whether the land goes down below this height somewhere around a café. */
	private static boolean hasHole(GenerationContext context, int middleX, int middleZ, int lowest) {
		for (int x = -HOLE_DISTANCE; x <= HOLE_DISTANCE; x += HOLE_STEP) {
			for (int z = -HOLE_DISTANCE; z <= HOLE_DISTANCE; z += HOLE_STEP) {
				if (height(context, middleX + x, middleZ + z) < lowest) {
					return true;
				}
			}
		}

		return false;
	}

	/** Also for the chunks around it, whose trees come later. */
	@Override
	public void afterPlace(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, PiecesContainer pieces) {
		pieces.pieces().forEach(piece -> ((CafePiece) piece).clear(level, chunk));
	}

	@Override
	public StructureType<?> type() {
		return Cafe.STRUCTURE;
	}
}
