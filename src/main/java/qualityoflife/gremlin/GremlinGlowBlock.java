package qualityoflife.gremlin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Nothing but a little light, because only blocks can give light. Like the light block of the game, it can't be seen or
 * touched, and everything can be put in its place. It follows gremlins around and turns into air by itself, even if the
 * gremlin was gone before the place was saved.
 *
 * <p>It doesn't count as air itself, because the game ignores all kinds of air where there is nothing else around.
 */
public class GremlinGlowBlock extends Block {
	/** A magma block gives 3, and a redstone torch 7. */
	public static final int LIGHT = 5;
	private static final int CHECK_TICKS = 5;
	/** Tells the players, but not the blocks beside it, so observers don't notice. */
	private static final int QUIETLY = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	public GremlinGlowBlock(Properties properties) {
		super(properties);
	}

	/** Whether this is air, or already shines. Anything else stays as it is. */
	static boolean canShine(BlockState state) {
		return state.isAir() || state.is(Gremlins.GLOW);
	}

	static void shine(ServerLevel level, BlockPos pos) {
		if (level.getBlockState(pos).isAir()) {
			level.setBlock(pos, Gremlins.GLOW.defaultBlockState(), QUIETLY);
		}
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		level.scheduleTick(pos, this, CHECK_TICKS);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (level.getEntities((Entity) null, new AABB(pos).inflate(1.0), entity -> entity instanceof Shining light && entity.isAlive() && light.glowPos().equals(pos)).isEmpty()) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIETLY);
		} else {
			level.scheduleTick(pos, this, CHECK_TICKS);
		}
	}

	/** Copies of it that came here without {@link #onPlace}, for example with a tool for builders, vanish as well. */
	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		tick(state, level, pos, random);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return true;
	}

	@Override
	protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
		return 1.0F;
	}
}
