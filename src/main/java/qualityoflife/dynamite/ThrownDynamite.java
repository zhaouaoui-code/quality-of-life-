package qualityoflife.dynamite;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Explodes where it lands. */
public class ThrownDynamite extends ThrowableItemProjectile {
	/** Small, because TNT has 4. A direct hit takes up to 9 hearts without armor. */
	private static final float POWER = 1.25F;
	/** For fire that it leaves behind, in blocks. */
	private static final double REACH = 3.5;
	private static final int PATCHES = 4;
	private static final double WEIGHT = 0.05;
	/** How fast it tumbles while it flies, in degrees per tick. */
	public static final float SPIN = 24.0F;
	/** From the middle of the tumbling stick to the end of its fuse. */
	private static final double FUSE = 0.33;
	/** From the block it hit, which would shield those around it. */
	private static final double DISTANCE = 0.1;
	/** Blocks weaker than this, like ladders and carpets, hardly shield what is behind them. */
	private static final float SHIELDING = 0.5F;

	private static final ExplosionDamageCalculator DAMAGE = new ExplosionDamageCalculator() {
		/** Nobody can blow up the spawn of a server, or anything else they are not allowed to break. */
		@Override
		public boolean shouldBlockExplode(Explosion explosion, BlockGetter level, BlockPos pos, BlockState state, float power) {
			return !(explosion.getIndirectSourceEntity() instanceof Player player && !explosion.level().mayInteract(player, pos))
					&& super.shouldBlockExplode(explosion, level, pos, state, power);
		}

		/** The next stick should not destroy what the one before has mined. */
		@Override
		public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
			return !(entity instanceof ItemEntity) && super.shouldDamageEntity(explosion, entity);
		}

		/** Explosions this small can't break stone at all otherwise. */
		@Override
		public Optional<Float> getBlockExplosionResistance(Explosion explosion, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid) {
			return super.getBlockExplosionResistance(explosion, level, pos, state, fluid).map(resistance -> resistance * 0.5F);
		}
	};

	public ThrownDynamite(EntityType<? extends ThrownDynamite> type, Level level) {
		super(type, level);
	}

	public ThrownDynamite(Level level, LivingEntity owner, ItemStack stack) {
		super(Dynamite.THROWN_DYNAMITE, owner, level, stack);
	}

	public ThrownDynamite(Level level, double x, double y, double z, ItemStack stack) {
		super(Dynamite.THROWN_DYNAMITE, x, y, z, level, stack);
	}

	@Override
	protected Item getDefaultItem() {
		return Dynamite.DYNAMITE;
	}

	private Flames flames() {
		return getItem().getItem() instanceof DynamiteItem dynamite ? dynamite.flames : Flames.NONE;
	}

	@Override
	protected double getDefaultGravity() {
		return WEIGHT;
	}

	@Override
	public void tick() {
		super.tick();

		// Not right in front of the eyes of whoever threw it.
		if (level().isClientSide() && !isRemoved() && this.tickCount > 2) {
			Vec3 tip = new Vec3(0.0, FUSE, 0.0).xRot(-this.tickCount * SPIN * Mth.DEG_TO_RAD).yRot(getYRot() * Mth.DEG_TO_RAD)
					.add(this.xo, this.yo + getBbHeight() / 2.0, this.zo);
			level().addParticle(ParticleTypes.SMOKE, tip.x, tip.y, tip.z, 0.0, 0.02, 0.0);

			if (this.tickCount % 2 == 0) {
				level().addParticle(flames().particle, tip.x, tip.y, tip.z, 0.0, 0.0, 0.0);
			}
		}
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);

		if (level() instanceof ServerLevel level && !isRemoved()) {
			Vec3 spot = hit instanceof BlockHitResult block ? inFrontOf(level, block) : hit.getLocation();
			discard();

			// Without the thrower, who may have left the server, nobody knows what it may break.
			if (level.getGameRules().get(GameRules.TNT_EXPLODES) && (this.owner == null || getOwner() != null)) {
				level.explode(this, Explosion.getDefaultDamageSource(level, this), DAMAGE, spot, POWER, false, Level.ExplosionInteraction.TNT);
				flames().scatter(level, spot, REACH, PATCHES, getOwner());
			} else {
				level.addFreshEntity(new ItemEntity(level, spot.x, spot.y, spot.z, getItem().copy()));
			}
		}
	}

	/** Explosions treat slabs, stairs and fences like full blocks, so the spot should be outside of the whole block. */
	private static Vec3 inFrontOf(ServerLevel level, BlockHitResult hit) {
		Direction side = hit.getDirection();
		BlockPos pos = hit.getBlockPos();
		BlockPos next = pos.relative(side);
		Vec3 spot = hit.getLocation().relative(side, DISTANCE);

		if (BlockPos.containing(spot).equals(pos) && level.getBlockState(pos).getBlock().getExplosionResistance() >= SHIELDING
				&& level.getBlockState(next).getCollisionShape(level, next).isEmpty() && level.getFluidState(next).isEmpty()) {
			Direction.Axis axis = side.getAxis();
			return spot.with(axis, Vec3.atCenterOf(pos).relative(side, 0.5 + DISTANCE).get(axis));
		}

		return spot;
	}
}
