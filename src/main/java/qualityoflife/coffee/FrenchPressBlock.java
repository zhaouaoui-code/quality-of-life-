package qualityoflife.coffee;

import java.util.Locale;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/** Brews one coffee out of two roasted beans and a bottle of water. */
public class FrenchPressBlock extends BaseEntityBlock {
	/** The side towards the player who placed it. The handle is to their right, and the spout to their left. */
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final EnumProperty<Liquid> LIQUID = EnumProperty.create("liquid", Liquid.class);
	public static final BooleanProperty BREWING = BooleanProperty.create("brewing");
	private static final VoxelShape SHAPE = Block.column(8.0, 0.0, 12.0);
	private static final DustParticleOptions STEAM = new DustParticleOptions(0xFFFFFF, 0.8F);

	/** What the glass is filled with. */
	public enum Liquid implements StringRepresentable {
		NONE,
		WATER,
		LIGHT,
		MID,
		DARK;

		/** Berries would only leave water. */
		static Liquid of(Roast roast) {
			return values()[WATER.ordinal() + roast.ordinal()];
		}

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	public FrenchPressBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIQUID, Liquid.NONE).setValue(BREWING, false));
	}

	static void initialize() {
		// If there is something in the other hand, the game does not ask the block when someone sneaks.
		QualityOfLife.registerLast(UseBlockCallback.EVENT, (player, level, hand, hit) -> {
			boolean takesOut = hand == InteractionHand.MAIN_HAND && player.getMainHandItem().isEmpty() && player.isSecondaryUseActive() && !player.isSpectator();

			if (!takesOut || !(level.getBlockEntity(hit.getBlockPos()) instanceof FrenchPressBlockEntity press) || !press.isOpen() || press.getBeans().isEmpty()) {
				return InteractionResult.PASS;
			}

			if (!level.isClientSide()) {
				press.takeOut().forEach(stack -> player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY));
				change(level, hit.getBlockPos(), player, SoundEvents.CHISELED_BOOKSHELF_PICKUP);
			}

			return InteractionResult.SUCCESS;
		});
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, LIQUID, BREWING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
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
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		// Whoever has just taken a coffee can drink it without looking away first.
		if (stack.getItem() instanceof CoffeeItem) {
			return InteractionResult.PASS;
		}

		if (!(level.getBlockEntity(pos) instanceof FrenchPressBlockEntity press) || !press.takes(stack)) {
			return super.useItemOn(stack, state, level, pos, player, hand, hit);
		}

		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}

		Roast roast = Roast.of(stack);

		if (roast == Roast.BERRY) {
			player.sendOverlayMessage(message("berries"));
		} else if (roast != null) {
			press.put(roast);
			stack.consume(1, player);
			change(level, pos, player, SoundEvents.CHISELED_BOOKSHELF_INSERT);
		} else if (stack.is(Items.GLASS_BOTTLE)) {
			player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, press.pourOut()));
			change(level, pos, player, SoundEvents.BOTTLE_FILL);
		} else {
			player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.GLASS_BOTTLE)));
			press.pourWater();
			change(level, pos, player, SoundEvents.BOTTLE_EMPTY);
		}

		return InteractionResult.SUCCESS;
	}

	static boolean isWater(ItemStack stack) {
		return stack.is(Items.POTION) && stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.WATER);
	}

	private static void change(Level level, BlockPos pos, Player player, SoundEvent sound) {
		level.playSound(null, pos, sound, SoundSource.BLOCKS, 0.8F, 1.0F + level.getRandom().nextFloat() * 0.2F);
		level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		// What it needs may be in the other hand, which is asked after this one.
		if (!(level.getBlockEntity(pos) instanceof FrenchPressBlockEntity press) || press.takes(player.getOffhandItem())) {
			return InteractionResult.PASS;
		}

		if (!level.isClientSide()) {
			player.sendOverlayMessage(message(press.explain()));
		}

		return InteractionResult.SUCCESS;
	}

	private Component message(String key) {
		return Component.translatable(getDescriptionId() + "." + key);
	}

	/** Steam comes out of the spout as long as there is hot coffee in it. */
	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (state.getValue(BREWING) || state.getValue(LIQUID).compareTo(Liquid.WATER) > 0) {
			Direction spout = state.getValue(FACING).getClockWise();
			level.addParticle(STEAM, pos.getX() + 0.5 + spout.getStepX() * 0.35, pos.getY() + 0.68, pos.getZ() + 0.5 + spout.getStepZ() * 0.35, 0.0, 1.0, 0.0);
		}
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new FrenchPressBlockEntity(pos, state);
	}

	/** Also for the client, where the plunger moves between two ticks. */
	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return state.getValue(BREWING) ? createTickerHelper(type, Coffee.FRENCH_PRESS_ENTITY, FrenchPressBlockEntity::tick) : null;
	}
}
