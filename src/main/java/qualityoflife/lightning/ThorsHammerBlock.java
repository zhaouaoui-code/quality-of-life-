package qualityoflife.lightning;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** Thor's hammer standing on its head, waiting for lightning. It never breaks for good: whatever happens to it, the hammer drops. */
public class ThorsHammerBlock extends BaseEntityBlock {
	/** The side that whoever put it down looks at. */
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	/** Whether it is charged. */
	public static final BooleanProperty LIT = BlockStateProperties.LIT;

	/** So that everyone can see that the coil was charged. */
	private static final int COIL_DELAY = 10;

	private static final VoxelShape HANDLE = Block.box(7.0, 7.0, 7.0, 9.0, 12.0, 9.0);
	private static final VoxelShape ALONG_X = Shapes.or(Block.box(2.5, 0.0, 4.5, 13.5, 7.0, 11.5), HANDLE, Block.box(5.5, 12.0, 7.0, 10.5, 16.0, 9.0));
	private static final VoxelShape ALONG_Z = Shapes.or(Block.box(4.5, 0.0, 2.5, 11.5, 7.0, 13.5), HANDLE, Block.box(7.0, 12.0, 5.5, 9.0, 16.0, 10.5));

	public ThorsHammerBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIT, false));
	}

	/** Lightning hits the hammer here. */
	static void strike(ServerLevel level, BlockPos pos) {
		if (!charge(level, pos, ThorsHammerItem.SLAMS_PER_STRIKE)) {
			LightningNetwork.crackle(level, pos);
		}
	}

	/** Gives the hammer here some ground slams. Returns whether it had room for any of them. */
	static boolean charge(ServerLevel level, BlockPos pos, int slams) {
		if (!(level.getBlockEntity(pos) instanceof ThorsHammerBlockEntity entity)) {
			return false;
		}

		ItemStack hammer = entity.getHammer();

		if (ThorsHammerItem.addSlams(hammer, slams) == 0) {
			return false;
		}

		entity.setHammer(hammer);
		level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(LIT, true));
		LightningNetwork.crackle(level, pos);
		return true;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		lookForCoil(level, pos);
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
		lookForCoil(level, pos);
	}

	/** A charged coil beside it will give its lightning to the hammer, a moment later. */
	private void lookForCoil(Level level, BlockPos pos) {
		if (!level.isClientSide() && findCoil(level, pos) != null) {
			level.scheduleTick(pos, this, COIL_DELAY);
		}
	}

	private static @Nullable BlockPos findCoil(Level level, BlockPos pos) {
		for (Direction direction : Direction.values()) {
			BlockPos beside = pos.relative(direction);

			if (level.isLoaded(beside) && level.getBlockState(beside).is(Lightning.TESLA_COIL) && level.getBlockState(beside).getValue(TeslaCoilBlock.LIT)) {
				return beside;
			}
		}

		return null;
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		BlockPos coil = findCoil(level, pos);

		if (coil != null && charge(level, pos, ThorsHammerItem.SLAMS_PER_STRIKE)) {
			TeslaCoilBlock.discharge(level, coil);
		}
	}

	/** Anything but a hammer that can be placed is placed against it, like the rod that brings the lightning. */
	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		return stack.getItem() instanceof BlockItem && !(stack.getItem() instanceof ThorsHammerItem)
				? InteractionResult.PASS : super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	/** Picks it up. */
	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!player.mayBuild() || player.isSecondaryUseActive() || ThorsHammerItem.rests(player)) {
			return InteractionResult.PASS;
		}

		ThorsHammerItem.rest(player, ThorsHammerItem.HANDLING_COOLDOWN);

		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof ThorsHammerBlockEntity entity) {
			ItemStack hammer = entity.getHammer();
			level.removeBlock(pos, false);
			level.playSound(null, pos, SoundEvents.HEAVY_CORE_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
			level.gameEvent(player, GameEvent.BLOCK_DESTROY, pos);

			if (hasAlready(player, hammer)) {
				return InteractionResult.SUCCESS;
			}

			if (player.getMainHandItem().isEmpty()) {
				player.setItemInHand(InteractionHand.MAIN_HAND, hammer);
			} else if (player.getInventory().getFreeSlot() >= 0) {
				player.getInventory().setItem(player.getInventory().getFreeSlot(), hammer);
			} else {
				drop(level, pos, hammer);
			}
		}

		return InteractionResult.SUCCESS;
	}

	/** In creative mode it also stays in the hand when it is put down, and one is enough. */
	private static boolean hasAlready(Player player, ItemStack hammer) {
		return player.hasInfiniteMaterials() && player.getInventory().contains(stack -> ItemStack.isSameItemSameComponents(stack, hammer));
	}

	private static void drop(Level level, BlockPos pos, ItemStack hammer) {
		ItemEntity item = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, hammer);
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite())
				.setValue(LIT, ThorsHammerItem.slamsIn(context.getItemInHand()) > 0);
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		return List.of(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof ThorsHammerBlockEntity entity
				? entity.getHammer() : new ItemStack(this));
	}

	/** In creative mode blocks drop nothing, but one that is charged or has a name is not lost. */
	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && player.preventsBlockDrops()
				&& level.getBlockEntity(pos) instanceof ThorsHammerBlockEntity entity
				&& !entity.collectComponents().isEmpty() && !hasAlready(player, entity.getHammer())) {
			drop(level, pos, entity.getHammer());
		}

		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (!state.getValue(LIT)) {
			return;
		}

		if (random.nextInt(4) == 0) {
			level.addParticle(ParticleTypes.ELECTRIC_SPARK, pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble() * 0.7,
					pos.getZ() + random.nextDouble(), 0.0, 0.05, 0.0);
		}

		if (random.nextInt(30) == 0) {
			level.playLocalSound(pos, SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.BLOCKS, 0.25F, 1.6F + random.nextFloat() * 0.4F, false);
		}
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(FACING).getAxis() == Direction.Axis.Z ? ALONG_X : ALONG_Z;
	}

	/** Mobs walk around it. */
	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new ThorsHammerBlockEntity(pos, state);
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, LIT);
	}
}
