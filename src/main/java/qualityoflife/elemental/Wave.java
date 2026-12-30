package qualityoflife.elemental;

import java.util.EnumSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;

/**
 * A blaze of the deep sea. It floats in the water and shoots three wave balls at a time. Blazes can't stand water, and
 * this one can't do without. Unlike blazes, it makes no sound until someone hits it.
 */
public class Wave extends Monster {
	public static final TagKey<Biome> SEAS = TagKey.create(Registries.BIOME, QualityOfLife.id("waves_live_in"));

	/** They stay this far below the surface of the sea, where it is dark in the daytime, too. */
	private static final int MIN_DEPTH = 10;
	/** Only one in this many tries succeeds. Drowned, which are as common otherwise, have 40. */
	private static final int RARITY = 60;
	/** How long it can do without water, in ticks. */
	private static final int DRY_TICKS = 40;
	private static final int DRY_INTERVAL = 10;

	private static final EntityDataAccessor<Boolean> CHARGED = SynchedEntityData.defineId(Wave.class, EntityDataSerializers.BOOLEAN);

	private int dryTicks;
	/** For clients: how far it is about to shoot, from 0 to 1. */
	private float charge;
	private float oldCharge;

	public Wave(EntityType<? extends Wave> type, Level level) {
		super(type, level);
		this.xpReward = 10;
		this.moveControl = new SwimControl(this);
		setPathfindingMalus(PathType.WATER, 0.0F);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
				.add(Attributes.MAX_HEALTH, 20.0)
				.add(Attributes.MOVEMENT_SPEED, 0.17)
				.add(Attributes.FOLLOW_RANGE, 24.0);
	}

