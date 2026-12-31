package qualityoflife.elemental;

import java.util.HashSet;
import java.util.Map;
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
 * The water of a wave ball that burst. It spreads from the middle, and everyone whom it reaches gets hurt. It rolls over the
 * ground as a wave, on land and under water, and high above the ground of the sea it rolls through the water as a ring. No
 * water is left behind.
 */
public class WaveSplash extends Entity {
	/** How big it is. */
	public enum Size {
		/** Of a ball that someone has thrown. It gets everywhere, and so to them as well. */
		LARGE(8.0F, 6.0F, 1.1F, 0.6F, 2.6F),
		/** Of a ball that a wave has shot. */
		SMALL(2.5F, 3.0F, 0.5F, 0.5F, 1.4F);

		/** How far it gets, in blocks. */
		public final float radius;
		public final float damage;
		/** How high the wave is, in blocks. */
		public final float height;
		/** How fast it spreads, in blocks per tick. */
		public final float speed;
		/** How wide the wave is, in blocks. */
		public final float width;

		Size(float radius, float damage, float height, float speed, float width) {
			this.radius = radius;
			this.damage = damage;
			this.height = height;
			this.speed = speed;
			this.width = width;
		}
	}

	/** The ball can hit a wall, or something that flies. The ground can be this far below. */
	private static final int MAX_DROP = 4;
	/** Water doesn't fall through water, so there it has to be this close. */
	private static final int MAX_DROP_UNDER_WATER = 1;
	private static final DustParticleOptions WATER = new DustParticleOptions(0x4FD8E8, 1.3F);

	private static final EntityDataAccessor<Boolean> SMALL = SynchedEntityData.defineId(WaveSplash.class, EntityDataSerializers.BOOLEAN);

	private @Nullable Entity owner;
	private final Set<Entity> struck = new HashSet<>();
	/** From where it finds its way to everyone: a little above the middle, so that it gets over a step. */
	private @Nullable Vec3 source;
	private @Nullable Map<BlockPos, QuakeGround.Piece> ground;
	private boolean floating;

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
	public float front(float partialTick) {
		return (this.tickCount + partialTick) * size().speed;
	}

	/** How high the wave is this far away from the middle, in blocks. It is steep in front, gets lower behind, and loses its strength on its way. */
	public static float heightAt(Size size, double front, double distance) {
		double way = (front - distance) / size.width;

		if (way <= 0.0 || way >= 1.0 || distance > size.radius) {
			return 0.0F;
		}

		return (float) (size.height * (1.0 - 0.6 * distance / size.radius) * Math.sin(Math.PI * Math.sqrt(way)));
	}

	/** The ground that it runs over, or the water that it runs through. It is only there to be seen. */
	public Map<BlockPos, QuakeGround.Piece> ground() {
		if (this.ground == null) {
			this.ground = findGround();
		}

		return this.ground;
	}

	/** Whether it runs through the water, far away from the ground. */
	public boolean isFloating() {
		ground();
		return this.floating;
	}

	private Map<BlockPos, QuakeGround.Piece> findGround() {
		BlockPos middle = BlockPos.containing(position());
		boolean wet = isUnderWater();

		for (int down = 0; down <= (wet ? MAX_DROP_UNDER_WATER : MAX_DROP); down++) {
			BlockPos below = middle.below(down);

			if (QuakeGround.isGround(level(), below)) {
				return QuakeGround.around(level(), new Vec3(getX(), below.getY() + 1.0, getZ()), size().radius);
			}
		}

		this.floating = wet;
		return wet ? QuakeGround.waterAround(level(), position(), size().radius) : Map.of();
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
		float front = front(0.0F);

		if (level() instanceof ServerLevel level) {
			drench(level, Math.min(front, size().radius));

			if (front - size().width > size().radius) {
				discard();
			}
		} else if (front <= size().radius) {
			spray(front);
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

	/** Drops all along the wave, and all around in the air or in the water. */
	private void spray(float front) {
		Size size = size();

		for (QuakeGround.Piece piece : ground().values()) {
			if (piece.distance() <= front && piece.distance() > front - size.speed) {
				double x = piece.pos().getX() + this.random.nextDouble();
				double z = piece.pos().getZ() + this.random.nextDouble();
				double y = piece.top() + 0.2 + size.height * this.random.nextDouble();

				if (isWater(BlockPos.containing(x, y, z))) {
					level().addParticle(ParticleTypes.BUBBLE, x, y, z, 0.0, 0.1, 0.0);
				} else {
					level().addParticle(ParticleTypes.SPLASH, x, y, z, 0.0, 0.1, 0.0);
					level().addParticle(ParticleTypes.FALLING_WATER, x, y + 0.2, z, 0.0, 0.0, 0.0);
				}
			}
		}

		int drops = Mth.ceil(8.0F * front);

		for (int i = 0; i < drops; i++) {
			// The same number everywhere on the sphere.
			double up = 2.0 * this.random.nextDouble() - 1.0;
			double turn = 2.0 * Math.PI * this.random.nextDouble();
			double flat = Math.sqrt(1.0 - up * up);
			Vec3 way = new Vec3(flat * Math.cos(turn), up, flat * Math.sin(turn));
			Vec3 drop = position().add(way.scale(front - size.speed * this.random.nextDouble()));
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
