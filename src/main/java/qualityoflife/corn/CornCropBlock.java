package qualityoflife.corn;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** Corn on a field. It grows like wheat, but from some step on it is two blocks high. The lower half is the one that grows, and both halves are as old. */
public class CornCropBlock extends DoublePlantBlock implements BonemealableBlock {
	public static final int MAX_AGE = 5;
	/** From this step on there is an upper half. */
	public static final int TALL_AGE = 3;
	public static final IntegerProperty AGE = BlockStateProperties.AGE_5;
	private static final int MIN_LIGHT_TO_GROW = 9;
	private static final int MAX_BONE_MEAL_STEPS = 3;
	private static final VoxelShape[] LOWER_SHAPES = Block.boxes(MAX_AGE, age -> Block.column(16.0, 0.0, Math.min(16, 4 + 4 * age)));
	private static final VoxelShape[] UPPER_SHAPES = Block.boxes(MAX_AGE, age -> Block.column(16.0, 0.0, age > TALL_AGE ? 15 : 6));

	public CornCropBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(AGE, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AGE);
		super.createBlockStateDefinition(builder);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return (isLower(state) ? LOWER_SHAPES : UPPER_SHAPES)[state.getValue(AGE)];
	}

	private static boolean isLower(BlockState state) {
		return state.getValue(HALF) == DoubleBlockHalf.LOWER;
	}

	// One plants kernels, which need no room above them.

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState();
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity entity, ItemStack stack) {
	}

	@Override
	protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
		return state.is(BlockTags.SUPPORTS_CROPS);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return (!isLower(state) || Wheat.hasLight(level, pos)) && super.canSurvive(state, level, pos);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
		if (state.getValue(AGE) >= TALL_AGE) {
			return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
		}

		return state.canSurvive(level, pos) ? state : Blocks.AIR.defaultBlockState();
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean isPrecise) {
		if (level instanceof ServerLevel serverLevel && entity instanceof Ravager && serverLevel.getGameRules().get(GameRules.MOB_GRIEFING)) {
			serverLevel.destroyBlock(pos, true, entity);
		}
	}

	/** The harvest is in the lower half. Whoever breaks the upper one gets it as well, with what their tool adds. */
	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		BlockPos below = pos.below();
		BlockState lower = level.getBlockState(below);

		if (!level.isClientSide() && !isLower(state) && lower.is(this) && isLower(lower) && !player.preventsBlockDrops()) {
			dropResources(lower, level, below, null, player, player.getMainHandItem());
			level.setBlock(below, Blocks.AIR.defaultBlockState(), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
			level.levelEvent(player, LevelEvent.PARTICLES_DESTROY_BLOCK, below, Block.getId(lower));
		}

		return super.playerWillDestroy(level, pos, state, player);
	}

	// Growing

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return isLower(state) && state.getValue(AGE) < MAX_AGE;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (level.getRawBrightness(pos, 0) >= MIN_LIGHT_TO_GROW && random.nextInt((int) (25.0F / Wheat.speed(this, level, pos)) + 1) == 0) {
			grow(level, pos, 1);
		}
	}

	/** Lets a plant grow by some steps, or as far as there is room, from either of its halves. Returns whether it has grown. */
	public static boolean grow(Level level, BlockPos pos, int steps) {
		BlockPos foot = findFoot(level, pos);
		int age = foot == null ? 0 : findAge(level, foot, steps);

		if (foot == null || age == level.getBlockState(foot).getValue(AGE)) {
			return false;
		}

		BlockState grown = level.getBlockState(foot).setValue(AGE, age);
		level.setBlock(foot, grown, UPDATE_CLIENTS);

		if (age >= TALL_AGE) {
			level.setBlock(foot.above(), grown.setValue(HALF, DoubleBlockHalf.UPPER), UPDATE_ALL);
		}

		return true;
	}

	/** How old the plant would be after some steps. */
	private static int findAge(LevelReader level, BlockPos foot, int steps) {
		int age = level.getBlockState(foot).getValue(AGE);
		int older = Math.min(MAX_AGE, age + steps);
		BlockPos above = foot.above();
		boolean hasRoom = level.isInsideBuildHeight(above) && (level.isEmptyBlock(above) || level.getBlockState(above).is(Corn.CROP));
		return older < TALL_AGE || hasRoom ? older : Math.max(age, TALL_AGE - 1);
	}

	private static @Nullable BlockPos findFoot(LevelReader level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		BlockPos foot = state.is(Corn.CROP) && !isLower(state) ? pos.below() : pos;
		BlockState lower = level.getBlockState(foot);
		return lower.is(Corn.CROP) && isLower(lower) ? foot : null;
	}

	@Override
	public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, BonemealSource source) {
		BlockPos foot = findFoot(level, pos);
		return foot != null && findAge(level, foot, 1) > level.getBlockState(foot).getValue(AGE);
	}

	@Override
	public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
		return true;
	}

	@Override
	public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
		grow(level, pos, Mth.nextInt(random, 1, MAX_BONE_MEAL_STEPS));
	}

	/** The rules for all crops of the game are only open to those that are one block high. */
	private abstract static class Wheat extends CropBlock {
		private Wheat(Properties properties) {
			super(properties);
		}

		private static float speed(Block block, BlockGetter level, BlockPos pos) {
			return getGrowthSpeed(block, level, pos);
		}

		private static boolean hasLight(LevelReader level, BlockPos pos) {
			return hasSufficientLight(level, pos);
		}
	}
}
