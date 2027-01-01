package qualityoflife.coffee;

import java.util.List;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/** Sticks with a net of string, in which up to nine coffee berries dry in the sun. Whoever panned for gold with it takes the gold out here. */
public class PanBlock extends BaseEntityBlock implements SimpleWaterloggedBlock {
	/** Or the river would wash it away when someone puts it down where they were panning. */
	private static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
	private static final VoxelShape SHAPE = Block.column(15.0, 0.0, 4.0);

	public PanBlock(Properties properties) {
		super(properties);
		registerDefaultState(this.stateDefinition.any().setValue(WATERLOGGED, false));
	}

	static void initialize() {
		// If there is something in the other hand, the game does not ask the block when someone sneaks.
		QualityOfLife.registerLast(UseBlockCallback.EVENT, (player, level, hand, hit) -> {
			boolean emptiesPan = hand == InteractionHand.MAIN_HAND && player.getMainHandItem().isEmpty() && player.isSecondaryUseActive() && !player.isSpectator();

			if (!emptiesPan || !(level.getBlockEntity(hit.getBlockPos()) instanceof PanBlockEntity pan) || pan.isEmpty()) {
				return InteractionResult.PASS;
			}

			if (level instanceof ServerLevel serverLevel && pan.click(serverLevel, false)) {
				give(serverLevel, player, pan, pan.takeOutEverything());
			}

			return InteractionResult.SUCCESS;
		});
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(WATERLOGGED);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).is(Fluids.WATER));
	}

	@Override
	protected FluidState getFluidState(BlockState state) {
		return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos near, BlockState nearState, RandomSource random) {
		if (state.getValue(WATERLOGGED)) {
			ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
		}

		return super.updateShape(state, level, ticks, pos, side, near, nearState, random);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);

		if (level.getBlockEntity(pos) instanceof PanBlockEntity pan) {
			pan.wasPlaced();
		}
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		// Metal comes out first, whatever is in the hand.
		if (level.getBlockEntity(pos) instanceof PanBlockEntity pan && pan.getMetal() != null) {
			return useWithoutItem(state, level, pos, player, hit);
		}

		Roast roast = Roast.of(stack);

		if (roast != null && roast != Roast.DARK && level.getBlockEntity(pos) instanceof PanBlockEntity pan && pan.hasRoom()) {
			if (level instanceof ServerLevel serverLevel && pan.click(serverLevel, true)) {
				pan.put(roast);
				stack.consume(1, player);
				level.playSound(null, pos, SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.BLOCKS, 0.7F, 1.2F + level.getRandom().nextFloat() * 0.2F);
				level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
			}

			return InteractionResult.SUCCESS;
		}

		if (stack.getItem() instanceof BlockItem) {
			return InteractionResult.PASS;
		}

		// What an item does to blocks comes first, such as a spawn egg. As in the game itself, creative mode keeps the item.
		int count = stack.getCount();
		InteractionResult used = stack.useOn(new UseOnContext(player, hand, hit));

		if (player.hasInfiniteMaterials()) {
			stack.setCount(count);
		}

		return used.consumesAction() ? used : super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!(level.getBlockEntity(pos) instanceof PanBlockEntity pan) || pan.isEmpty()) {
			return InteractionResult.PASS;
		}

		if (level instanceof ServerLevel serverLevel && pan.click(serverLevel, false)) {
			Roast strongest = pan.strongest();

			if (pan.getMetal() != null) {
				give(serverLevel, player, pan, pan.takeOutMetal());
			} else if (strongest == Roast.BERRY) {
				player.sendOverlayMessage(explain(level, pos, pan));
			} else {
				give(serverLevel, player, pan, pan.takeOut(strongest));
			}
		}

		return InteractionResult.SUCCESS;
	}

	/** What doesn't fit into their pockets falls down. */
	private static void give(ServerLevel level, Player player, PanBlockEntity pan, List<ItemStack> taken) {
		taken.forEach(stack -> player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY));
		level.playSound(null, pan.getBlockPos(), SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 0.7F, 1.2F + level.getRandom().nextFloat() * 0.2F);
		level.gameEvent(player, GameEvent.BLOCK_CHANGE, pan.getBlockPos());
	}

	/** Why there is nothing to take out yet. */
	private Component explain(Level level, BlockPos pos, PanBlockEntity pan) {
		if (!PanBlockEntity.hasSun(level)) {
			return Component.translatable(getDescriptionId() + ".no_sun");
		}

		if (!level.canSeeSky(pos)) {
			return Component.translatable(getDescriptionId() + ".no_sky");
		}

		int sun = pan.sunUntilRoasted();

		if (sun < Roast.TICKS_OF_SUN_PER_DAY) {
			return Component.translatable(getDescriptionId() + ".soon");
		}

		int days = Mth.positiveCeilDiv(sun, Roast.TICKS_OF_SUN_PER_DAY);
		return days == 1 ? Component.translatable(getDescriptionId() + ".day") : Component.translatable(getDescriptionId() + ".days", days);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new PanBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, Coffee.PAN_ENTITY, PanBlockEntity::tick);
	}
}
