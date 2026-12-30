package qualityoflife.lightning;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/** Stores lightning, and keeps the copper floors it is connected to electrified with it. */
public class BatteryBlock extends BaseEntityBlock {
	private static final int QUARTERS = 4;

	/** Where the gauge is. */
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	/** How many bars the gauge shows. */
	public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, QUARTERS);
	public static final BooleanProperty ON = BooleanProperty.create("on");

	public BatteryBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(CHARGE, 0).setValue(ON, true));
	}

	/** How many quarters of a full battery this charge is, rounded up, so that only an empty one shows nothing. */
	static int quarters(int charge) {
		return Mth.positiveCeilDiv(charge * QUARTERS, BatteryBlockEntity.FULL);
	}

	/** How long a charge powers one floor, in Minecraft days. */
	public static Component describe(int charge) {
		int tenths = Mth.positiveCeilDiv(charge * 10, BatteryBlockEntity.TICKS_PER_DAY);

		if (tenths == 10) {
			return Component.translatable("block.quality_of_life.battery.day");
		}

		return Component.translatable("block.quality_of_life.battery.days", tenths % 10 == 0 ? "" + tenths / 10 : tenths / 10 + "." + tenths % 10);
	}

	/** Switches it on or off, but a block in the hand is placed against it, and a hammer is charged. */
	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		if (stack.getItem() instanceof ThorsHammerItem) {
			if (level instanceof ServerLevel serverLevel && level.getBlockEntity(pos) instanceof BatteryBlockEntity battery) {
				player.sendOverlayMessage(chargeHammer(serverLevel, battery, stack));
			}

			return InteractionResult.SUCCESS;
		}

		return stack.getItem() instanceof BlockItem ? InteractionResult.PASS : super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	/** Returns what the player should know about it. */
	private Component chargeHammer(ServerLevel level, BatteryBlockEntity battery, ItemStack hammer) {
		if (battery.charge(level, hammer)) {
			return ChargedWeapons.describe(hammer);
		}

		if (!ChargedWeapons.canCharge(hammer)) {
			return Component.translatable("block.quality_of_life.tesla_coil.weapon_enchanted");
		}

		return ThorsHammerItem.slamsIn(hammer) >= ThorsHammerItem.MOST_SLAMS
				? Component.translatable("block.quality_of_life.tesla_coil.weapon_full")
				: Component.translatable(getDescriptionId() + ".too_little", describe(BatteryBlockEntity.SLAM));
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof BatteryBlockEntity battery) {
			boolean on = !state.getValue(ON);
			level.setBlockAndUpdate(pos, state.setValue(ON, on));
			level.playSound(null, pos, on ? SoundEvents.COPPER_BULB_TURN_ON : SoundEvents.COPPER_BULB_TURN_OFF, SoundSource.BLOCKS, 1.0F, 1.0F);
			level.gameEvent(player, on ? GameEvent.BLOCK_ACTIVATE : GameEvent.BLOCK_DEACTIVATE, pos);

			String message = getDescriptionId() + (on ? ".on" : ".off");
			player.sendOverlayMessage(battery.getCharge() == 0
					? Component.translatable(message + ".empty")
					: Component.translatable(message, describe(battery.getCharge())));
		}

		return InteractionResult.SUCCESS;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new BatteryBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, Lightning.BATTERY_ENTITY, BatteryBlockEntity::tick);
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
		builder.add(FACING, CHARGE, ON);
	}
}
