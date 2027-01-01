package qualityoflife.corn;

import java.util.Locale;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The tall, dense corn that mazes are made of. Nobody gets through it. */
public class CornStalksBlock extends Block {
	/** How many of them can stand on top of each other. */
	public static final int MAX_HEIGHT = 3;
	public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
	/** Only corn that nobody has planted has some. They don't come back. */
	public static final BooleanProperty EARS = BooleanProperty.create("ears");
	private static final VoxelShape COLLISION = Block.box(0.0, 0.0, 0.0, 16.0, 15.99, 16.0);

	public enum Part implements StringRepresentable {
		BOTTOM,
		MIDDLE,
		TOP;

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	public CornStalksBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(PART, Part.TOP).setValue(EARS, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(PART, EARS);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return fit(defaultBlockState(), context.getLevel(), context.getClickedPos());
	}

	/** Shows the piece that belongs between what is above and below it. */
	private BlockState fit(BlockState state, BlockGetter level, BlockPos pos) {
		Part part = !level.getBlockState(pos.above()).is(this) ? Part.TOP : level.getBlockState(pos.below()).is(this) ? Part.MIDDLE : Part.BOTTOM;
		return state.setValue(PART, part);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		BlockPos ground = pos.below();

		while (level.getBlockState(ground).is(this)) {
			ground = ground.below();
		}

		return pos.getY() - ground.getY() <= MAX_HEIGHT && level.getBlockState(ground).is(BlockTags.SUPPORTS_VEGETATION);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
		if (!state.canSurvive(level, pos)) {
			ticks.scheduleTick(pos, this, 1);
		}

		return fit(state, level, pos);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (!state.canSurvive(level, pos)) {
			level.destroyBlock(pos, true);
		}
	}

	/** What stands on top of it falls too, and the tool counts for all of them. */
	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && !player.preventsBlockDrops()) {
			for (BlockPos above = pos.above(); level.getBlockState(above).is(this); above = above.above()) {
				dropResources(level.getBlockState(above), level, above, null, player, player.getMainHandItem());
				level.destroyBlock(above, false, player);
			}
		}

		return super.playerWillDestroy(level, pos, state, player);
	}

	/** The leaves of a full cube get their light from the block beside it, and would be black in front of hay or dirt. */
	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return COLLISION;
	}

	/** Mobs would try to walk through everything that is not a full cube. */
	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	/** A softer shadow than that of a full cube. */
	@Override
	protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
		return 0.7F;
	}

	/** Like leaves, it is no support for torches, rails and such. */
	@Override
	protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Shapes.empty();
	}
}
