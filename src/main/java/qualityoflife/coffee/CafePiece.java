package qualityoflife.coffee;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.building.Building;
import qualityoflife.building.BuildingPiece;

/** The whole café. Its blocks are in the file structure/cafe.nbt, which src/main/structures/make.py makes out of cafe.json. */
public class CafePiece extends BuildingPiece {
	private static final Identifier FILE = QualityOfLife.id("cafe");
	/** How many layers the file has. */
	static final int HEIGHT = 9;
	/** The middle of the floor in the file. */
	private static final BlockPos MIDDLE = new BlockPos(5, 0, 5);

	// These count from the middle, with the door in the south.
	/** Where the barista stands at first, right behind the window. There is room for one more step to the west. */
	private static final BlockPos POST = new BlockPos(-1, 1, 1);
	/** Where the ground in front of the terrace begins, and how far it goes to each side. */
	private static final int WAY = 5;
	private static final int WAY_SIDE = 3;
	/** So deep is no slope next to a café, but a cave that comes up to the surface. */
	private static final int HOLE = 3;

	/** How far above the building no tree may be. */
	private static final int SKY = 4;
	/** How many blocks around it lava could set it on fire. */
	private static final int FIRE = 4;
	/** More than any tree has. */
	private static final int MAX_TREE = 500;
	private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	public CafePiece(StructureTemplateManager templates, BlockPos middle, Rotation rotation) {
		super(Cafe.PIECE, templates, FILE, MIDDLE, middle, rotation);
	}

	public CafePiece(StructureTemplateManager templates, CompoundTag tag) {
		super(Cafe.PIECE, templates, MIDDLE, tag);
	}

	@Override
	protected Building building() {
		return Cafe.BUILDING;
	}

	/** Where something is in the world that is here in a café whose door is in the south, counted from the middle of its floor. */
	public BlockPos at(BlockPos offset) {
		return middle().offset(offset.rotate(getRotation()));
	}

	boolean isBehindWindow(Vec3 pos) {
		return AABB.encapsulatingFullBlocks(at(POST), at(POST.west())).contains(pos);
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos pos) {
		clear(level, chunk);
		super.postProcess(level, structures, generator, random, box, chunk, pos);
		BoundingBox whole = getBoundingBox();

		for (int x = Math.max(whole.minX(), box.minX()); x <= Math.min(whole.maxX(), box.maxX()); x++) {
			for (int z = Math.max(whole.minZ(), box.minZ()); z <= Math.min(whole.maxZ(), box.maxZ()); z++) {
				buildGround(level, new BlockPos(x, middle().getY(), z));
			}
		}

		BlockPos post = at(POST);

		if (box.isInside(post)) {
			level.addFreshEntityWithPassengers(Barista.create(level, post, doorSide()));
		}
	}

	/** So that nothing hangs in the air, one can walk in, and grass grows where a hill was. */
	private void buildGround(WorldGenLevel level, BlockPos floor) {
		BlockState state = level.getBlockState(floor);

		if (state.is(Blocks.STONE_BRICKS) || state.is(CoffeeWood.PLANKS)) {
			fillBelow(level, floor, Blocks.STONE_BRICKS);
		} else if (level.getBlockState(floor.above()).is(CoffeeWood.LOG) || isWay(floor)) {
			if (!state.isCollisionShapeFullBlock(level, floor)) {
				level.setBlock(floor, Blocks.GRASS_BLOCK.defaultBlockState(), UPDATE);
			}

			fillBelow(level, floor, Blocks.DIRT);
		} else if (floor.getY() - level.getHeight(Heightmap.Types.OCEAN_FLOOR, floor.getX(), floor.getZ()) >= HOLE) {
			level.setBlock(floor, Blocks.GRASS_BLOCK.defaultBlockState(), UPDATE);
			fillBelow(level, floor, Blocks.DIRT);
		} else if (state.is(Blocks.DIRT)) {
			level.setBlock(floor, Blocks.GRASS_BLOCK.defaultBlockState(), UPDATE);
		}
	}

	private boolean isWay(BlockPos floor) {
		BlockPos way = floor.subtract(middle());
		return way.get(doorSide().getAxis()) == WAY * doorSide().getAxisDirection().getStep() && Math.abs(way.get(doorSide().getClockWise().getAxis())) <= WAY_SIDE;
	}

	/** Removes trees that reach into the café, as a whole, and puts out lava next to it. Only what this chunk and the ones around it have. */
	void clear(WorldGenLevel level, ChunkPos chunk) {
		BoundingBox whole = getBoundingBox();
		// The game limits the settings to the chunk that it built last.
		StructurePlaceSettings everywhere = placeSettings.copy().setBoundingBox(null);
		Map<BlockPos, Block> posts = Stream.of(CoffeeWood.LOG, CoffeeWood.STRIPPED_LOG).flatMap(block -> template.filterBlocks(templatePosition, everywhere, block).stream())
				.collect(Collectors.toMap(StructureBlockInfo::pos, info -> info.state().getBlock()));

		for (BlockPos pos : BlockPos.betweenClosed(whole.minX() - FIRE, whole.minY() - FIRE, whole.minZ() - FIRE, whole.maxX() + FIRE, whole.maxY() + SKY, whole.maxZ() + FIRE)) {
			if (!isInReach(level, chunk, pos)) {
				continue;
			}

			if (whole.isInside(pos.atY(Math.min(pos.getY(), whole.maxY())))) {
				removeTree(level, chunk, pos.immutable(), posts);
			}

			if (level.getFluidState(pos).is(FluidTags.LAVA)) {
				level.setBlock(pos, Blocks.DIRT.defaultBlockState(), UPDATE);
			}
		}
	}

	/** While the game builds a chunk, it only lets it change the chunks around it. */
	private static boolean isInReach(WorldGenLevel level, ChunkPos chunk, BlockPos pos) {
		return ChunkPos.containing(pos).getChessboardDistance(chunk) <= 1 && level.isInsideBuildHeight(pos);
	}

	private static boolean isTree(WorldGenLevel level, BlockPos pos, Map<BlockPos, Block> posts) {
		BlockState state = level.getBlockState(pos);
		return (state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)) && !state.is(posts.get(pos));
	}

	private static void removeTree(WorldGenLevel level, ChunkPos chunk, BlockPos start, Map<BlockPos, Block> posts) {
		if (!isTree(level, start, posts)) {
			return;
		}

		ArrayDeque<BlockPos> waiting = new ArrayDeque<>();
		waiting.add(start);

		for (int removed = 0; removed < MAX_TREE && !waiting.isEmpty(); removed++) {
			BlockPos pos = waiting.poll();

			if (!isTree(level, pos, posts)) {
				continue;
			}

			level.setBlock(pos, Blocks.AIR.defaultBlockState(), UPDATE);

			if (level.getBlockState(pos.below()).is(Blocks.DIRT)) {
				level.setBlock(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState(), UPDATE);
			}

			BlockPos.betweenClosedStream(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).filter(next -> isInReach(level, chunk, next) && isTree(level, next, posts))
					.map(BlockPos::immutable).forEach(waiting::add);
		}
	}
}
