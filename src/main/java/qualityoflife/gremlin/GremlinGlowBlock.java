package qualityoflife.gremlin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Air that shines a little, because only blocks can give light. It follows gremlins around, and turns back into plain
 * air by itself, even if the gremlin was gone before the place was saved.
 */
public class GremlinGlowBlock extends AirBlock {
	/** A magma block gives 3, and a redstone torch 7. */
	public static final int LIGHT = 5;
	private static final int CHECK_TICKS = 5;
	/** Tells the players, but not the blocks beside it, so observers don't notice. */
	private static final int QUIETLY = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	public GremlinGlowBlock(Properties properties) {
		super(properties);
	}

	/** Lights up the air here. Anything else than air stays as it is. */
	static void shine(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);

		if (state.isAir() && !state.is(Gremlins.GLOW)) {
			level.setBlock(pos, Gremlins.GLOW.defaultBlockState(), QUIETLY);
		}
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		level.scheduleTick(pos, this, CHECK_TICKS);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (level.getEntitiesOfClass(Gremlin.class, new AABB(pos).inflate(1.0), gremlin -> gremlin.isAlive() && gremlin.glowPos().equals(pos)).isEmpty()) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIETLY);
		} else {
			level.scheduleTick(pos, this, CHECK_TICKS);
		}
	}
}
