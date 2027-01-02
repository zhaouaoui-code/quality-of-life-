package qualityoflife.corn;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.jspecify.annotations.Nullable;

import qualityoflife.building.BuildingPiece;
import qualityoflife.building.Felling;

/**
 * A whole maze. Its paths follow the land, and a strip around it leads from there to the land as it is, so that it never ends at a cliff.
 *
 * <p>Plants and trees of each chunk grow before this is built there, but those of the chunks beside it may come later. So every
 * chunk that can have something to do with it clears all of the maze that it can reach. To do this again changes nothing.
 */
public class CornMazePiece extends StructurePiece {
	/** How far the strip around the maze goes, in blocks. */
	static final int STRIP = 5;
	/** From chunks so far away trees and flowers still get into the maze. */
	static final int PLANTS = 8;
	/** From the middle to the outer walls. */
	static final int HALF = MazePlan.SIZE / 2;

	private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	private static final float EARS = 1.0F / 6.0F;
	private static final float DIRT = 1.0F / 3.0F;
	/** Behind the corn of this many blocks grass cannot spread. */
	private static final int EDGE = 1;
	/** How high above the ground there may be grass and flowers. */
	private static final int PLANT_HEIGHT = 3;
	/** From every path and from the middle of the room there are walls within so many blocks. */
	private static final int SIGHT = 4;

	private final BlockPos middle;
	private final Rotation rotation;
	private final long seed;
	/** How much higher than in the middle the ground is, in rows from north to south as if the way in was in the south. */
	private final byte[] heights;
	/** What of the village is near. Its houses are made of logs too, and they are no trees. */
	private final List<BoundingBox> houses;
	private final MazePlan plan;
	/** What stands on the ground, by where it is in the maze. */
	private final Map<BlockPos, BlockState> things = new HashMap<>();

	/** @param middle the ground in the middle */
	public CornMazePiece(BlockPos middle, Direction entrance, long seed, byte[] heights, List<BoundingBox> houses) {
		super(CornMaze.PIECE, 0, box(middle, heights));
		this.middle = middle;
		this.rotation = rotation(entrance);
		this.seed = seed;
		this.heights = heights;
		this.houses = houses;
		plan = MazePlan.of(seed);
		furnish();
	}

	public CornMazePiece(CompoundTag tag) {
		super(CornMaze.PIECE, tag);
		middle = tag.read("Middle", BlockPos.CODEC).orElse(BlockPos.ZERO);
		rotation = tag.read("Rot", Rotation.LEGACY_CODEC).orElse(Rotation.NONE);
		seed = tag.getLongOr("Seed", 0L);
		heights = tag.getByteArray("Heights").filter(saved -> saved.length == MazePlan.SIZE * MazePlan.SIZE).orElseGet(() -> new byte[MazePlan.SIZE * MazePlan.SIZE]);
		houses = tag.read("Houses", BoundingBox.CODEC.listOf()).orElse(List.of());
		plan = MazePlan.of(seed);
		furnish();
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.store("Middle", BlockPos.CODEC, middle);
		tag.store("Rot", Rotation.LEGACY_CODEC, rotation);
		tag.putLong("Seed", seed);
		tag.putByteArray("Heights", heights);
		tag.store("Houses", BoundingBox.CODEC.listOf(), houses);
	}

	public static CornMazePiece of(StructureStart start) {
		return (CornMazePiece) start.getPieces().getFirst();
	}

	static Rotation rotation(Direction entrance) {
		return switch (entrance) {
			case WEST -> Rotation.CLOCKWISE_90;
			case NORTH -> Rotation.CLOCKWISE_180;
			case EAST -> Rotation.COUNTERCLOCKWISE_90;
			default -> Rotation.NONE;
		};
	}

	/** With all the chunks from which something could grow into it. */
	private static BoundingBox box(BlockPos middle, byte[] heights) {
		int lowest = 0;
		int highest = 0;

		for (byte height : heights) {
			lowest = Math.min(lowest, height);
			highest = Math.max(highest, height);
		}

		int side = HALF + PLANTS;
		return new BoundingBox(middle.getX() - side, middle.getY() + lowest - STRIP, middle.getZ() - side, middle.getX() + side, middle.getY() + highest + CornStalksBlock.MAX_HEIGHT + STRIP, middle.getZ() + side);
	}

	/** The ground in the middle. */
	public BlockPos middle() {
		return middle;
	}

	/** In which direction one walks out of it. */
	public Direction entranceSide() {
		return rotation.rotate(Direction.SOUTH);
	}

