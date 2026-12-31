package qualityoflife.elemental;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;

/**
 * The water of a wave ball that burst. It flies from the middle in all directions, in the air and under water, and everyone whom
 * it reaches gets hurt. No water is left behind.
 */
public class WaveSplash extends Entity {
	/** How big it is. */
	public enum Size {
		/** Of a ball that someone has thrown. It gets everywhere, and so to them as well. */
		LARGE(8.0F, 6.0F, 12, 400, 150),
		/** Of a ball that a wave has shot. */
		SMALL(2.5F, 3.0F, 6, 90, 30);

		/** How far it gets, in blocks. */
		public final float radius;
		public final float damage;
		/** After how many ticks it is that far. */
		final int ticks;
		/** How many drops fly around. */
		final int drops;
		/** How many more shoot up in the middle. */
		final int fountain;

		Size(float radius, float damage, int ticks, int drops, int fountain) {
			this.radius = radius;
			this.damage = damage;
			this.ticks = ticks;
			this.drops = drops;
			this.fountain = fountain;
		}
	}

	private static final DustParticleOptions WATER = new DustParticleOptions(0x4FD8E8, 1.3F);

	private static final EntityDataAccessor<Boolean> SMALL = SynchedEntityData.defineId(WaveSplash.class, EntityDataSerializers.BOOLEAN);

	private @Nullable Entity owner;
	private final Set<Entity> struck = new HashSet<>();
	/** From where it finds its way to everyone: a little above the middle, so that it gets over a step. */
	private @Nullable Vec3 source;
	private @Nullable WaterPlume plume;

	public WaveSplash(EntityType<? extends WaveSplash> type, Level level) {
		super(type, level);
	}

	/**
	 * Starts one here.
	 *
	 * @param hit whom the ball has hit, and who is hurt enough already
	 */
	public static void start(ServerLevel level, Vec3 spot, Size size, @Nullable Entity owner, @Nullable Entity hit) {
		WaveSplash splash = new WaveSplash(Elementals.WAVE_SPLASH, level);
		splash.owner = owner;
		splash.entityData.set(SMALL, size == Size.SMALL);
		splash.snapTo(spot);

		if (hit != null) {
			splash.struck.add(hit);
		}

		level.addFreshEntity(splash);
		boolean wet = level.getFluidState(BlockPos.containing(spot)).is(FluidTags.WATER);
		level.sendParticles(WATER, spot.x, spot.y, spot.z, 30, 0.9, 0.9, 0.9, 0.0);
		level.sendParticles(wet ? ParticleTypes.BUBBLE : ParticleTypes.SPLASH, spot.x, spot.y, spot.z, 40, 0.75, 0.75, 0.75, 0.3);
		level.playSound(null, spot.x, spot.y, spot.z, Elementals.WAVE_BALL_BURST, SoundSource.NEUTRAL, size == Size.SMALL ? 1.0F : 1.6F,
				(size == Size.SMALL ? 0.9F : 0.6F) + 0.2F * splash.random.nextFloat());
	}

	public Size size() {
		return this.entityData.get(SMALL) ? Size.SMALL : Size.LARGE;
	}

	/** How far it has got, in blocks. */
	private float front() {
		return size().radius * WaterPlume.progress(this.tickCount, size());
	}

	/** What there is to be seen. Only clients ask for it. */
	public WaterPlume plume() {
		if (this.plume == null) {
			this.plume = new WaterPlume(level(), position(), size(), isUnderWater(), this.random);
		}

		return this.plume;
	}

	public boolean isUnderWater() {
		return isWater(BlockPos.containing(position()));
	}

	private boolean isWater(BlockPos pos) {
		return level().getFluidState(pos).is(FluidTags.WATER);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		data.define(SMALL, false);
	}

	@Override
	public void tick() {
		if (level() instanceof ServerLevel level) {
			if (this.tickCount <= size().ticks) {
				drench(level, front());
			} else if (this.tickCount > WaterPlume.life(size())) {
				discard();
			}
		} else {
			spray();
		}
	}

	private void drench(ServerLevel level, double front) {
		Vec3 center = position();

		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(front),
				entity -> entity.isAlive() && !this.struck.contains(entity) && isInItsWay(entity) && entity.getBoundingBox().distanceToSqr(center) <= front * front)) {
			if (reaches(level, victim)) {
				this.struck.add(victim);
				victim.hurtServer(level, damage(level, victim), size().damage);
			}
		}
	}

	private boolean isInItsWay(LivingEntity entity) {
		return entity == this.owner ? size() == Size.LARGE : Foes.isFoe(this.owner, entity);
	}

	/** Walls keep it out. */
	private boolean reaches(ServerLevel level, LivingEntity victim) {
		if (this.source == null) {
			Vec3 above = position().add(0.0, 1.0, 0.0);
			this.source = isFree(level, position(), above) ? above : position();
		}

		return isFree(level, this.source, victim.getEyePosition()) || isFree(level, this.source, victim.getBoundingBox().getCenter());
	}

	private boolean isFree(ServerLevel level, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
	}

	private DamageSource damage(ServerLevel level, LivingEntity victim) {
		// Whoever gets wet from their own ball is not their own enemy.
		return level.damageSources().source(Elementals.WAVE_SPLASH_DAMAGE, this, victim == this.owner ? null : this.owner);
	}

	/** Splashes where drops land, and many little drops or bubbles between the big ones. */
	private void spray() {
		for (WaterPlume.Drop drop : plume().drops()) {
			if (plume().landed(drop, this.tickCount) && this.random.nextInt(3) > 0) {
				Vec3 spot = position().add(plume().position(drop, this.tickCount - 1.0F));
				level().addParticle(ParticleTypes.SPLASH, spot.x, spot.y + 0.1, spot.z, 0.0, 0.1, 0.0);
			}
		}

		if (this.tickCount > size().ticks) {
			return;
		}

		float front = front();
		int drops = Mth.ceil(8.0F * front);

		for (int i = 0; i < drops; i++) {
			// The same number everywhere on the sphere.
			double up = 2.0 * this.random.nextDouble() - 1.0;
			double turn = 2.0 * Math.PI * this.random.nextDouble();
			double flat = Math.sqrt(1.0 - up * up);
			Vec3 way = new Vec3(flat * Math.cos(turn), up, flat * Math.sin(turn));
			Vec3 drop = position().add(way.scale(front * (1.0 - 0.3 * this.random.nextDouble())));
			BlockPos pos = BlockPos.containing(drop);

			if (level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty()) {
				ParticleOptions kind = isWater(pos) ? ParticleTypes.BUBBLE : ParticleTypes.FALLING_WATER;
				level().addParticle(kind, drop.x, drop.y, drop.z, 0.3 * way.x, 0.3 * way.y, 0.3 * way.z);
			}
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public PushReaction getPistonPushReaction() {
		return PushReaction.IGNORE_ENTITY;
	}

	/** As far as the ball. The game would only look at its own size, which is small. */
	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < WaveBall.VISIBLE * WaveBall.VISIBLE;
	}

	@Override
	public boolean isIgnoringBlockTriggers() {
		return true;
	}

	/** It never lives long enough to be worth saving. */
	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}
}
