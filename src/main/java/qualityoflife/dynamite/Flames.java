package qualityoflife.dynamite;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/** What an explosive leaves behind: nothing, or patches of fire here and there. */
public enum Flames implements Filling {
	NONE(ParticleTypes.SMALL_FLAME),
	FIRE(ParticleTypes.FLAME),
	SOUL_FIRE(ParticleTypes.SOUL_FIRE_FLAME);

	/** Flames can land on ledges, and fall into the crater or further. */
	private static final int HIGHEST = 3;
	private static final int DEEPEST = 6;
	/** In blocks. The crater of TNT in open ground is about as wide. */
	private static final double WHOLE_REACH = 6.0;
	private static final double STICK_REACH = 3.5;

	private final SimpleParticleType particle;

	Flames(SimpleParticleType particle) {
		this.particle = particle;
	}

	@Override
	public SimpleParticleType sparks() {
		return this.particle;
	}

	@Override
	public void spill(ServerLevel level, Vec3 center, Amount amount, @Nullable Entity owner) {
		boolean whole = amount == Amount.TNT;
		scatter(level, center, whole ? WHOLE_REACH : STICK_REACH, whole ? 12 : 4, owner);
	}

	/**
	 * After the explosion, so that they also burn in the crater. The patches lie in all directions, with gaps between them.
	 * Water stops the flames as it stops the blast.
	 */
	private void scatter(ServerLevel level, Vec3 center, double reach, int patches, @Nullable Entity owner) {
		if (this == NONE || !level.getFluidState(BlockPos.containing(center)).isEmpty()) {
			return;
		}

		RandomSource random = level.getRandom();
		// A bit higher, or the smallest bump in the ground would stop them.
		Vec3 start = center.add(0.0, 1.0, 0.0);
		start = level.getBlockState(BlockPos.containing(start)).getCollisionShape(level, BlockPos.containing(start)).isEmpty() ? start : center;
		level.sendParticles(this.particle, center.x, center.y + 0.5, center.z, patches * 6, 0.3, 0.3, 0.3, reach * 0.03);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0F, 0.8F + random.nextFloat() * 0.3F);

		for (int i = 0; i < patches; i++) {
			double angle = (i + random.nextDouble()) / patches * Mth.TWO_PI;
			double distance = reach * Math.sqrt(random.nextDouble());
			BlockPos middle = BlockPos.containing(center.x + Math.cos(angle) * distance, center.y, center.z + Math.sin(angle) * distance);

			for (BlockPos column : BlockPos.betweenClosed(middle.offset(-1, 0, -1), middle.offset(1, 0, 1))) {
				int away = column.distManhattan(middle);

				if (random.nextFloat() < (away == 0 ? 1.0F : away == 1 ? 0.35F : 0.1F)) {
					light(level, start, column, owner);
				}
			}
		}
	}

	private void light(ServerLevel level, Vec3 start, BlockPos column, @Nullable Entity owner) {
		BlockPos pos = findGround(level, column);

		if (pos != null && mayChange(level, pos, owner) && flyTo(level, start, pos)) {
			level.setBlockAndUpdate(pos, this == SOUL_FIRE ? Dynamite.FADING_SOUL_FIRE.defaultBlockState() : BaseFireBlock.getState(level, pos));
		}
	}

	/** The free spot on top of the ground nearest to this height. */
	private static @Nullable BlockPos findGround(ServerLevel level, BlockPos column) {
		for (int step = 0; step <= DEEPEST; step++) {
			if (canBurn(level, column.below(step))) {
				return column.below(step);
			}

			if (step <= HIGHEST && canBurn(level, column.above(step))) {
				return column.above(step);
			}
		}

		return null;
	}

	private static boolean canBurn(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.canBeReplaced() && state.getFluidState().isEmpty() && !state.is(BlockTags.FIRE)
				&& level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
	}

	/** Not through walls, or a blast in one room would set the next one on fire. */
	private static boolean flyTo(ServerLevel level, Vec3 start, BlockPos pos) {
		return level.clip(new ClipContext(start, Vec3.atCenterOf(pos), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()))
				.getType() == HitResult.Type.MISS;
	}

	private static boolean mayChange(ServerLevel level, BlockPos pos, @Nullable Entity owner) {
		return !(owner instanceof Player player) || level.mayInteract(player, pos);
	}
}
