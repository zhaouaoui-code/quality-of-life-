package qualityoflife.building;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/** A whole building out of one file, whose door is in the south. The lowest blocks in the file are the floor, which takes the place of the ground. */
public abstract class BuildingPiece extends TemplateStructurePiece {
	private static final String ROTATION = "Rot";
	/** How far down the foundation goes, in blocks. */
	private static final int DEEPEST = 24;

	/** @param middle where the middle of the floor is in the world */
	protected BuildingPiece(StructurePieceType type, StructureTemplateManager templates, Identifier file, BlockPos middleInFile, BlockPos middle, Rotation rotation) {
		super(type, 0, templates, file, file.toString(), settings(rotation, middleInFile), middle.subtract(middleInFile));
	}

	protected BuildingPiece(StructurePieceType type, StructureTemplateManager templates, BlockPos middleInFile, CompoundTag tag) {
		super(type, tag, templates, id -> settings(tag.read(ROTATION, Rotation.LEGACY_CODEC).orElse(Rotation.NONE), middleInFile));
	}

	/** All blocks in the file already know their neighbors, and beds must not notice that their other half comes with the next chunk. */
	private static StructurePlaceSettings settings(Rotation rotation, BlockPos middleInFile) {
		return new StructurePlaceSettings().setRotation(rotation).setRotationPivot(middleInFile).setKnownShape(true).setIgnoreEntities(true)
				.setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
	}

	public static BuildingPiece of(StructureStart start) {
		return (BuildingPiece) start.getPieces().getFirst();
	}

	protected abstract Building building();

	/** The middle of the floor. */
	public BlockPos middle() {
		return templatePosition.offset(placeSettings.getRotationPivot());
	}

	public Direction doorSide() {
		return doorSide(getRotation());
	}

	public static Direction doorSide(Rotation rotation) {
		return rotation.rotate(Direction.SOUTH);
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

	/** So that nothing of the building hangs in the air or stands in the water, on plants or in a tree. */
	protected static void fillBelow(WorldGenLevel level, BlockPos floor, Block block) {
		BlockPos.MutableBlockPos pos = floor.mutable();

		for (int depth = 1; depth <= DEEPEST && floor.getY() - depth > level.getMinY(); depth++) {
			BlockState state = level.getBlockState(pos.setY(floor.getY() - depth));

			if (state.isCollisionShapeFullBlock(level, pos) && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES)) {
				return;
			}

			level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	@Override
	protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level, RandomSource random, BoundingBox box) {
	}
}
