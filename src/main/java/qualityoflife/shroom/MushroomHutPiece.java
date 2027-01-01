package qualityoflife.shroom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import qualityoflife.QualityOfLife;
import qualityoflife.building.Building;
import qualityoflife.building.BuildingPiece;

/** The whole hut. Its blocks are in the file structure/mushroom_hut.nbt. */
public class MushroomHutPiece extends BuildingPiece {
	private static final Identifier FILE = QualityOfLife.id("mushroom_hut");
	/** How many blocks there are from the floor to the top of the cap, with both of them. */
	static final int HEIGHT = 21;
	/** The middle of the floor in the file. */
	private static final BlockPos MIDDLE = new BlockPos(13, 0, 13);

	/** How far from the middle the hut has a ground of its own, and how far the path in front of the door goes. */
	private static final double FOOT_RADIUS = 11.3;
	private static final int PATH_END = 13;
	private static final double WALL_INSIDE = 7.5;
	private static final double WALL_OUTSIDE = 9.0;

	public MushroomHutPiece(StructureTemplateManager templates, BlockPos middle, Rotation rotation) {
		super(Shrooms.MUSHROOM_HUT_PIECE, templates, FILE, MIDDLE, middle, rotation);
	}

	public MushroomHutPiece(StructureTemplateManager templates, CompoundTag tag) {
		super(Shrooms.MUSHROOM_HUT_PIECE, templates, MIDDLE, tag);
	}

	@Override
	protected Building building() {
		return Shrooms.HUT;
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos pos) {
		super.postProcess(level, structures, generator, random, box, chunk, pos);
		BlockPos middle = middle();
		Direction door = doorSide();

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
}
