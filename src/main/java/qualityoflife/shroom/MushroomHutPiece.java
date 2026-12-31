package qualityoflife.shroom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import qualityoflife.QualityOfLife;

/** The whole hut. Its blocks are in the file structure/mushroom_hut.nbt, whose door is in the south. */
public class MushroomHutPiece extends TemplateStructurePiece {
	private static final Identifier TEMPLATE = QualityOfLife.id("mushroom_hut");
	private static final String ROTATION = "Rot";
	/** How many blocks there are from the floor to the top of the cap, with both of them. */
	static final int HEIGHT = 21;
	/** The middle of the floor in the file. */
	private static final BlockPos MIDDLE = new BlockPos(13, 0, 13);

	/** How far from the middle the hut has a ground of its own, and how far the path in front of the door goes. */
	private static final double FOOT_RADIUS = 11.3;
	private static final int PATH_END = 13;
	private static final double WALL_INSIDE = 7.5;
	private static final double WALL_OUTSIDE = 9.0;
	/** How far down the foundation goes, in blocks. */
	private static final int DEEPEST = 24;

	public MushroomHutPiece(StructureTemplateManager templates, BlockPos middle, Rotation rotation) {
		super(Shrooms.MUSHROOM_HUT_PIECE, 0, templates, TEMPLATE, TEMPLATE.toString(), settings(rotation), middle.subtract(MIDDLE));
	}

	public MushroomHutPiece(StructureTemplateManager templates, CompoundTag tag) {
		super(Shrooms.MUSHROOM_HUT_PIECE, tag, templates, id -> settings(tag.read(ROTATION, Rotation.LEGACY_CODEC).orElse(Rotation.NONE)));
	}

	/** All blocks in the file already know their neighbors, and beds must not notice that their other half comes with the next chunk. */
	private static StructurePlaceSettings settings(Rotation rotation) {
		return new StructurePlaceSettings().setRotation(rotation).setRotationPivot(MIDDLE).setKnownShape(true).setIgnoreEntities(true)
				.setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
	}

	static Direction doorSide(Rotation rotation) {
		return rotation.rotate(Direction.SOUTH);
	}

	/** The middle of the floor. */
	public BlockPos middle() {
		return templatePosition.offset(MIDDLE);
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		super.addAdditionalSaveData(context, tag);
		tag.store(ROTATION, Rotation.LEGACY_CODEC, getRotation());
	}

	/** The game shapes the ground so that it ends below this box. Without the floor in it, one walks in without a step. */
	@Override
	public BoundingBox getBoundingBox() {
		BoundingBox box = super.getBoundingBox();
		return new BoundingBox(box.minX(), box.minY() + 1, box.minZ(), box.maxX(), box.maxY(), box.maxZ());
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos pos) {
		super.postProcess(level, structures, generator, random, box, chunk, pos);
		BlockPos middle = middle();
		Direction door = doorSide(getRotation());

		for (int x = Math.max(middle.getX() - PATH_END, box.minX()); x <= Math.min(middle.getX() + PATH_END, box.maxX()); x++) {
			for (int z = Math.max(middle.getZ() - PATH_END, box.minZ()); z <= Math.min(middle.getZ() + PATH_END, box.maxZ()); z++) {
				int right = x - middle.getX();
				int down = z - middle.getZ();
				double distance = Math.hypot(right, down);
				boolean isPath = right * door.getStepX() + down * door.getStepZ() > 0 && Math.abs(right * door.getStepZ() + down * door.getStepX()) <= 1;

				if (distance <= FOOT_RADIUS || isPath) {
					fillBelow(level, new BlockPos(x, middle.getY(), z), distance > WALL_INSIDE && distance < WALL_OUTSIDE ? Blocks.MUSHROOM_STEM : Blocks.DIRT);
				}
			}
		}
	}

	/** So that nothing of the hut hangs in the air or stands in the water. */
	private static void fillBelow(WorldGenLevel level, BlockPos floor, Block block) {
		BlockPos.MutableBlockPos pos = floor.mutable();

		for (int depth = 1; depth <= DEEPEST && floor.getY() - depth > level.getMinY(); depth++) {
			BlockState state = level.getBlockState(pos.setY(floor.getY() - depth));

			if (!state.isAir() && !state.canBeReplaced() && state.getFluidState().isEmpty()) {
				return;
			}

			level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	@Override
	protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level, RandomSource random, BoundingBox box) {
	}
}