	public static boolean checkSpawnRules(EntityType<Wave> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (!level.getFluidState(pos).is(FluidTags.WATER) || !level.getFluidState(pos.below()).is(FluidTags.WATER)) {
			return false;
		}

		return EntitySpawnReason.isSpawner(reason)
				|| pos.getY() <= level.getSeaLevel() - MIN_DEPTH && random.nextInt(RARITY) == 0 && isDarkEnoughToSpawn(level, pos, random);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new ShootGoal());
		this.goalSelector.addGoal(4, new RandomSwimmingGoal(this, 0.6, 40));
		this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(6, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		// Those who only pass by in a boat have nothing to fear.
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true, (target, level) -> target.isInWater()));
	}

	@Override
	protected PathNavigation createNavigation(Level level) {
		return new WaterBoundPathNavigation(this, level);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		super.defineSynchedData(data);
		data.define(CHARGED, false);
	}

	/** Whether it is about to shoot. */
	public boolean isCharged() {
		return this.entityData.get(CHARGED);
	}

	private void setCharged(boolean charged) {
		this.entityData.set(CHARGED, charged);
	}

	public float getCharge(float partialTick) {
		return Mth.lerp(partialTick, this.oldCharge, this.charge);
	}

	@Override
	public void aiStep() {
		super.aiStep();

		if (level().isClientSide()) {
			this.oldCharge = this.charge;
			this.charge = Mth.lerp(0.15F, this.charge, isCharged() ? 1.0F : 0.0F);

			if (isInWater()) {
				for (int i = 0; i < (isCharged() ? 3 : 1); i++) {
					level().addParticle(ParticleTypes.BUBBLE, getRandomX(0.6), getRandomY(), getRandomZ(0.6), 0.0, 0.05, 0.0);
				}
			}
		} else if (level() instanceof ServerLevel level && isAlive()) {
			if (isInWaterOrRain()) {
				this.dryTicks = 0;
			} else if (++this.dryTicks > DRY_TICKS && this.dryTicks % DRY_INTERVAL == 0) {
				hurtServer(level, damageSources().dryOut(), 1.0F);
			}

			// Like a fish, it jumps around until it is back in the water.
			if (!isInWater() && onGround()) {
				setDeltaMovement(getDeltaMovement().add((this.random.nextFloat() * 2.0F - 1.0F) * 0.3F, 0.4, (this.random.nextFloat() * 2.0F - 1.0F) * 0.3F));
				setOnGround(false);
				this.needsSync = true;
			}
		}
	}

	@Override
	protected void travelInWater(Vec3 input, double gravity, boolean isFalling, double oldY) {
		move(MoverType.SELF, getDeltaMovement());
		setDeltaMovement(getDeltaMovement().scale(0.9));
	}

	@Override
	public boolean canBreatheUnderwater() {
		return true;
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}

	/** Others can't spawn in water. */
	@Override
	public boolean checkSpawnObstruction(LevelReader level) {
		return level.isUnobstructed(this);
	}

	@Override
	public float getWalkTargetValue(BlockPos pos, LevelReader level) {
		return level.getFluidState(pos).is(FluidTags.WATER) ? 10.0F : super.getWalkTargetValue(pos, level);
	}

	@Override
	protected MovementEmission getMovementEmission() {
		return MovementEmission.EVENTS;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return Elementals.WAVE_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Elementals.WAVE_DEATH;
	}

	/** Swims straight to where it wants to go, up and down as well. */
	private static class SwimControl extends MoveControl<Wave> {
		private static final double PUSH = 0.1;

		SwimControl(Wave wave) {
			super(wave);
		}

		@Override
		public void tick() {
			if (this.operation != Operation.MOVE_TO || this.mob.getNavigation().isDone() || !this.mob.isInWater()) {
				this.mob.setSpeed(0.0F);
				return;
			}

			Vec3 way = new Vec3(this.wantedX - this.mob.getX(), this.wantedY - this.mob.getY(), this.wantedZ - this.mob.getZ());

			if (way.lengthSqr() < 1.0E-4) {
				return;
			}

			float speed = (float) (this.speedModifier * this.mob.getAttributeValue(Attributes.MOVEMENT_SPEED));
			this.mob.setSpeed(speed);
			this.mob.setDeltaMovement(this.mob.getDeltaMovement().add(way.normalize().scale(speed * PUSH)));

			if (this.mob.getTarget() == null && way.horizontalDistanceSqr() > 1.0E-4) {
				float turned = rotlerp(this.mob.getYRot(), (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F, 10.0F);
				this.mob.setYRot(turned);
				this.mob.yBodyRot = turned;
			}
		}
	}

	/** Shoots three balls, one after the other, and then rests. */
	private class ShootGoal extends Goal {
		private static final double REACH = 16.0;
		/** It keeps this far away. */
		private static final double NEAR = 6.0;
		private static final int CHARGE_TICKS = 30;
		private static final int BETWEEN_TICKS = 6;
		private static final int REST_TICKS = 80;
		private static final int BALLS = 3;
		/** Slower than those that players throw, so there is time to get out of their way. */
		private static final float BALL_SPEED = 0.9F;
		private static final float SPREAD = 4.0F;
		private static final int INTERVAL = 10;

		/** 0 while it rests, 1 while it charges, and then one more after each ball. */
		private int step;
		private int time;
		private int nextMove;

		ShootGoal() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = getTarget();
			return target != null && target.isAlive() && canAttack(target);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			this.step = 0;
			this.time = BETWEEN_TICKS;
			this.nextMove = 0;
		}

		@Override
		public void stop() {
			setCharged(false);
			getNavigation().stop();
		}

		@Override
		public void tick() {
			LivingEntity target = getTarget();

			if (target == null) {
				return;
			}

			boolean sees = getSensing().hasLineOfSight(target);
			getLookControl().setLookAt(target, 20.0F, 30.0F);
			setYRot(Mth.rotLerp(0.2F, getYRot(), (float) (Mth.atan2(target.getZ() - getZ(), target.getX() - getX()) * Mth.RAD_TO_DEG) - 90.0F));

			if (Wave.this.tickCount >= this.nextMove) {
				this.nextMove = Wave.this.tickCount + INTERVAL;
				keepDistance(target, sees);
			}

			if (--this.time <= 0) {
				if (sees && isInWater() && distanceToSqr(target) <= REACH * REACH) {
					next(target);
				} else if (this.step > 0) {
					rest();
				}
			}
		}

		private void keepDistance(LivingEntity target, boolean sees) {
			double distance = distanceTo(target);

			if (!sees || distance > REACH * 0.7) {
				getNavigation().moveTo(target, 1.0);
			} else if (distance < NEAR) {
				Vec3 away = position().subtract(target.position()).normalize().scale(NEAR).add(position());
				getNavigation().moveTo(away.x, away.y, away.z, 1.0);
			} else {
				getNavigation().stop();
			}
		}

		private void next(LivingEntity target) {
			this.step++;

			if (this.step == 1) {
				setCharged(true);
				this.time = CHARGE_TICKS;
				playSound(Elementals.WAVE_CHARGE, 1.0F, 1.0F);
			} else if (this.step <= BALLS + 1) {
				this.time = BETWEEN_TICKS;
				shoot(target);
			} else {
				rest();
			}
		}

		private void rest() {
			this.step = 0;
			this.time = REST_TICKS;
			setCharged(false);
		}

		private void shoot(LivingEntity target) {
			if (level() instanceof ServerLevel level) {
				WaveBall ball = new WaveBall(level, Wave.this, ItemStack.EMPTY);
				Vec3 way = target.getBoundingBox().getCenter().subtract(ball.position());
				Projectile.spawnProjectileUsingShoot(ball, level, ItemStack.EMPTY, way.x, way.y, way.z, BALL_SPEED, SPREAD);
				playSound(Elementals.WAVE_SHOOT, 1.0F, 0.9F + 0.2F * getRandom().nextFloat());
			}
		}
	}
}
