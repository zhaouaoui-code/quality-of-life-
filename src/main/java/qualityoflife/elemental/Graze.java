package qualityoflife.elemental;

import java.util.EnumSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;

/**
 * What a blaze is to fire and a breeze to wind, this is to the forest floor. It jumps at its enemies, and where it lands
 * the ground shakes in a ring around it. Its moss and wood are those of the forest it comes from.
 */
public class Graze extends Monster {
	/** Forests in which all moss is pale. */
	public static final TagKey<Biome> PALE_FORESTS = TagKey.create(Registries.BIOME, QualityOfLife.id("pale_grazes_live_in"));
	public static final TagKey<Biome> FORESTS = TagKey.create(Registries.BIOME, QualityOfLife.id("grazes_live_in"));
	public static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, QualityOfLife.id("grazes_spawn_on"));

	/** What it is doing. */
	public enum Stance {
		STANDING, CROUCHING, LEAPING
	}

	private static final EntityDataAccessor<Boolean> PALE = SynchedEntityData.defineId(Graze.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> STANCE = SynchedEntityData.defineId(Graze.class, EntityDataSerializers.INT);

	/** For clients: how far it has crouched or stretched, from -1 to 1. */
	private float stretch;
	private float oldStretch;

	public Graze(EntityType<? extends Graze> type, Level level) {
		super(type, level);
		this.xpReward = 10;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
				.add(Attributes.MAX_HEALTH, 30.0)
				.add(Attributes.MOVEMENT_SPEED, 0.27)
				.add(Attributes.STEP_HEIGHT, 1.0)
				.add(Attributes.FOLLOW_RANGE, 24.0);
	}

	/** They come out where it is dark on the ground of the forest, but not in the caves below. */
	public static boolean checkSpawnRules(EntityType<Graze> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return checkMonsterSpawnRules(type, level, reason, pos, random);
		}

		return level.getBlockState(pos.below()).is(GROUND) && level.getBrightness(LightLayer.SKY, pos) > 0
				&& checkMonsterSpawnRules(type, level, reason, pos, random);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new LeapGoal());
		this.goalSelector.addGoal(2, new ApproachGoal());
		this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7));
		this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		super.defineSynchedData(data);
		data.define(PALE, false);
		data.define(STANCE, 0);
	}

	/** Whether it comes from a pale garden, and looks like it. Others come from a dark forest. */
	public boolean isPale() {
		return this.entityData.get(PALE);
	}

	public Stance stance() {
		return Stance.values()[Mth.clamp(this.entityData.get(STANCE), 0, Stance.values().length - 1)];
	}

	private void setStance(Stance stance) {
		this.entityData.set(STANCE, stance.ordinal());
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData group) {
		this.entityData.set(PALE, level.getBiome(blockPosition()).is(PALE_FORESTS));
		return super.finalizeSpawn(level, difficulty, reason, group);
	}

	@Override
	public void tick() {
		super.tick();

		if (level().isClientSide()) {
			this.oldStretch = this.stretch;
			this.stretch = Mth.lerp(0.35F, this.stretch, switch (stance()) {
				case STANDING -> 0.0F;
				case CROUCHING -> -1.0F;
				case LEAPING -> 1.0F;
			});

			if (this.random.nextInt(stance() == Stance.STANDING ? 12 : 3) == 0) {
				level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, (isPale() ? Blocks.PALE_MOSS_BLOCK : Blocks.MOSS_BLOCK).defaultBlockState()),
						getRandomX(0.6), getY(0.3 + 0.5 * this.random.nextDouble()), getRandomZ(0.6), 0.0, 0.0, 0.0);
			}
		}
	}

	/** Below 0 when it crouches, and above when it flies through the air. */
	public float getStretch(float partialTick) {
		return Mth.lerp(partialTick, this.oldStretch, this.stretch);
	}

	/** Falling does it no harm, so it jumps down after its enemies. */
	@Override
	public int getMaxFallDistance() {
		return 12;
	}

	/** It jumps higher than that all the time. */
	@Override
	public boolean causeFallDamage(double distance, float factor, DamageSource source) {
		return false;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return Elementals.GRAZE_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return Elementals.GRAZE_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Elementals.GRAZE_DEATH;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("pale", isPale());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(PALE, input.getBooleanOr("pale", false));
	}

	/** Crouches, jumps at its enemy, and lets the ground shake. */
	private class LeapGoal extends Goal {
		private static final double REACH = 9.0;
		/** From this close it hears its enemy behind a wall or a tree. */
		private static final double HEARING = 4.0;
		private static final int CROUCH_TICKS = 14;
		private static final int MIN_REST = 35;
		private static final int MAX_REST = 60;
		/** It never flies longer, but it can get stuck in something. */
		private static final int MOST_AIR_TICKS = 60;
		/** Blocks per tick. That gets it about three and a half blocks up. */
		private static final double JUMP = 0.78;
		/** The ring starts beside its enemy, and not below. */
		private static final double SHORT_BY = 1.3;
		private static final double GRAVITY = 0.08;
		private static final double DRAG = 0.98;
		private static final double AIR_DRAG = 0.91;

		private int nextTime;
		private int crouchTicks;
		private int airTicks;
		private boolean done;

		LeapGoal() {
			// Without the one for jumping, because it needs that to keep its head above water.
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = getTarget();
			return target != null && target.isAlive() && Graze.this.tickCount >= this.nextTime && canLeap()
					&& distanceToSqr(target) <= REACH * REACH
					&& (distanceToSqr(target) <= HEARING * HEARING || getSensing().hasLineOfSight(target));
		}

		/** Shallow water does not stop it. */
		private boolean canLeap() {
			return (onGround() || isInWater()) && !isUnderWater();
		}

		@Override
		public boolean canContinueToUse() {
			return !this.done;
		}

		@Override
		public boolean isInterruptable() {
			return false;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			this.crouchTicks = 0;
			this.airTicks = 0;
			this.done = false;
			getNavigation().stop();
			setStance(Stance.CROUCHING);
			playSound(Elementals.GRAZE_CROUCH, 1.0F, 1.0F);
		}

		@Override
		public void stop() {
			setStance(Stance.STANDING);
			this.nextTime = Graze.this.tickCount + getRandom().nextIntBetweenInclusive(MIN_REST, MAX_REST);
		}

		@Override
		public void tick() {
			LivingEntity target = getTarget();

			if (stance() == Stance.CROUCHING) {
				if (target == null || !target.isAlive() || isUnderWater()) {
					this.done = true;
					return;
				}

				getLookControl().setLookAt(target, 30.0F, 30.0F);

				if (++this.crouchTicks >= CROUCH_TICKS && canLeap()) {
					leap(target);
				}
			} else if (++this.airTicks > 2 && (onGround() || isUnderWater() || this.airTicks > MOST_AIR_TICKS)) {
				this.done = true;

				if (onGround() && level() instanceof ServerLevel level) {
					Earthquake.start(level, position(), Earthquake.Size.LARGE, Graze.this);
				}
			}
		}

		private void leap(LivingEntity target) {
			Vec3 way = target.position().subtract(position());
			double distance = Mth.clamp(way.horizontalDistance() - SHORT_BY, 0.0, REACH);
			Vec3 forward = distance == 0.0 ? Vec3.ZERO : way.multiply(1.0, 0.0, 1.0).normalize().scale(distance / flightLength(way.y));
			setStance(Stance.LEAPING);
			setYRot((float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F);
			// On the ground it would lose half of its speed right away.
			setOnGround(false);
			setDeltaMovement(forward.x, JUMP, forward.z);
			Graze.this.needsSync = true;
			playSound(Elementals.GRAZE_LEAP, 1.2F, 0.9F + 0.2F * getRandom().nextFloat());
		}

		/** How far it flies for each block per tick that it starts with, if it comes down this much higher or lower. */
		private static double flightLength(double up) {
			double y = 0.0;
			double speed = JUMP;
			double length = 0.0;
			double forward = 1.0;

			for (int i = 0; i < MOST_AIR_TICKS && (speed > 0.0 || y > up); i++) {
				y += speed;
				speed = (speed - GRAVITY) * DRAG;
				length += forward;
				forward *= AIR_DRAG;
			}

			return length;
		}
	}

	/** Gets close enough for a jump. */
	private class ApproachGoal extends Goal {
		private static final double NEAR = 4.0;
		private static final int INTERVAL = 10;

		private int nextTime;

		ApproachGoal() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = getTarget();
			return target != null && target.isAlive();
		}

		@Override
		public void start() {
			this.nextTime = 0;
		}

		@Override
		public void stop() {
			getNavigation().stop();
		}

		@Override
		public void tick() {
			LivingEntity target = getTarget();

			if (target == null) {
				return;
			}

			getLookControl().setLookAt(target, 30.0F, 30.0F);

			if (!isInWater() && distanceToSqr(target) <= NEAR * NEAR && getSensing().hasLineOfSight(target)) {
				getNavigation().stop();
			} else if (Graze.this.tickCount >= this.nextTime) {
				this.nextTime = Graze.this.tickCount + INTERVAL;
				getNavigation().moveTo(target, 1.0);
			}
		}
	}
}
