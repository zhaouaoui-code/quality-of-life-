package qualityoflife.lightning;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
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
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import qualityoflife.BrokenItems;

/** Keeps the lightning that hits it or that a battery gives it, until somebody charges a weapon with it, or a hammer stands at it. */
public class TeslaCoilBlock extends BaseEntityBlock {
	/** Whether it is charged. */
	public static final BooleanProperty LIT = BlockStateProperties.LIT;
	private static final int SPARKS_TO_HAMMER = 12;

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

	static void initialize() {
		PayloadTypeRegistry.serverboundPlay().register(CoilRequest.TYPE, CoilRequest.STREAM_CODEC);
		ServerPlayNetworking.registerGlobalReceiver(CoilRequest.TYPE, (request, context) -> chargeHammer(context.player(), request.coil()));
	}

	/**
	 * Moves the charge of a coil into the hammer that a player holds, or tells them why that doesn't work. Returns whether
	 * it did. A hammer that still can slam the ground stays as it is.
	 */
	public static boolean chargeHammer(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.level();
		InteractionHand hand = ThorsHammerItem.findHammer(player);

		if (hand == null || ThorsHammerItem.slamsIn(player.getItemInHand(hand)) > 0 || !player.isAlive() || player.isSpectator()
				|| !player.isWithinBlockInteractionRange(pos, 1.0) || !level.isLoaded(pos) || !level.mayInteract(player, pos)
				|| !(level.getBlockState(pos).getBlock() instanceof TeslaCoilBlock)) {
			return false;
		}

		// As with a click, the hammer in the other hand gets it if this one can't have it.
		if (hand == InteractionHand.MAIN_HAND && player.getOffhandItem().is(Lightning.THORS_HAMMER.asItem())
				&& findProblem(player.getMainHandItem(), level.getBlockState(pos)) != null && findProblem(player.getOffhandItem(), level.getBlockState(pos)) == null) {
			hand = InteractionHand.OFF_HAND;
		}

		// For everyone else it is a click on the coil. Mods that protect land can refuse it, and so does a stun.
		Vec3 from = Vec3.atCenterOf(pos);

		if (UseBlockCallback.EVENT.invoker().interact(player, level, hand, new BlockHitResult(from, Direction.UP, pos, false)) != InteractionResult.PASS) {
			return false;
		}

		ItemStack hammer = player.getItemInHand(hand);
		Component problem = findProblem(hammer, level.getBlockState(pos));

		if (problem != null) {
			player.sendOverlayMessage(problem);
			return false;
		}

		chargeWeapon(level, pos, player, hammer);
		player.swing(hand, SwingAnimation.DEFAULT, true);
		// Sparks jump over to the hammer.
		Vec3 way = player.getEyePosition().add(0.0, -0.4, 0.0).subtract(from);

		for (int i = 1; i <= SPARKS_TO_HAMMER; i++) {
			Vec3 spark = from.add(way.scale((double) i / SPARKS_TO_HAMMER));
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, spark.x, spark.y, spark.z, 1, 0.05, 0.05, 0.05, 0.0);
		}

		return true;
	}

	private static void chargeWeapon(ServerLevel level, BlockPos pos, Player player, ItemStack weapon) {
		ChargedWeapons.charge(weapon);
		player.sendOverlayMessage(ChargedWeapons.describe(weapon));
		discharge(level, pos);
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

		Component problem = findProblem(stack, state);

		if (problem == null) {
			if (level instanceof ServerLevel serverLevel) {
				chargeWeapon(serverLevel, pos, player, stack);
			}

			return InteractionResult.SUCCESS;
		}

		if (hand == InteractionHand.MAIN_HAND && isWeapon(player.getOffhandItem()) && findProblem(player.getOffhandItem(), state) == null) {
			// Passing would let a spear in the main hand start its own charge first, and the other hand would never get its turn.
			return useItemOn(player.getOffhandItem(), state, level, pos, player, InteractionHand.OFF_HAND, hit);
		}

		if (!level.isClientSide()) {
			player.sendOverlayMessage(problem);
		}

		return InteractionResult.CONSUME;
	}

	private static boolean isWeapon(ItemStack stack) {
		return stack.is(Lightning.CHARGEABLE) || stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SPEARS);
	}

	/** Why this coil can't charge a weapon, or null if it can. */
	private static @Nullable Component findProblem(ItemStack weapon, BlockState state) {
		if (BrokenItems.isBroken(weapon)) {
			return BrokenItems.describe(weapon);
		}

		if (!ChargedWeapons.canCharge(weapon)) {
			return say(state, weapon.is(Lightning.CHARGEABLE) ? "weapon_enchanted" : "wrong_weapon");
		}

		if (!state.getValue(LIT)) {
			return say(state, "empty");
		}

		return ChargedWeapons.charge(weapon.copy()) ? null : say(state, "weapon_full");
	}

	private static Component say(BlockState coil, String key) {
		return Component.translatable(coil.getBlock().getDescriptionId() + "." + key);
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
