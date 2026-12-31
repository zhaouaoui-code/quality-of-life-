package qualityoflife.elemental;

import java.util.Comparator;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;

/**
 * A ball of water that bursts at the first one it hits, or on the ground, and drenches everyone far around. Under water it is
 * as fast as in the air, and does not sink. It only flies straight ahead and never follows anyone.
 */
public class WaveBall extends Projectile {
	/** For whoever it hits. */
	public static final float DAMAGE = 6.0F;
	/** In the air it falls a little, like a snowball. */
	private static final double WEIGHT = 0.03;
	private static final int LIFETIME = 60;
	/** Someone it only just misses is hit as well. */
	private static final double MARGIN = 0.3;
	private static final double VISIBLE = 96.0;
	private static final double NOT_IN_FACE = 3.5;

	private WaveSplash.Size size = WaveSplash.Size.LARGE;

	public WaveBall(EntityType<? extends WaveBall> type, Level level) {
		super(type, level);
	}

	public WaveBall(Level level, LivingEntity owner, ItemStack stack) {
		this(Elementals.THROWN_WAVE_BALL, level);
		setOwner(owner);
		this.size = owner instanceof Wave ? WaveSplash.Size.SMALL : WaveSplash.Size.LARGE;
		setPos(owner.getX(), owner.getEyeY() - 0.1, owner.getZ());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
	}

	@Override
	protected double getDefaultGravity() {
		return isInWater() ? 0.0 : WEIGHT;
	}

	@Override
	public void tick() {
		super.tick();
		applyGravity();
		Vec3 from = position();
		Vec3 to = from.add(getDeltaMovement());
		BlockHitResult block = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));

		if (block.getType() != HitResult.Type.MISS) {
			to = block.getLocation();
		}

		if (level() instanceof ServerLevel level) {
			Entity target = findFirst(level, from, to);

			if (target != null) {
				if (target.deflection(this) != ProjectileDeflection.NONE) {
					hitTargetOrDeflectSelf(new EntityHitResult(target));
				} else {
					strike(level, target, target.getBoundingBox().inflate(MARGIN).clip(from, to).orElse(from));
					discard();
				}

				if (isRemoved()) {
					return;
				}
			} else if (block.getType() != HitResult.Type.MISS) {
				setPos(to);
				// Not inside of the wall, or it would keep all of the water.
				WaveSplash.start(level, to.relative(block.getDirection(), 0.1), this.size, getOwner(), null);
				onHit(block);
				discard();
				return;
			} else if (this.tickCount >= LIFETIME) {
				WaveSplash.start(level, to, this.size, getOwner(), null);
				discard();
				return;
			}
		} else {
			leaveTrail(from, to);
		}

		setPos(to);
		updateRotation();
		applyEffectsFromBlocks();
	}

	/** The first one on its way in this tick, or null. */
	private @Nullable Entity findFirst(ServerLevel level, Vec3 from, Vec3 to) {
		return level.getEntities(this, new AABB(from, to).inflate(1.0), entity -> canHitEntity(entity) && isOnWay(entity, from, to)).stream()
				.min(Comparator.comparingDouble(entity -> entity.getBoundingBox().getCenter().distanceToSqr(from))).orElse(null);
	}

	private static boolean isOnWay(Entity entity, Vec3 from, Vec3 to) {
		AABB box = entity.getBoundingBox().inflate(MARGIN);
		return box.contains(from) || box.clip(from, to).isPresent();
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return super.canHitEntity(entity) && !(entity instanceof LivingEntity living && !Foes.isFoe(getOwner(), living));
	}

	private void strike(ServerLevel level, Entity target, Vec3 spot) {
		Entity owner = getOwner();

		if (owner instanceof LivingEntity thrower) {
			thrower.setLastHurtMob(target);
		}

		target.hurtServer(level, level.damageSources().source(Elementals.WAVE_BALL_DAMAGE, this, owner == null ? this : owner), DAMAGE);
		WaveSplash.start(level, spot, this.size, owner, Foes.bodyOf(target));
	}

	private void leaveTrail(Vec3 from, Vec3 to) {
		ParticleOptions drop = isInWater() ? ParticleTypes.BUBBLE : ParticleTypes.FALLING_WATER;

		// Not right in front of the eyes of whoever threw it.
		if (this.tickCount > 2) {
			for (int i = 0; i < 3; i++) {
				Vec3 spot = from.lerp(to, this.random.nextDouble());
				level().addParticle(drop, spot.x, spot.y + 0.1, spot.z, 0.0, 0.0, 0.0);
			}
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("small", this.size == WaveSplash.Size.SMALL);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.size = input.getBooleanOr("small", false) ? WaveSplash.Size.SMALL : WaveSplash.Size.LARGE;
	}

	/** As far as it flies, and not right in front of the eyes of whoever threw it. */
	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < VISIBLE * VISIBLE && (this.tickCount >= 2 || distance > NOT_IN_FACE * NOT_IN_FACE);
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}
}
