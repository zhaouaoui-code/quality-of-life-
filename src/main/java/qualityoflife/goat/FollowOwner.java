package qualityoflife.goat;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Walks after its owner like a wolf, and turns up next to them when they are too far away. */
final class FollowOwner extends Behavior<Goat> {
	private static final double START_DISTANCE = 10.0;
	/** Between two rams it comes back from here already, and can ram away from its owner the next time. */
	private static final double START_DISTANCE_AFTER_RAM = 4.0;
	private static final int STOP_DISTANCE = 2;
	/** Further than for wolves, which don't run as far to fight. */
	private static final double TELEPORT_DISTANCE = 16.0;
	/** A little faster than someone who walks, or it would never catch up. */
	private static final float SPEED = 1.7F;

	FollowOwner() {
		super(Map.of(MemoryModuleType.BREED_TARGET, MemoryStatus.VALUE_ABSENT));
	}

	@Override
	protected boolean checkExtraStartConditions(ServerLevel level, Goat goat) {
		LivingEntity owner = owner(goat);
		boolean rammed = goat.getBrain().hasMemoryValue(MemoryModuleType.RAM_COOLDOWN_TICKS);
		return owner != null && !goat.closerThan(owner, rammed ? START_DISTANCE_AFTER_RAM : START_DISTANCE);
	}

	@Override
	protected boolean canStillUse(ServerLevel level, Goat goat, long time) {
		LivingEntity owner = owner(goat);
		return owner != null && !goat.closerThan(owner, STOP_DISTANCE + 1.0) && goat.getBrain().isActive(Activity.IDLE) && hasRequiredMemories(goat);
	}

	/** It goes on until it is there. */
	@Override
	protected boolean timedOut(long time) {
		return false;
	}

	@Override
	protected void tick(ServerLevel level, Goat goat, long time) {
		LivingEntity owner = owner(goat);

		if (goat.closerThan(owner, TELEPORT_DISTANCE)) {
			goat.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(owner, true));
			goat.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(owner, SPEED, STOP_DISTANCE));
		} else if (goat.tickCount % 10 == 0) {
			teleport(level, goat, owner.blockPosition());
		}
	}

	@Override
	protected void stop(ServerLevel level, Goat goat, long time) {
		goat.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
	}

	/** The owner, if it can go to them. */
	private static @Nullable LivingEntity owner(Goat goat) {
		LivingEntity owner = ((OwnableEntity) goat).getOwner();
		return owner == null || owner.isSpectator() || goat.isPassenger() || goat.mayBeLeashed() ? null : owner;
	}

	/** Tries a few places around the owner, as the game does for wolves. */
	private static void teleport(ServerLevel level, Goat goat, BlockPos center) {
		RandomSource random = goat.getRandom();

		for (int i = 0; i < 10; i++) {
			int x = random.nextIntBetweenInclusive(-3, 3);
			int z = random.nextIntBetweenInclusive(-3, 3);

			if (Math.abs(x) >= 2 || Math.abs(z) >= 2) {
				BlockPos pos = center.offset(x, random.nextIntBetweenInclusive(-1, 1), z);

				if (canStandAt(level, goat, pos)) {
					goat.snapTo(Vec3.atBottomCenterOf(pos), goat.getYRot(), goat.getXRot());
					goat.getNavigation().stop();
					return;
				}
			}
		}
	}

	private static boolean canStandAt(ServerLevel level, Goat goat, BlockPos pos) {
		return WalkNodeEvaluator.getPathTypeStatic(goat, pos) == PathType.WALKABLE && !(level.getBlockState(pos.below()).getBlock() instanceof LeavesBlock)
				&& level.noCollision(goat, goat.getDimensions(goat.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(pos)));
	}
}
