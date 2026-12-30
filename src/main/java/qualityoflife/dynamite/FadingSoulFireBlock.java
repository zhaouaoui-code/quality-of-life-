package qualityoflife.dynamite;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Soul fire from an explosion. The game's own only burns on soul sand and soil, and forever. This burns anywhere, but not for long. */
public class FadingSoulFireBlock extends BaseFireBlock {
	/** Twice as much as normal fire, like the game's own soul fire. */
	private static final float DAMAGE = 2.0F;
	/** In ticks. Normal fire goes out after about as long on stone. */
	private static final int SHORTEST = 300;
	private static final int LONGEST = 500;

	public FadingSoulFireBlock(Properties properties) {
		super(properties, DAMAGE);
	}

	@Override
	protected boolean canBurn(BlockState state) {
		return true;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos otherPos,
			BlockState other, RandomSource random) {
		return canSurvive(state, level, pos) ? state : Blocks.AIR.defaultBlockState();
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean movedByPiston) {
		super.onPlace(state, level, pos, old, movedByPiston);
		level.scheduleTick(pos, this, level.getRandom().nextIntBetweenInclusive(SHORTEST, LONGEST));
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		level.removeBlock(pos, false);
	}
}
