package qualityoflife.coffee;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/** Sticks with a net of string, in which up to nine coffee berries dry in the sun. */
public class PanBlock extends BaseEntityBlock {
	private static final VoxelShape SHAPE = Block.column(15.0, 0.0, 4.0);

	public PanBlock(Properties properties) {
		super(properties);
	}

	static void initialize() {
		// If there is something in the other hand, the game does not ask the block when someone sneaks.
		QualityOfLife.registerLast(UseBlockCallback.EVENT, (player, level, hand, hit) -> {
			boolean emptiesPan = hand == InteractionHand.MAIN_HAND && player.getMainHandItem().isEmpty() && player.isSecondaryUseActive() && !player.isSpectator();

			if (!emptiesPan || !(level.getBlockEntity(hit.getBlockPos()) instanceof PanBlockEntity pan) || pan.isEmpty()) {
				return InteractionResult.PASS;
			}

			if (level instanceof ServerLevel serverLevel && pan.click(serverLevel, false)) {
				takeOut(serverLevel, player, pan, Roast.BERRY);
			}

			return InteractionResult.SUCCESS;
		});
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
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

			if (strongest == Roast.BERRY) {
				player.sendOverlayMessage(explain(level, pos, pan));
			} else {
				takeOut(serverLevel, player, pan, strongest);
			}
		}

		return InteractionResult.SUCCESS;
	}

	/** Gives the player everything that is at least this strong. */
	private static void takeOut(ServerLevel level, Player player, PanBlockEntity pan, Roast weakest) {
		pan.takeOut(weakest).forEach(stack -> player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY));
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
