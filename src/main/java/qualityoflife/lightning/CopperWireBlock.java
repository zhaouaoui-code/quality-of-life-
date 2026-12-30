package qualityoflife.lightning;

import java.util.Map;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Leads lightning over the ground, up and down steps and up walls. It lies and connects like redstone wire, but it can
 * also stand on another wire, and it has nothing to do with redstone.
 */
public class CopperWireBlock extends Block {
	public static final EnumProperty<WireSide> NORTH = EnumProperty.create("north", WireSide.class);
	public static final EnumProperty<WireSide> EAST = EnumProperty.create("east", WireSide.class);
	public static final EnumProperty<WireSide> SOUTH = EnumProperty.create("south", WireSide.class);
	public static final EnumProperty<WireSide> WEST = EnumProperty.create("west", WireSide.class);
	/** Whether it goes on to the block above. */
	public static final BooleanProperty UP = BlockStateProperties.UP;
	/** Whether lightning runs through it right now. */
	public static final BooleanProperty LIT = BlockStateProperties.LIT;

	private static final Map<Direction, EnumProperty<WireSide>> SIDES = Map.of(
			Direction.NORTH, NORTH, Direction.EAST, EAST, Direction.SOUTH, SOUTH, Direction.WEST, WEST);
	/** Its glow changes nothing for the blocks around it. */
	private static final int GLOW_FLAGS = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;

	private final Function<BlockState, VoxelShape> shapes;

