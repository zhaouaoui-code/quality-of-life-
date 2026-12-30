package qualityoflife.elemental;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.Foes;

/**
 * A ball of water that bursts at everyone it hits, and flies on through them until it has hit three. Under water it is as
 * fast as in the air, and does not sink. It only flies straight ahead and never follows anyone.
 */
public class WaveBall extends Projectile {
	/** How many it can hit. */
	public static final int MOST_HITS = 3;
	/** For whoever it hits. */
	public static final float DAMAGE = 6.0F;
	/** For everyone else around them. */
	public static final float SPLASH_DAMAGE = 3.0F;
	/** How far away from the ball they can be, in blocks. */
	public static final double SPLASH_REACH = 2.5;
	/** In the air it falls a little, like a snowball. */
	private static final double WEIGHT = 0.03;
	private static final int LIFETIME = 60;
	/** Someone it only just misses is hit as well. */
	private static final double MARGIN = 0.3;
	private static final double VISIBLE = 96.0;
	private static final double NOT_IN_FACE = 3.5;
	private static final DustParticleOptions WATER = new DustParticleOptions(0x4FD8E8, 1.3F);

	private final Set<Entity> struck = new HashSet<>();

	public WaveBall(EntityType<? extends WaveBall> type, Level level) {
		super(type, level);
	}

	public WaveBall(Level level, LivingEntity owner, ItemStack stack) {
		this(Elementals.THROWN_WAVE_BALL, level);
		setOwner(owner);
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
			strikeAll(level, from, to);

			if (isRemoved()) {
				return;
			}

			if (block.getType() != HitResult.Type.MISS || this.tickCount >= LIFETIME) {
				setPos(to);
				splash(level, to);

				if (block.getType() != HitResult.Type.MISS) {
					onHit(block);
				}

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

	/** Hits everyone on its way in this tick, one after the other. */
	private void strikeAll(ServerLevel level, Vec3 from, Vec3 to) {
		List<Entity> onItsWay = level.getEntities(this, new AABB(from, to).inflate(1.0),
				entity -> canHitEntity(entity) && isOnWay(entity, from, to));
		onItsWay.sort(Comparator.comparingDouble(entity -> entity.getBoundingBox().getCenter().distanceToSqr(from)));

		for (Entity target : onItsWay) {
			if (target.deflection(this) != ProjectileDeflection.NONE) {
				hitTargetOrDeflectSelf(new EntityHitResult(target));
				return;
			}

			if (!this.struck.add(bodyOf(target))) {
				continue;
			}

			strike(level, target, target.getBoundingBox().inflate(MARGIN).clip(from, to).orElse(from));

			if (this.struck.size() >= MOST_HITS) {
				discard();
				return;
			}
		}
	}

	private static boolean isOnWay(Entity entity, Vec3 from, Vec3 to) {
		AABB box = entity.getBoundingBox().inflate(MARGIN);
		return box.contains(from) || box.clip(from, to).isPresent();
	}

	/** The dragon has many parts, but counts only once. */
	private static Entity bodyOf(Entity entity) {
		return entity instanceof EnderDragonPart part ? part.parentMob : entity;
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return !this.struck.contains(bodyOf(entity)) && super.canHitEntity(entity) && !(entity instanceof LivingEntity living && !Foes.isFoe(getOwner(), living));
	}

	private void strike(ServerLevel level, Entity target, Vec3 spot) {
		Entity owner = getOwner();

		if (owner instanceof LivingEntity thrower) {
			thrower.setLastHurtMob(target);
		}

		target.hurtServer(level, damage(level), DAMAGE);
		splash(level, spot);
	}

	private DamageSource damage(ServerLevel level) {
		Entity owner = getOwner();
		return level.damageSources().source(Elementals.WAVE_BALL_DAMAGE, this, owner == null ? this : owner);
	}

	/** Bursts here. Everyone around gets wet, except for those that it has hit. */
	private void splash(ServerLevel level, Vec3 spot) {
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(spot, spot).inflate(SPLASH_REACH), entity -> entity.isAlive()
				&& !this.struck.contains(entity) && Foes.isFoe(getOwner(), entity) && entity.getBoundingBox().distanceToSqr(spot) <= SPLASH_REACH * SPLASH_REACH)) {
			if (level.clip(new ClipContext(spot, victim.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS) {
				victim.hurtServer(level, damage(level), SPLASH_DAMAGE);
			}
		}

		level.sendParticles(WATER, spot.x, spot.y, spot.z, 30, SPLASH_REACH * 0.35, SPLASH_REACH * 0.35, SPLASH_REACH * 0.35, 0.0);
		level.sendParticles(isInWater() ? ParticleTypes.BUBBLE : ParticleTypes.SPLASH, spot.x, spot.y, spot.z, 40, SPLASH_REACH * 0.3, SPLASH_REACH * 0.3, SPLASH_REACH * 0.3, 0.3);
		level.playSound(null, spot.x, spot.y, spot.z, Elementals.WAVE_BALL_BURST, SoundSource.NEUTRAL, 1.0F, 0.9F + 0.2F * this.random.nextFloat());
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
