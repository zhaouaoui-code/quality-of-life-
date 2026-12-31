package villagersandbuckets.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** A small village for the pictures, seen from the origin to the south. */
final class VillageScene {
	private static final int HOUSE_FRONT = 14;
	private static final int HOUSE_BACK = 19;
	private final ServerLevel level;
	private final int floor;

	private VillageScene(ServerLevel level, int floor) {
		this.level = level;
		this.floor = floor;
	}

	static void build(ServerLevel level, int floor) {
		VillageScene scene = new VillageScene(level, floor);
		scene.paths();
		scene.house(-14, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_STAIRS);
		scene.house(-3, Blocks.OAK_PLANKS, Blocks.SPRUCE_STAIRS);
		scene.house(8, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_STAIRS);
		scene.workstations();
		scene.garden();
	}

	private void paths() {
		for (int z = -2; z < HOUSE_FRONT; z++) {
			for (int x = -1; x <= 1; x++) {
				set(x, -1, z, Blocks.DIRT_PATH);
			}
		}

		for (int x = -12; x <= 12; x++) {
			set(x, -1, 10, Blocks.DIRT_PATH);
			set(x, -1, 11, Blocks.DIRT_PATH);
		}

		for (int z = 12; z < HOUSE_FRONT; z++) {
			set(-11, -1, z, Blocks.DIRT_PATH);
			set(11, -1, z, Blocks.DIRT_PATH);
		}
	}

	private void workstations() {
		set(2, 0, 6, Blocks.POLISHED_ANDESITE);
		set(2, 1, 6, Blocks.BREWING_STAND);
		set(4, 0, 6, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, Direction.NORTH));
		set(-2, 0, 6, Blocks.GRINDSTONE.defaultBlockState().setValue(GrindstoneBlock.FACE, AttachFace.FLOOR).setValue(GrindstoneBlock.FACING, Direction.NORTH));
	}

	private void garden() {
		for (int side : new int[] {-1, 1}) {
			set(5 * side, 0, 9, Blocks.OAK_FENCE);
			set(5 * side, 1, 9, Blocks.OAK_FENCE);
			set(5 * side, 2, 9, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
			tree(6 * side, 14);
		}

		set(7, 0, 8, Blocks.HAY_BLOCK);
		set(8, 0, 8, Blocks.HAY_BLOCK);
		set(8, 1, 8, Blocks.HAY_BLOCK);
		set(-8, 0, 9, Blocks.HAY_BLOCK);
		int[][] flowers = {{3, 8}, {6, 6}, {-4, 7}, {-6, 5}, {-3, 9}, {9, 6}};
		Block[] kinds = {Blocks.POPPY, Blocks.OXEYE_DAISY, Blocks.CORNFLOWER};

		for (int i = 0; i < flowers.length; i++) {
			set(flowers[i][0], 0, flowers[i][1], kinds[i % kinds.length]);
		}

		for (int[] place : new int[][] {{4, 8}, {5, 5}, {7, 5}, {-5, 8}, {-4, 5}, {-7, 7}, {3, 12}, {-3, 12}, {9, 12}, {-9, 8}, {6, 3}, {-5, 3}}) {
			set(place[0], 0, place[1], Blocks.SHORT_GRASS);
		}
	}

	private void tree(int x, int z) {
		for (int y = 3; y <= 6; y++) {
			int reach = y < 5 ? 2 : 1;

			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					// Between the houses there is little room, and no tree is a perfect box.
					if (Math.abs(dx) + Math.abs(dz) < reach * 2 && level.getBlockState(at(x + dx, y, z + dz)).isAir()) {
						set(x + dx, y, z + dz, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
					}
				}
			}
		}

		for (int y = 0; y <= 5; y++) {
			set(x, y, z, Blocks.OAK_LOG);
		}
	}

	/** Seven blocks wide and six deep, with the door in the middle of the front. */
	private void house(int left, Block planks, Block roof) {
		int right = left + 6;

		for (int x = left; x <= right; x++) {
			for (int z = HOUSE_FRONT; z <= HOUSE_BACK; z++) {
				boolean corner = (x == left || x == right) && (z == HOUSE_FRONT || z == HOUSE_BACK);
				boolean wall = x == left || x == right || z == HOUSE_FRONT || z == HOUSE_BACK;
				set(x, -1, z, Blocks.COBBLESTONE);

				for (int y = 0; wall && y < 4; y++) {
					set(x, y, z, corner ? Blocks.OAK_LOG : y == 0 ? Blocks.COBBLESTONE : planks);
				}
			}
		}

		BlockState pane = Blocks.GLASS_PANE.defaultBlockState().setValue(CrossCollisionBlock.EAST, true).setValue(CrossCollisionBlock.WEST, true);
		set(left + 1, 2, HOUSE_FRONT, pane);
		set(right - 1, 2, HOUSE_FRONT, pane);
		BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
		set(left + 3, 0, HOUSE_FRONT, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		set(left + 3, 1, HOUSE_FRONT, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));

		// The roof looks to the front and to the back, one row further out than the walls.
		for (int row = 0; row < 4; row++) {
			for (int x = left - 1; x <= right + 1; x++) {
				set(x, 3 + row, HOUSE_FRONT - 1 + row, roof.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
				set(x, 3 + row, HOUSE_BACK + 1 - row, roof.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
			}

			for (int z = HOUSE_FRONT + row; z <= HOUSE_BACK - row; z++) {
				set(left, 3 + row, z, row == 0 ? Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z) : planks.defaultBlockState());
				set(right, 3 + row, z, row == 0 ? Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z) : planks.defaultBlockState());
			}
		}
	}

	private BlockPos at(int x, int y, int z) {
		return new BlockPos(x, floor + y, z);
	}

	private void set(int x, int y, int z, Block block) {
		set(x, y, z, block.defaultBlockState());
	}

	/** Every block looks exactly as it is given here, whatever is beside it. */
	private void set(int x, int y, int z, BlockState state) {
		level.setBlock(at(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}
}
