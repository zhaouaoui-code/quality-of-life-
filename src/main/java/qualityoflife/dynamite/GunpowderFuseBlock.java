package qualityoflife.dynamite;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.ThermiteBlock;

/**
 * Gunpowder that somebody has poured on the ground. It lies and connects like redstone wire. The flame runs along it, lights
 * the TNT and the thermite that it touches, and leaves nothing behind. It sets nothing else on fire.
 */
public class GunpowderFuseBlock extends Block {
	public static final EnumProperty<RedstoneSide> NORTH = BlockStateProperties.NORTH_REDSTONE;
	public static final EnumProperty<RedstoneSide> EAST = BlockStateProperties.EAST_REDSTONE;
	public static final EnumProperty<RedstoneSide> SOUTH = BlockStateProperties.SOUTH_REDSTONE;
	public static final EnumProperty<RedstoneSide> WEST = BlockStateProperties.WEST_REDSTONE;
	/** How far it has burned away. At 0 it is not lit, and after the last one it is gone. */
	public static final IntegerProperty BURNING = IntegerProperty.create("burning", 0, 4);

	private static final Map<Direction, EnumProperty<RedstoneSide>> SIDES = Map.of(
			Direction.NORTH, NORTH, Direction.EAST, EAST, Direction.SOUTH, SOUTH, Direction.WEST, WEST);
	private static final int[] LIGHT = {0, 11, 13, 9, 4};
	private static final int LAST = 4;
	/** In ticks. After the first of them the flame goes on to whatever is beside it, so it runs 4 blocks in a second. */
	public static final int STEP = 5;
	/** That it burns changes nothing for the blocks around it. */
	private static final int BURN_FLAGS = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;

	/** For so many ticks after pouring, and after each click that this stops, the other hand does nothing. */
	private static final int OTHER_HAND_WAITS = 10;
	/** Only the client uses this. */
	private static long lastPour = -OTHER_HAND_WAITS;

	private final Function<BlockState, VoxelShape> shapes;

