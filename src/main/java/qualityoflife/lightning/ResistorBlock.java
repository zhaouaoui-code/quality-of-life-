package qualityoflife.lightning;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Stops lightning until a redstone signal opens it. The next signal closes it again, like a copper bulb changes its light.
 * Lightning runs straight through it, and redstone comes in at the other two sides. It turns by itself to fit what is beside it.
 */
public class ResistorBlock extends Block {
	/** The direction in which lightning runs through it. */
	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
	/** Whether it lets lightning through. */
	public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
	/** Whether it has a redstone signal right now. */
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

	// How much a neighbor turns it. One wire outweighs redstone at the other end and copper at both sides.
	private static final int WIRE_PULL = 5;
	private static final int REDSTONE_PULL = 2;
	private static final int COPPER_PULL = 1;

	private static final VoxelShape BODY_X = Block.box(2.0, 0.0, 4.0, 14.0, 5.0, 12.0);
	private static final VoxelShape BODY_Z = Block.box(4.0, 0.0, 2.0, 12.0, 5.0, 14.0);
	private static final VoxelShape LAMP = Block.box(6.0, 5.0, 6.0, 10.0, 7.0, 10.0);
	/** With the lamp on top, the two ends of wire and the two flat strips of redstone. */
	private static final VoxelShape SHAPE_X = Shapes.or(BODY_X, LAMP, Block.box(0.0, 0.0, 7.0, 16.0, 2.0, 9.0), Block.box(6.0, 0.0, 0.0, 10.0, 1.0, 16.0));
	private static final VoxelShape SHAPE_Z = Shapes.or(BODY_Z, LAMP, Block.box(7.0, 0.0, 0.0, 9.0, 2.0, 16.0), Block.box(0.0, 0.0, 6.0, 16.0, 1.0, 10.0));

	public ResistorBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.X).setValue(OPEN, false).setValue(POWERED, false));
	}

	/** Without anything beside it, lightning will run in the direction in which the player looks. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		BlockState state = defaultBlockState().setValue(AXIS, findAxis(level, pos, context.getHorizontalDirection().getAxis()));
		return state.setValue(POWERED, hasSignal(level, pos, state));
	}

	/**
	 * Which way the neighbors turn it, or the way it is now if they don't care. This only looks at what kind of blocks
	 * they are and never at anything that it changes itself, so it can't go on turning forever.
	 */
	private static Direction.Axis findAxis(BlockGetter level, BlockPos pos, Direction.Axis now) {
		int balance = 0;

		for (Direction direction : Direction.Plane.HORIZONTAL) {
			int pull = findPull(level.getBlockState(pos.relative(direction)));
			balance += direction.getAxis() == Direction.Axis.X ? pull : -pull;
		}

		return balance == 0 ? now : balance > 0 ? Direction.Axis.X : Direction.Axis.Z;
	}

	/** How much a neighbor wants lightning on its side, or less than nothing if it wants to be on a redstone side. */
	private static int findPull(BlockState neighbor) {
		Block block = neighbor.getBlock();

		if (block instanceof CopperWireBlock || block instanceof LightningRodBlock || block instanceof TeslaCoilBlock || block instanceof BatteryBlock) {
			return WIRE_PULL;
		}

		if (block instanceof ResistorBlock || neighbor.is(Lightning.ELECTRIFIABLE)) {
			return COPPER_PULL;
		}

		return isRedstone(neighbor) ? -REDSTONE_PULL : 0;
	}

	/** Dust says that it is no source while it finds out how strong it is. */
	private static boolean isRedstone(BlockState state) {
		return state.is(Blocks.REDSTONE_WIRE) || state.isSignalSource();
	}

	/** Whether lightning goes in and out in that direction. It never does above and below. */
	static boolean isEnd(BlockState state, Direction direction) {
		return direction.getAxis() == state.getValue(AXIS);
	}

	private static boolean isRedstoneSide(BlockState state, Direction direction) {
		return direction.getAxis().isHorizontal() && !isEnd(state, direction);
	}

	/** Dust that runs past bends to its redstone sides, but not to its ends. */
	@Override
	protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos, @Nullable Direction direction) {
		return direction != null && isRedstoneSide(state, direction);
	}

	private static boolean hasSignal(Level level, BlockPos pos, BlockState state) {
		return Direction.Plane.HORIZONTAL.stream().anyMatch(side -> isRedstoneSide(state, side) && level.hasSignal(pos.relative(side), side));
	}

	/**
	 * Turns it. Only redstone that was just placed there can bring a new signal, if there was none before. Everything else
	 * may uncover one that has been there for a while, so then it is marked as powered already, until {@link #onPlace} has
	 * a look. The client never calls that and would show a signal that isn't there, so it leaves this to the server.
	 */
	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
			Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
		Direction.Axis axis = findAxis(level, pos, state.getValue(AXIS));

		if (axis == state.getValue(AXIS)) {
			return state;
		}

		BlockState turned = state.setValue(AXIS, axis);
		return level.isClientSide() ? turned : turned.setValue(POWERED, state.getValue(POWERED) || !isRedstone(neighbor));
	}

	/** Also when it has turned. A signal that is already there when a command places it or a piston pushes it there is no new one. */
	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		if (!oldState.is(this)) {
			if (state.getValue(POWERED) != hasSignal(level, pos, state)) {
				level.setBlockAndUpdate(pos, state.cycle(POWERED));
			}
		} else if (state.getValue(AXIS) != oldState.getValue(AXIS)) {
			checkSignal(level, pos, state);
		}
	}

	/** Comes before {@link #updateShape}. If that is about to turn it, a signal at its old sides doesn't count any more. */
	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
		if (findAxis(level, pos, state.getValue(AXIS)) == state.getValue(AXIS)) {
			checkSignal(level, pos, state);
		}
	}

	/** Every new signal opens or closes it. */
	private static void checkSignal(Level level, BlockPos pos, BlockState state) {
		if (level instanceof ServerLevel serverLevel && state.getValue(POWERED) != hasSignal(level, pos, state)) {
			boolean open = state.getValue(OPEN);

			if (!state.getValue(POWERED)) {
				open = !open;
				playChange(serverLevel, pos, open);
			}

			level.setBlockAndUpdate(pos, state.cycle(POWERED).setValue(OPEN, open));
		}
	}

	private static void playChange(ServerLevel level, BlockPos pos, boolean open) {
		level.playSound(null, pos, open ? SoundEvents.COPPER_BULB_TURN_ON : SoundEvents.COPPER_BULB_TURN_OFF, SoundSource.BLOCKS, 1.0F, 1.2F);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4, 0.1, 0.1, 0.1, 0.05);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(AXIS) == Direction.Axis.X ? SHAPE_X : SHAPE_Z;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(AXIS) == Direction.Axis.X ? BODY_X : BODY_Z;
	}

	/** Mirrored it stays the same. */
	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(AXIS, rotation.rotate(state.getValue(AXIS).getPositive()).getAxis());
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS, OPEN, POWERED);
	}
}
