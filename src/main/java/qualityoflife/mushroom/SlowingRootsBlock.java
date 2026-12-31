package qualityoflife.mushroom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Roots left by a brown or warped spore ball. Anything walking through them is slowed down until they wither. Those of a warped one also have thorns. */
public class SlowingRootsBlock extends Block {
	private static final VoxelShape SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 4.0, 16.0);
	private static final Vec3 SLOWDOWN = new Vec3(0.4, 0.75, 0.4);

	/** Roots wither after 20 to 30 seconds, each at its own time. */
	private static final int MIN_LIFETIME = 400;
	private static final int MAX_LIFETIME = 600;

	/** Whoever was just hurt is safe for half a second, so this is a heart per second, like a cactus. */
	public static final float THORN_DAMAGE = 1.0F;

	private final boolean hasThorns;

	public SlowingRootsBlock(boolean hasThorns, Properties properties) {
		super(properties);
		this.hasThorns = hasThorns;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		if (level instanceof ServerLevel serverLevel) {
			// Roots that were here before would still have their time, and the game keeps the first one.
			serverLevel.getBlockTicks().clearArea(new BoundingBox(pos));
			level.scheduleTick(pos, this, level.getRandom().nextIntBetweenInclusive(MIN_LIFETIME, MAX_LIFETIME));
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		level.destroyBlock(pos, false);
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean intersects) {
		// Whatever comes out of a warped spore ball does nothing to bosses.
		if (!(entity instanceof LivingEntity living) || this.hasThorns && entity.is(SporeEffects.WARP_IMMUNE)) {
			return;
		}

		entity.makeStuckInBlock(state, SLOWDOWN);

		if (this.hasThorns && level instanceof ServerLevel serverLevel) {
			living.hurtServer(serverLevel, level.damageSources().source(Mushrooms.THORNS_DAMAGE), THORN_DAMAGE);
		}
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return SporeEffects.isGround(level, pos.below());
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
			Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
		return state.canSurvive(level, pos) ? state : Blocks.AIR.defaultBlockState();
	}
}