	public CopperWireBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(NORTH, WireSide.NONE).setValue(EAST, WireSide.NONE)
				.setValue(SOUTH, WireSide.NONE).setValue(WEST, WireSide.NONE).setValue(UP, false).setValue(LIT, false));
		this.shapes = makeShapes();
	}

	/** A bit wider than the wire looks, so that it is easy to aim at. */
	private Function<BlockState, VoxelShape> makeShapes() {
		VoxelShape core = Block.column(6.0, 0.0, 3.0);
		VoxelShape post = Block.column(6.0, 0.0, 16.0);
		Map<Direction, VoxelShape> arms = Shapes.rotateHorizontal(Block.box(5.0, 0.0, 0.0, 11.0, 2.0, 8.0));
		Map<Direction, VoxelShape> climbing = Shapes.rotateHorizontal(Block.box(5.0, 0.0, 0.0, 11.0, 16.0, 1.0));

		return getShapeForEachState(state -> {
			VoxelShape shape = state.getValue(UP) ? post : core;

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				WireSide side = state.getValue(SIDES.get(direction));

				if (side.isConnected()) {
					shape = Shapes.or(shape, arms.get(direction));
				}

				if (side == WireSide.UP) {
					shape = Shapes.or(shape, climbing.get(direction));
				}
			}

			return shape;
		}, LIT);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return this.shapes.apply(state);
	}

	/**
	 * Whether a wire is connected to this block, which is next to it in that direction. A wire that lies on a battery
	 * or on a copper floor touches it. Levers are only reached from the side, and resistors only at their two ends.
	 */
	static boolean connects(BlockState other, Direction direction) {
		return LightningNetwork.isPart(other, direction) && !(other.getBlock() instanceof LeverBlock && direction.getAxis().isVertical());
	}

	/** Whether a wire here goes on to one that lies on top of the block beside it. */
	static boolean goesUp(BlockGetter level, BlockPos pos, Direction direction) {
		BlockPos beside = pos.relative(direction);
		return level.getBlockState(beside.above()).is(Lightning.COPPER_WIRE) && isStepFree(level, pos, beside);
	}

	/** The same from the other end: whether a wire here goes on to one beside the block that it lies on. */
	static boolean goesDown(BlockGetter level, BlockPos pos, Direction direction) {
		BlockPos lower = pos.relative(direction).below();
		return level.getBlockState(lower).is(Lightning.COPPER_WIRE) && isStepFree(level, lower, pos.below());
	}

	/**
	 * Whether nothing is in the way between a wire and one on the step beside it. Anything that the lower wire connects
	 * to above itself is in the way too.
	 */
	private static boolean isStepFree(BlockGetter level, BlockPos lower, BlockPos step) {
		BlockPos above = lower.above();
		BlockState state = level.getBlockState(above);
		return !connects(state, Direction.UP) && !state.isRedstoneConductor(level, above) && canLieOn(level, step);
	}

	private static boolean canLieOn(BlockGetter level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isFaceSturdy(level, pos, Direction.UP) || state.is(Blocks.HOPPER);
	}

	private static WireSide findSide(BlockGetter level, BlockPos pos, Direction direction) {
		BlockPos beside = pos.relative(direction);
		BlockState state = level.getBlockState(beside);

		if (goesUp(level, pos, direction)) {
			return state.isFaceSturdy(level, beside, direction.getOpposite()) ? WireSide.UP : WireSide.SIDE;
		}

		if (connects(state, direction)) {
			return isThin(state) ? WireSide.FAR : WireSide.SIDE;
		}

		return goesDown(level, pos, direction) ? WireSide.SIDE : WireSide.NONE;
	}

	/** Whether there is only something in the middle of the block, away from its edges. */
	private static boolean isThin(BlockState state) {
		if (state.getBlock() instanceof LightningRodBlock) {
			return state.getValue(LightningRodBlock.FACING).getAxis().isVertical();
		}

		return state.getBlock() instanceof ThorsHammerBlock || state.getBlock() instanceof LeverBlock && state.getValue(LeverBlock.FACE) != AttachFace.WALL;
	}

	private static BlockState withConnections(BlockState state, BlockGetter level, BlockPos pos) {
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			state = state.setValue(SIDES.get(direction), findSide(level, pos, direction));
		}

		return state.setValue(UP, connects(level.getBlockState(pos.above()), Direction.UP));
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return withConnections(defaultBlockState(), context.getLevel(), context.getClickedPos());
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return level.getBlockState(pos.below()).is(this) || canLieOn(level, pos.below());
	}

	/** Whatever is above or below decides about all four steps, and what is at a side only about that side. */
	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
			Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
		if (direction.getAxis().isHorizontal()) {
			return state.setValue(SIDES.get(direction), findSide(level, pos, direction));
		}

		return state.canSurvive(level, pos) ? withConnections(state, level, pos) : Blocks.AIR.defaultBlockState();
	}

	/** Tells the wires a step higher and lower, which are no neighbors for the game. Redstone wire does the same. */
	@Override
	protected void updateIndirectNeighbourShapes(BlockState state, LevelAccessor level, BlockPos pos, int updateFlags, int updateLimit) {
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			BlockPos beside = pos.relative(direction);

			if (state.getValue(SIDES.get(direction)).isConnected() && !level.getBlockState(beside).is(this)) {
				updateStep(level, beside.below(), direction.getOpposite(), updateFlags, updateLimit);
				updateStep(level, beside.above(), direction.getOpposite(), updateFlags, updateLimit);
			}
		}
	}

	private void updateStep(LevelAccessor level, BlockPos step, Direction back, int updateFlags, int updateLimit) {
		if (level.getBlockState(step).is(this)) {
			BlockPos neighbor = step.relative(back);
			level.neighborShapeChanged(back, step, neighbor, level.getBlockState(neighbor), updateFlags, updateLimit);
		}
	}

	/** Lets it glow, or stop glowing. */
	static void setLit(ServerLevel level, BlockPos pos, BlockState state, boolean lit) {
		if (state.getValue(LIT) != lit) {
			level.setBlock(pos, state.setValue(LIT, lit), GLOW_FLAGS);
		}
	}

	/** One that was placed glowing, by a command for example, stops soon too. */
	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		if (state.getValue(LIT) && !level.getBlockTicks().hasScheduledTick(pos, this)) {
			level.scheduleTick(pos, this, LightningNetwork.GLOW_TICKS);
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		int left = LightningNetwork.glowTicksLeft(level, pos);

		if (left > 0) {
			level.scheduleTick(pos, this, left);
		} else {
			setLit(level, pos, state, false);
		}
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return moveSides(state, rotation::rotate);
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return moveSides(state, mirror::mirror);
	}

	private static BlockState moveSides(BlockState state, Function<Direction, Direction> move) {
		BlockState moved = state;

		for (Direction direction : Direction.Plane.HORIZONTAL) {
			moved = moved.setValue(SIDES.get(move.apply(direction)), state.getValue(SIDES.get(direction)));
		}

		return moved;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(NORTH, EAST, SOUTH, WEST, UP, LIT);
	}
}