	public MazePlan plan() {
		return plan;
	}

	/** The ground at a place of the maze, which is counted from its corner in the northwest as if the way in was in the south. Beside the maze this has the height of the middle. */
	public BlockPos at(int x, int z) {
		BlockPos column = middle.offset(new BlockPos(x - HALF, 0, z - HALF).rotate(rotation));
		return isInside(x, z) ? column.above(heights[x + z * MazePlan.SIZE]) : column;
	}

	/** Where this is in the maze, which is the other way around of {@link #at}. */
	private MazePlan.Column column(BlockPos pos) {
		Rotation back = switch (rotation) {
			case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
			case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
			default -> rotation;
		};
		BlockPos column = pos.subtract(middle).rotate(back).offset(HALF, 0, HALF);
		return new MazePlan.Column(column.getX(), column.getZ());
	}

	/** Where somebody in the maze goes on who wants to leave it, or null outside of it. */
	@Nullable BlockPos wayOut(BlockPos from) {
		MazePlan.Column column = column(from);

		if (!isInside(column.x(), column.z())) {
			return null;
		}

		MazePlan.Column next = plan.wayOut(column.x(), column.z());
		return at(next.x(), next.z()).above();
	}

	/** How far it is out of the maze from there, in cells. */
	int stepsOut(BlockPos from) {
		MazePlan.Column column = column(from);
		return plan.stepsOut(column.x(), column.z());
	}

	/** Whether most of the walls around somebody in the maze still stand, so high that nobody gets over them. */
	boolean standsAround(Level level, BlockPos pos) {
		MazePlan.Column column = column(pos);
		int walls = 0;
		int standing = 0;

		for (int x = column.x() - SIGHT; x <= column.x() + SIGHT; x++) {
			for (int z = column.z() - SIGHT; z <= column.z() + SIGHT; z++) {
				if (isInside(x, z) && plan.isWall(x, z)) {
					BlockPos second = at(x, z).above(2);
					walls++;
					standing += level.isLoaded(second) && level.getBlockState(second).is(Corn.STALKS) ? 1 : 0;
				}
			}
		}

		return 2 * standing > walls;
	}

	private static boolean isInside(int x, int z) {
		return x >= 0 && z >= 0 && x < MazePlan.SIZE && z < MazePlan.SIZE;
	}

	/** The scarecrow with its barrel in the room in the middle, and lanterns in dead ends and beside the way in. */
	private void furnish() {
		BlockState hay = Blocks.HAY_BLOCK.defaultBlockState();
		BlockState lantern = Blocks.JACK_O_LANTERN.defaultBlockState().setValue(CarvedPumpkinBlock.FACING, Direction.SOUTH);
		BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
		put(HALF, 1, HALF, fence);
		put(HALF, 2, HALF, hay);
		put(HALF - 1, 2, HALF, fence.setValue(FenceBlock.EAST, true));
		put(HALF + 1, 2, HALF, fence.setValue(FenceBlock.WEST, true));
		put(HALF, 3, HALF, Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(CarvedPumpkinBlock.FACING, Direction.SOUTH));

		List<MazePlan.Column> corners = new ArrayList<>(plan.corners());
		MazePlan.Column barrel = corners.reversed().stream().filter(this::isHigh).findFirst().orElse(corners.getLast());
		corners.forEach(corner -> put(corner.x(), 1, corner.z(), hay));
		// Villagers who can stand beside a barrel or on it take it for a place to work at, and then they live in the maze.
		Direction front = barrel.x() < HALF ? Direction.EAST : Direction.WEST;
		put(barrel.x(), 2, barrel.z(), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, front));
		put(barrel.x(), 3, barrel.z(), lantern.setValue(CarvedPumpkinBlock.FACING, front));
		corners.remove(barrel);
		put(corners.getFirst().x(), 2, corners.getFirst().z(), hay);

		plan.lanterns().forEach(place -> put(place.x(), 1, place.z(), lantern));

