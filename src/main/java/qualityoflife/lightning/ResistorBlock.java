package qualityoflife.lightning;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** Stops lightning until a redstone signal opens it. The next signal closes it again, like a copper bulb changes its light. */
public class ResistorBlock extends Block {
	/** Whether it lets lightning through. */
	public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
	/** Whether it has a redstone signal right now. */
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

	private static final VoxelShape BODY = Block.box(2.0, 0.0, 2.0, 14.0, 5.0, 14.0);
	/** With the lamp on top and the four ends of wire. */
	private static final VoxelShape SHAPE = Shapes.or(BODY, Block.box(6.0, 5.0, 6.0, 10.0, 7.0, 10.0),
			Block.box(7.0, 0.0, 0.0, 9.0, 2.0, 16.0), Block.box(0.0, 0.0, 7.0, 16.0, 2.0, 9.0));

	public ResistorBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(OPEN, false).setValue(POWERED, false));
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
	}

	/** A signal that is already there when it is placed, or pushed there by a piston, is no new one. */
	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		if (!oldState.is(this) && state.getValue(POWERED) != level.hasNeighborSignal(pos)) {
			level.setBlock(pos, state.cycle(POWERED), UPDATE_CLIENTS);
		}
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
		if (level instanceof ServerLevel serverLevel && state.getValue(POWERED) != level.hasNeighborSignal(pos)) {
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
		return SHAPE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return BODY;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(OPEN, POWERED);
	}
}
