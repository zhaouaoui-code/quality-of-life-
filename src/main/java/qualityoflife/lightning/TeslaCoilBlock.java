package qualityoflife.lightning;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** Keeps the lightning that hits it or that a battery gives it, until somebody charges a weapon with it, or a hammer stands at it. */
public class TeslaCoilBlock extends BaseEntityBlock {
	/** Whether it is charged. */
	public static final BooleanProperty LIT = BlockStateProperties.LIT;

	private static final VoxelShape SHAPE = Shapes.or(Block.box(0.0, 0.0, 0.0, 16.0, 5.0, 16.0), Block.box(4.0, 5.0, 4.0, 12.0, 16.0, 12.0));

	public TeslaCoilBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(LIT, false));
	}

	/** Charges the coil here. Returns whether that changed anything. */
	public static boolean charge(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);

		if (!(state.getBlock() instanceof TeslaCoilBlock) || state.getValue(LIT)) {
			return false;
		}

		level.setBlockAndUpdate(pos, state.setValue(LIT, true));
		LightningNetwork.crackle(level, pos);
		return true;
	}

	/** Its lightning went into something else. */
	static void discharge(ServerLevel level, BlockPos pos) {
		level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(LIT, false));
		LightningNetwork.crackle(level, pos);
	}

	/** Only weapons do something. With everything else in hand it is a block like any other. */
	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		if (!isWeapon(stack)) {
			return super.useItemOn(stack, state, level, pos, player, hand, hit);
		}

		String problem = findProblem(stack, state);

		if (problem == null) {
			if (level instanceof ServerLevel serverLevel) {
				ChargedWeapons.charge(stack);
				player.sendOverlayMessage(ChargedWeapons.describe(stack));
				discharge(serverLevel, pos);
			}

			return InteractionResult.SUCCESS;
		}

		if (hand == InteractionHand.MAIN_HAND && isWeapon(player.getOffhandItem()) && findProblem(player.getOffhandItem(), state) == null) {
			// Passing would let a spear in the main hand start its own charge first, and the other hand would never get its turn.
			return useItemOn(player.getOffhandItem(), state, level, pos, player, InteractionHand.OFF_HAND, hit);
		}

		if (!level.isClientSide()) {
			player.sendOverlayMessage(Component.translatable(getDescriptionId() + problem));
		}

		return InteractionResult.CONSUME;
	}

	private static boolean isWeapon(ItemStack stack) {
		return stack.is(Lightning.CHARGEABLE) || stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SPEARS);
	}

	/** Why this coil can't charge a weapon, as the end of a translation key, or null if it can. */
	private static @Nullable String findProblem(ItemStack weapon, BlockState state) {
		if (!ChargedWeapons.canCharge(weapon)) {
			return weapon.is(Lightning.CHARGEABLE) ? ".weapon_enchanted" : ".wrong_weapon";
		}

		if (!state.getValue(LIT)) {
			return ".empty";
		}

		return ChargedWeapons.charge(weapon.copy()) ? null : ".weapon_full";
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (!state.getValue(LIT)) {
			return;
		}

		if (random.nextInt(4) == 0) {
			level.addParticle(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.2 + random.nextDouble() * 0.6, pos.getY() + 0.7 + random.nextDouble() * 0.4,
					pos.getZ() + 0.2 + random.nextDouble() * 0.6, 0.0, 0.05, 0.0);
		}

		if (random.nextInt(30) == 0) {
			level.playLocalSound(pos, SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.BLOCKS, 0.25F, 1.6F + random.nextFloat() * 0.4F, false);
		}
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	/** Mobs walk around it. */
	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TeslaCoilBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, Lightning.TESLA_COIL_ENTITY, TeslaCoilBlockEntity::tick);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(LIT);
	}
}