		for (int x : new int[] {plan.entrance() - 2, plan.entrance() + 3}) {
			put(x, 1, MazePlan.SIZE, hay);
			put(x, 2, MazePlan.SIZE, lantern);
		}
	}

	/** Whether the room is nowhere higher right beside this corner of it. From there one would stand beside what is on a bale. */
	private boolean isHigh(MazePlan.Column corner) {
		int height = at(corner.x(), corner.z()).getY();
		return at(corner.x() + Integer.signum(HALF - corner.x()), corner.z()).getY() <= height && at(corner.x(), corner.z() + Integer.signum(HALF - corner.z())).getY() <= height;
	}

	private void put(int x, int above, int z, BlockState state) {
		things.put(new BlockPos(x, above, z), state.rotate(rotation));
	}

	/** One number for each place, which is always the same. */
	private RandomSource random(int x, int z) {
		return RandomSource.create(seed ^ Mth.getSeed(x, 0, z));
	}

	// Building

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos pos) {
		fell(level, chunk);
		removeHanging(level, chunk);

		for (int x = -STRIP; x < MazePlan.SIZE + STRIP; x++) {
			for (int z = -STRIP; z < MazePlan.SIZE + STRIP; z++) {
				BlockPos ground = at(x, z);

				if (!isInReach(level, chunk, ground)) {
					continue;
				}

				if (isInside(x, z)) {
					buildMaze(level, x, z, ground);
				} else if (ChunkPos.containing(ground).equals(chunk)) {
					buildStrip(level, x, z, ground.atY(stripHeight(level, x, z)));
				} else if (isPath(x, z)) {
					clearPath(level, ground);
				}
			}
		}
	}

	private void buildMaze(WorldGenLevel level, int x, int z, BlockPos ground) {
		RandomSource random = random(x, z);
		// Only behind the outer corn, or the grass outside would spread over all of it.
		boolean isInner = Math.min(x, z) >= EDGE && Math.max(x, z) < MazePlan.SIZE - EDGE;
		set(level, ground, (isInner && random.nextFloat() < DIRT ? Blocks.DIRT : Blocks.COARSE_DIRT).defaultBlockState());
		BuildingPiece.fillBelow(level, ground, Blocks.DIRT);
		boolean hasEars = random.nextFloat() < EARS;
		boolean wasThere = level.getBlockState(ground.above(2)).is(Blocks.BARREL);
		int top = Math.max(level.getHeight(Heightmap.Types.WORLD_SURFACE, ground.getX(), ground.getZ()) - 1 - ground.getY(), CornStalksBlock.MAX_HEIGHT);

		for (int above = 1; above <= top; above++) {
			set(level, ground.above(above), plan.isWall(x, z) ? stalks(above, hasEars) : thing(x, above, z));
		}

		if (!wasThere && level.getBlockEntity(ground.above(2)) instanceof RandomizableContainer barrel) {
			barrel.setLootTable(CornMaze.LOOT, seed);
		}
	}

	private static BlockState stalks(int above, boolean hasEars) {
		if (above > CornStalksBlock.MAX_HEIGHT) {
			return Blocks.AIR.defaultBlockState();
		}

		CornStalksBlock.Part part = CornStalksBlock.Part.values()[above - 1];
		return Corn.STALKS.defaultBlockState().setValue(CornStalksBlock.PART, part).setValue(CornStalksBlock.EARS, hasEars && part == CornStalksBlock.Part.MIDDLE);
	}

	private BlockState thing(int x, int above, int z) {
		return things.getOrDefault(new BlockPos(x, above, z), Blocks.AIR.defaultBlockState());
	}

	/** Leaves the land as it is where it is dry and not too steep. */
	private void buildStrip(WorldGenLevel level, int x, int z, BlockPos ground) {
		int before = findGround(level, ground);
		boolean isPath = isPath(x, z);
		boolean isCovered = thing(x, 1, z).is(Blocks.HAY_BLOCK);

		if (isPath || isCovered || before != ground.getY() || !level.getFluidState(ground).isEmpty()) {
			set(level, ground, (isPath ? Blocks.COARSE_DIRT : isCovered ? Blocks.DIRT : Blocks.GRASS_BLOCK).defaultBlockState());
			BuildingPiece.fillBelow(level, ground, Blocks.DIRT);

			for (int above = 1; above <= Math.max(before - ground.getY(), 0) + PLANT_HEIGHT; above++) {
				set(level, ground.above(above), thing(x, above, z));
			}
		}
	}

	/** The one from the way in to the land outside. */
	private boolean isPath(int x, int z) {
		return plan.isEntrance(x) && z >= MazePlan.SIZE;
	}

	/** What a chunk beside it has let grow there. */
	private static void clearPath(WorldGenLevel level, BlockPos column) {
		BlockPos ground = column.atY(findGround(level, column));

		for (int above = 1; above <= PLANT_HEIGHT && level.getBlockState(ground).is(Blocks.COARSE_DIRT); above++) {
			set(level, ground.above(above), Blocks.AIR.defaultBlockState());
		}
	}

	/** One block higher or lower than the next place on the way to the maze at most. */
	private int stripHeight(WorldGenLevel level, int x, int z) {
		if (isInside(x, z)) {
			return at(x, z).getY();
		}

		int inner = stripHeight(level, x + (x < 0 ? 1 : x >= MazePlan.SIZE ? -1 : 0), z + (z < 0 ? 1 : z >= MazePlan.SIZE ? -1 : 0));
		return Math.clamp(findGround(level, at(x, z)), inner - 1, inner + 1);
	}

	/** How high the land or the water is there, without what grows on it. */
	private static int findGround(WorldGenLevel level, BlockPos column) {
		BlockPos.MutableBlockPos pos = column.atY(level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()) - 1).mutable();

		while (pos.getY() > level.getMinY() && !isGround(level, pos)) {
			pos.move(Direction.DOWN);
		}

		return pos.getY();
	}

	private static boolean isGround(WorldGenLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return (!state.getFluidState().isEmpty() || state.isCollisionShapeFullBlock(level, pos)) && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES) && !state.is(Corn.STALKS) && !state.is(Blocks.HAY_BLOCK) && !state.is(Blocks.JACK_O_LANTERN)
				&& !state.is(Blocks.PUMPKIN) && !state.is(Blocks.MELON) && !state.is(Blocks.BEE_NEST) && !(state.getBlock() instanceof HugeMushroomBlock);
	}

	/** Without setting what is there already, so that the barrel keeps what is in it. */
	private static void set(WorldGenLevel level, BlockPos pos, BlockState state) {
		if (level.isInsideBuildHeight(pos) && level.getBlockState(pos) != state) {
			level.setBlock(pos, state, UPDATE);
		}
	}

	/** Trees that reach into the maze, and those that stand in the strip around it. */
	private void fell(WorldGenLevel level, ChunkPos chunk) {
		List<BlockPos> inTheWay = new ArrayList<>();

		for (int x = -STRIP; x < MazePlan.SIZE + STRIP; x++) {
			for (int z = -STRIP; z < MazePlan.SIZE + STRIP; z++) {
				BlockPos column = at(x, z);

				if (!isInReach(level, chunk, column)) {
					continue;
				}

				for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()) - 1; y > middle.getY() - STRIP; y--) {
					BlockPos pos = column.atY(y);
					BlockState state = level.getBlockState(pos);

					if (state.is(BlockTags.LOGS) || isInside(x, z) && state.is(BlockTags.LEAVES)) {
						inTheWay.add(pos);
					}
				}
			}
		}

		Felling.fell(level, inTheWay, pos -> isInReach(level, chunk, pos), pos -> houses.stream().anyMatch(house -> house.isInside(pos)));
	}

	/** What the chunks beside this one have left of trees. */
	private void removeHanging(WorldGenLevel level, ChunkPos chunk) {
		Set<BlockPos> trees = new HashSet<>();
		// The branches of a tree reach as far out again as its leaves.
		int crowns = STRIP + 2 * Felling.MAX_STEPS;
		int around = crowns + Felling.MAX_STEPS;

		for (int x = -around; x < MazePlan.SIZE + around; x++) {
			for (int z = -around; z < MazePlan.SIZE + around; z++) {
				BlockPos column = at(x, z);

				if (!isInReach(level, chunk, column)) {
					continue;
				}

				for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()) - 1; y > middle.getY() - STRIP; y--) {
					BlockPos pos = column.atY(y);

					if (Felling.isTree(level.getBlockState(pos))) {
						trees.add(pos);
					}
				}
			}
		}

		Felling.removeHanging(level, trees, pos -> Math.max(Math.abs(pos.getX() - middle.getX()), Math.abs(pos.getZ() - middle.getZ())) <= HALF + crowns
				&& isInReach(level, chunk, pos.offset(-Felling.MAX_STEPS, 0, -Felling.MAX_STEPS)) && isInReach(level, chunk, pos.offset(Felling.MAX_STEPS, 0, Felling.MAX_STEPS)));
	}

	/** While the game builds a chunk, it only lets it change the chunks around it. */
	private static boolean isInReach(WorldGenLevel level, ChunkPos chunk, BlockPos pos) {
		return ChunkPos.containing(pos).getChessboardDistance(chunk) <= 1 && level.isInsideBuildHeight(pos);
	}
}
