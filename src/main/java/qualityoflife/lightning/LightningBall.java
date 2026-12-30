package qualityoflife.lightning;

import java.util.Comparator;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Calls down lightning where it lands, whatever the weather is like. */
public class LightningBall extends ThrowableItemProjectile {
	/** Lightning rods are thin and hard to hit, so they catch what comes down this many blocks away. */
	private static final int ROD_REACH = 2;

	public LightningBall(EntityType<? extends LightningBall> type, Level level) {
		super(type, level);
	}

	public LightningBall(Level level, LivingEntity owner, ItemStack stack) {
		super(Lightning.THROWN_LIGHTNING_BALL, owner, level, stack);
	}

	@Override
	protected Item getDefaultItem() {
		return Lightning.LIGHTNING_BALL;
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);

		if (level() instanceof ServerLevel level && !isRemoved()) {
			BlockPos block = findBlockToStrike(level, hit);

			if (block != null) {
				strike(level, topOf(level, block));
			} else {
				strike(level, hit instanceof EntityHitResult entityHit ? entityHit.getEntity().position() : hit.getLocation());
			}

			discard();
		}
	}

	/** The block that lightning goes to, or null if the ball hit someone in the open. */
	private static @Nullable BlockPos findBlockToStrike(ServerLevel level, HitResult hit) {
		BlockPos landed = null;

		if (hit instanceof BlockHitResult blockHit) {
			landed = blockHit.getBlockPos();
			// Balls fly right through a wire, and hit what is behind it.
			BlockPos inFront = landed.relative(blockHit.getDirection());

			if (takesLightning(level, landed) || level.getBlockState(landed).getBlock() instanceof LightningRodBlock) {
				return landed;
			}

			if (takesLightning(level, inFront)) {
				return inFront;
			}
		}

		BlockPos rod = findRod(level, hit.getLocation());
		return rod == null ? landed : rod;
	}

	private static boolean takesLightning(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.is(Lightning.TESLA_COIL) || state.is(Lightning.BATTERY) || state.is(Lightning.THORS_HAMMER) || state.is(Lightning.COPPER_WIRE);
	}

	private static @Nullable BlockPos findRod(ServerLevel level, Vec3 landed) {
		BlockPos center = BlockPos.containing(landed);
		return BlockPos.betweenClosedStream(center.offset(-ROD_REACH, -ROD_REACH, -ROD_REACH), center.offset(ROD_REACH, ROD_REACH, ROD_REACH))
				.filter(pos -> level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof LightningRodBlock)
				.map(BlockPos::immutable)
				.min(Comparator.comparingDouble(pos -> pos.distToCenterSqr(landed)))
				.orElse(null);
	}

	/** Lightning strikes the block right below where it stands, so it has to stand exactly on top of this one. */
	private static Vec3 topOf(ServerLevel level, BlockPos pos) {
		double height = level.getBlockState(pos).getShape(level, pos).max(Direction.Axis.Y);
		return Vec3.upFromBottomCenterOf(pos, height > 0.0 && height < 1.0 ? height : 1.0);
	}

	private void strike(ServerLevel level, Vec3 pos) {
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);

		if (bolt != null) {
			bolt.snapTo(pos);
			bolt.setCause(getOwner() instanceof ServerPlayer player ? player : null);
			level.addFreshEntity(bolt);
		}
	}
}