	public GunpowderFuseBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(NORTH, RedstoneSide.NONE).setValue(EAST, RedstoneSide.NONE)
				.setValue(SOUTH, RedstoneSide.NONE).setValue(WEST, RedstoneSide.NONE).setValue(BURNING, 0));
		this.shapes = makeShapes();
	}

	static int light(BlockState state) {
		return LIGHT[state.getValue(BURNING)];
	}

	/** A dispenser with flint and steel lights it like TNT, and does everything else as before. */
	static void registerDispensing() {
		DispenseItemBehavior usual = DispenserBlock.DISPENSER_REGISTRY.getOrDefault(Items.FLINT_AND_STEEL, DispenseItemBehavior.NOOP);
		DispenserBlock.registerBehavior(Items.FLINT_AND_STEEL, (BlockSource source, ItemStack stack) -> {
			ServerLevel level = source.level();
			BlockPos front = source.pos().relative(source.state().getValue(DispenserBlock.FACING));

			if (!ignite(level, front)) {
				return usual.dispense(source, stack);
			}

			level.playSound(null, front, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.4F + 0.8F);
			stack.hurtAndBreak(1, level, null, item -> {
			});
			return stack;
		});
	}

	/**
	 * Whoever holds the button down until the gunpowder is used up would light the line with the flint and steel in the other
	 * hand. Only the client refuses that, because it chooses the hand.
	 */
	static void keepOtherHandDown() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> justPoured(level, hand) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) -> justPoured(level, hand) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	private static boolean justPoured(Level level, InteractionHand hand) {
		if (!level.isClientSide() || hand != InteractionHand.OFF_HAND || Math.abs(level.getGameTime() - lastPour) >= OTHER_HAND_WAITS) {
			return false;
		}

		// A button that is held clicks again and again.
		lastPour = level.getGameTime();
		return true;
	}

	private Function<BlockState, VoxelShape> makeShapes() {
		VoxelShape core = Block.column(8.0, 0.0, 1.0);
		Map<Direction, VoxelShape> arms = Shapes.rotateHorizontal(Block.box(4.0, 0.0, 0.0, 12.0, 1.0, 8.0));
		Map<Direction, VoxelShape> climbing = Shapes.rotateHorizontal(Block.box(4.0, 0.0, 0.0, 12.0, 16.0, 1.0));

		return getShapeForEachState(state -> {
			VoxelShape shape = core;

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				RedstoneSide side = state.getValue(SIDES.get(direction));

				if (side.isConnected()) {
					shape = Shapes.or(shape, arms.get(direction));
				}

				if (side == RedstoneSide.UP) {
					shape = Shapes.or(shape, climbing.get(direction));
				}
			}

			return shape;
		}, BURNING);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return this.shapes.apply(state);
	}

	// Placing

	/** What happens when somebody right-clicks a block with gunpowder. */
	public static InteractionResult pour(UseOnContext use) {
		BlockPlaceContext context = new BlockPlaceContext(use);
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		BlockState state = Dynamite.GUNPOWDER_FUSE.getStateForPlacement(context);
		ItemStack stack = context.getItemInHand();
		Player player = context.getPlayer();

		if (!context.canPlace() || !level.getFluidState(pos).isEmpty() || !state.canSurvive(level, pos) || !level.setBlock(pos, state, UPDATE_ALL_IMMEDIATE)) {
			// Or flint and steel in the other hand would light it for somebody who holds the button down.
			return isFuse(level, use.getClickedPos()) || isFuse(level, pos) ? InteractionResult.FAIL : InteractionResult.PASS;
		}

		if (level.isClientSide()) {
			lastPour = level.getGameTime();
		}

		if (player instanceof ServerPlayer serverPlayer) {
			CriteriaTriggers.PLACED_BLOCK.trigger(serverPlayer, pos, stack);
		}

		SoundType sound = state.getSoundType();
		level.playSound(player, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
		level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(player, state));
		stack.consume(1, player);
		return InteractionResult.SUCCESS;
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
		return new ItemStack(Items.GUNPOWDER);
	}

	/** Whatever burns is gone. */
	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		return state.getValue(BURNING) > 0 ? List.of() : super.getDrops(state, params);
	}

	private static boolean isFuse(BlockGetter level, BlockPos pos) {
		return level.getBlockState(pos).is(Dynamite.GUNPOWDER_FUSE);
	}

	/** Whether powder here goes on to some that lies on top of the block beside it. */
	private static boolean goesUp(BlockGetter level, BlockPos pos, Direction direction) {
		BlockPos beside = pos.relative(direction);
		return isFuse(level, beside.above()) && isStepFree(level, pos, beside);
	}

	/** The same from the other end: whether powder here goes on to some beside the block that it lies on. */
	private static boolean goesDown(BlockGetter level, BlockPos pos, Direction direction) {
		BlockPos lower = pos.relative(direction).below();
		return isFuse(level, lower) && isStepFree(level, lower, pos.below());
	}

	private static boolean isStepFree(BlockGetter level, BlockPos lower, BlockPos step) {
		BlockPos above = lower.above();
		return !level.getBlockState(above).isRedstoneConductor(level, above) && canLieOn(level, step);
	}

	private static boolean canLieOn(BlockGetter level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isFaceSturdy(level, pos, Direction.UP) || state.is(Blocks.HOPPER);
	}

	private static RedstoneSide findSide(BlockGetter level, BlockPos pos, Direction direction) {
		BlockPos beside = pos.relative(direction);
		BlockState state = level.getBlockState(beside);

		if (goesUp(level, pos, direction)) {
			return state.isFaceSturdy(level, beside, direction.getOpposite()) ? RedstoneSide.UP : RedstoneSide.SIDE;
		}

		return isFuse(level, beside) || state.getBlock() instanceof TntBlock || state.is(Ferrite.THERMITE) || goesDown(level, pos, direction) ? RedstoneSide.SIDE : RedstoneSide.NONE;
	}

	private static BlockState withConnections(BlockState state, BlockGetter level, BlockPos pos) {
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			state = state.setValue(SIDES.get(direction), findSide(level, pos, direction));
		}

		return state;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return withConnections(defaultBlockState(), context.getLevel(), context.getClickedPos());
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return canLieOn(level, pos.below());
	}

	/** While it burns it keeps its shape, although what lay beside it is already gone. */
	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
			Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
		if (direction == Direction.DOWN && !state.canSurvive(level, pos)) {
			return Blocks.AIR.defaultBlockState();
		}

		if (state.getValue(BURNING) > 0) {
			return state;
		}

		return direction.getAxis().isHorizontal() ? state.setValue(SIDES.get(direction), findSide(level, pos, direction)) : withConnections(state, level, pos);
	}

	/** Tells the powder a step higher and lower, which is no neighbor for the game. Redstone wire does the same. */
	@Override
	protected void updateIndirectNeighbourShapes(BlockState state, LevelAccessor level, BlockPos pos, int updateFlags, int updateLimit) {
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			BlockPos beside = pos.relative(direction);

			if (state.getValue(SIDES.get(direction)).isConnected() && !isFuse(level, beside)) {
				updateStep(level, beside.below(), direction.getOpposite(), updateFlags, updateLimit);
				updateStep(level, beside.above(), direction.getOpposite(), updateFlags, updateLimit);
			}
		}
	}

	private static void updateStep(LevelAccessor level, BlockPos step, Direction back, int updateFlags, int updateLimit) {
		if (isFuse(level, step)) {
			BlockPos neighbor = step.relative(back);
			level.neighborShapeChanged(back, step, neighbor, level.getBlockState(neighbor), updateFlags, updateLimit);
		}
	}

	// Burning

	/** Lights the powder here, if there is some that does not burn yet. */
	public static boolean ignite(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);

		if (!state.is(Dynamite.GUNPOWDER_FUSE) || state.getValue(BURNING) > 0) {
			return false;
		}

		burn(level, pos, state, 1);
		level.playSound(null, pos, Dynamite.FUSE_BURNS, SoundSource.BLOCKS, 0.6F, 0.9F + level.getRandom().nextFloat() * 0.3F);
		return true;
	}

	private static void burn(ServerLevel level, BlockPos pos, BlockState state, int stage) {
		level.setBlock(pos, state.setValue(BURNING, stage), BURN_FLAGS);
		level.scheduleTick(pos, state.getBlock(), STEP);
		double x = pos.getX() + 0.5;
		double y = pos.getY() + 0.1;
		double z = pos.getZ() + 0.5;

		if (stage < LAST) {
			level.sendParticles(ParticleTypes.SMALL_FLAME, x, y, z, 3, 0.22, 0.05, 0.22, 0.012);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y + 0.1, z, 2, 0.15, 0.05, 0.15, 0.35);
		}

		level.sendParticles(ParticleTypes.SMOKE, x, y + 0.15, z, stage, 0.2, 0.05, 0.2, 0.005);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		int stage = state.getValue(BURNING);

		if (stage == 0) {
			return;
		}

		// Later also to what was only just put beside it.
		spread(level, pos, stage);

		// The TNT that it lay on could have been the last thing under it.
		if (level.getBlockState(pos) == state) {
			if (stage < LAST) {
				burn(level, pos, state, stage + 1);
			} else {
				level.removeBlock(pos, false);
			}
		}
	}

	private static void spread(ServerLevel level, BlockPos pos, int stage) {
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			BlockPos beside = pos.relative(direction);

			if (goesUp(level, pos, direction)) {
				ignite(level, beside.above());
			}

			if (goesDown(level, pos, direction)) {
				ignite(level, beside.below());
			}

			ignite(level, beside);
		}

		for (Direction direction : Direction.values()) {
			BlockPos beside = pos.relative(direction);
			ThermiteBlock.light(level, beside);

			// If the line goes on over the TNT, the powder on top must not lose its ground before the flame got there and went on.
			// It lights the TNT itself then.
			if (direction != Direction.DOWN && isFuse(level, beside.above()) && (stage == 1 || level.getBlockState(beside.above()).getValue(BURNING) > 0)) {
				continue;
			}

			if (level.getBlockState(beside).getBlock() instanceof TntBlock && TntBlock.prime(level, beside)) {
				level.removeBlock(beside, false);
			}
		}
	}

	private static boolean isFireBeside(Level level, BlockPos pos) {
		for (Direction direction : Direction.values()) {
			BlockState beside = level.getBlockState(pos.relative(direction));

			if (beside.is(BlockTags.FIRE) || beside.getFluidState().is(FluidTags.LAVA)) {
				return true;
			}
		}

		return false;
	}

	/** One that was placed burning, by a command for example, burns away too. */
	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		if (level instanceof ServerLevel serverLevel) {
			if (state.getValue(BURNING) > 0) {
				serverLevel.scheduleTick(pos, this, STEP);
			} else if (oldState.is(BlockTags.FIRE) || isFireBeside(level, pos)) {
				ignite(serverLevel, pos);
			}
		}
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, @Nullable Orientation orientation, boolean movedByPiston) {
		if (level instanceof ServerLevel serverLevel && state.getValue(BURNING) == 0 && isFireBeside(level, pos)) {
			ignite(serverLevel, pos);
		}
	}

	/** Whatever lights creepers lights this too. */
	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (state.getValue(BURNING) > 0 || !stack.is(ItemTags.CREEPER_IGNITERS)) {
			return super.useItemOn(stack, state, level, pos, player, hand, hit);
		}

		level.playSound(player, pos, stack.is(Items.FIRE_CHARGE) ? SoundEvents.FIRECHARGE_USE : SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F,
				level.getRandom().nextFloat() * 0.4F + 0.8F);

		if (level instanceof ServerLevel serverLevel) {
			ignite(serverLevel, pos);
			level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
			player.awardStat(Stats.ITEM_USED.get(stack.getItem()));

			// Also if it can't break, because it must not be used up then.
			if (stack.has(DataComponents.MAX_DAMAGE)) {
				stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
			} else {
				stack.consume(1, player);
			}
		}

		return InteractionResult.SUCCESS;
	}

	/** Burning arrows, players and mobs light it. */
	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean intersects) {
		if (level instanceof ServerLevel serverLevel && state.getValue(BURNING) == 0 && entity.isOnFire() && entity.mayInteract(serverLevel, pos)
				&& (!(entity instanceof Mob) || serverLevel.getGameRules().get(GameRules.MOB_GRIEFING))) {
			ignite(serverLevel, pos);
		}
	}

	// Turning it around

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
		builder.add(NORTH, EAST, SOUTH, WEST, BURNING);
	}
}
