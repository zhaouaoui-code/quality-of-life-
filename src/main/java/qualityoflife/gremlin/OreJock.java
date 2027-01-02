package qualityoflife.gremlin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The big brother of all gremlins of its world, made of all their ores. Unlike them it fights, a little better than the leaders of zombies. */
public class OreJock extends Monster implements Shining {
	/** The strongest leader of zombies has almost 100. */
	public static final double HEALTH = 120.0;
	/** Twice as much as a zombie. */
	public static final double DAMAGE = 6.0;
	/** How long it takes to lift both fists, smash them down and lower them. */
	public static final int SMASH_TICKS = 12;
	/** How long it only roars and drums on the floor when somebody disturbs it at home. */
	public static final int ROAR_TICKS = 24;

	/** Tells clients that it smashes. The same number as for iron golems. */
	private static final byte SMASH_EVENT = 4;
	private static final EntityDataAccessor<Boolean> DEEPSLATE = SynchedEntityData.defineId(OreJock.class, EntityDataSerializers.BOOLEAN);

	public final JockType kind;
	private int smashTicks;
	/** Whether it rests until somebody disturbs it, and how much longer it roars at whoever did. */
	private boolean isResting;
	private int roarTicks;
	private @Nullable LivingEntity disturber;

	public OreJock(EntityType<? extends OreJock> type, Level level, JockType kind) {
		super(type, level);
		this.kind = kind;
		this.xpReward = 20;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
				.add(Attributes.MAX_HEALTH, HEALTH)
				.add(Attributes.ATTACK_DAMAGE, DAMAGE)
				.add(Attributes.ATTACK_KNOCKBACK, 1.0)
				.add(Attributes.ARMOR, 4.0)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.6)
				.add(Attributes.MOVEMENT_SPEED, 0.24)
				.add(Attributes.STEP_HEIGHT, 1.0)
				.add(Attributes.FOLLOW_RANGE, 24.0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.0, false));
		this.goalSelector.addGoal(2, new WaterAvoidingRandomStrollGoal(this, 0.7));
		this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(4, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		super.defineSynchedData(data);
		data.define(DEEPSLATE, false);
	}

	/** Whether it came out of deepslate, and looks like it. */
	public boolean isDeepslate() {
		return this.entityData.get(DEEPSLATE);
	}

	/** For those who were always there, whatever they stand on. */
	public void setDeepslate(boolean isDeepslate) {
		this.entityData.set(DEEPSLATE, isDeepslate && this.kind.canBeDeepslate());
	}

	/** From now on it minds its own business, until it sees somebody whom it would fight. */
	public void rest() {
		this.isResting = true;
	}

	/** Whether it still does. While it roars it no longer does. */
	public boolean isResting() {
		return this.isResting && this.roarTicks == 0;
	}

	/** Whoever wakes it has about a second to get ready. */
	private void wakeUp(ServerLevel level, @Nullable LivingEntity by) {
		this.roarTicks = ROAR_TICKS;
		this.disturber = by;
		level.broadcastEntityEvent(this, SMASH_EVENT);
		playSound(SoundEvents.RAVAGER_ROAR, 1.5F, 0.8F);
	}

	@Override
	public void setTarget(@Nullable LivingEntity target) {
		if (!this.isResting || target == null) {
			super.setTarget(target);
		} else if (this.roarTicks == 0 && level() instanceof ServerLevel level) {
			wakeUp(level, target);
		}
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);

		if (this.roarTicks == 0) {
			return;
		}

		getNavigation().stop();

		if (this.disturber != null) {
			getLookControl().setLookAt(this.disturber, 30.0F, 30.0F);
		}

		if (--this.roarTicks == 0) {
			this.isResting = false;
			this.disturber = null;
		} else if (this.roarTicks % SMASH_TICKS == 0) {
			level.broadcastEntityEvent(this, SMASH_EVENT);
		}

		// Its fists come down in the middle of the movement.
		if (this.roarTicks % SMASH_TICKS == SMASH_TICKS / 2) {
			playSound(SoundEvents.IRON_GOLEM_ATTACK, 1.0F, 0.6F);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, getBlockStateOn()), getX(), getY() + 0.1, getZ(), 24, 0.7, 0.1, 0.7, 0.1);
		}
	}

	/** While it rests behind a wall, nothing that happens on the other side reaches it. */
	private boolean isOutOfReach(@Nullable Entity from, @Nullable Vec3 place) {
		if (!isResting() || from == null && place == null) {
			return false;
		}

		return !(from != null && from.level() == level() && isOpenTo(from.getEyePosition()) || place != null && isOpenTo(place));
	}

	/** Whether any part of it can be seen from there, if only a shoulder through a narrow hole. */
	private boolean isOpenTo(Vec3 place) {
		if (isFree(place, getEyePosition())) {
			return true;
		}

		AABB body = getBoundingBox().deflate(0.1);

		for (double up = 0.0; up <= 1.0; up += 0.25) {
			for (double x = 0.0; x <= 1.0; x += 0.5) {
				for (double z = 0.0; z <= 1.0; z += 0.5) {
					if (isFree(place, new Vec3(Mth.lerp(x, body.minX, body.maxX), Mth.lerp(up, body.minY, body.maxY), Mth.lerp(z, body.minZ, body.maxZ)))) {
						return true;
					}
				}
			}
		}

		return false;
	}

	private boolean isFree(Vec3 from, Vec3 to) {
		return level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (isOutOfReach(source.getEntity(), source.getSourcePosition())) {
			return false;
		}

		boolean isHurt = super.hurtServer(level, source, amount);

		if (isHurt && isResting() && isAlive()) {
			wakeUp(level, source.getEntity() instanceof LivingEntity attacker ? attacker : null);
		}

		return isHurt;
	}

	@Override
	public boolean addEffect(MobEffectInstance effect, @Nullable Entity from) {
		return !isOutOfReach(from, null) && super.addEffect(effect, from);
	}

	@Override
	public void knockback(double strength, double x, double z, @Nullable DamageSource source, float amount, boolean isExtra) {
		if (!isResting()) {
			super.knockback(strength, x, z, source, amount, isExtra);
		}
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData group) {
		this.entityData.set(DEEPSLATE, this.kind.canBeDeepslate() && level.getBlockState(blockPosition().below()).is(BlockTags.DEEPSLATE_ORE_REPLACEABLES));
		return super.finalizeSpawn(level, difficulty, reason, group);
	}

	@Override
	public BlockPos glowPos() {
		return Shining.glowPos(this);
	}

	@Override
	public void aiStep() {
		super.aiStep();

		if (this.smashTicks > 0) {
			this.smashTicks--;
		}

		if (level() instanceof ServerLevel level && isAlive()) {
			GremlinGlowBlock.shine(level, glowPos());
		}
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		level.broadcastEntityEvent(this, SMASH_EVENT);
		playSound(SoundEvents.IRON_GOLEM_ATTACK, 1.0F, 0.7F);
		return super.doHurtTarget(level, target);
	}

	@Override
	public void handleEntityEvent(byte event) {
		if (event == SMASH_EVENT) {
			this.smashTicks = SMASH_TICKS;
		} else {
			super.handleEntityEvent(event);
		}
	}

	/** For clients: how far it is with smashing its fists down, from 0 to 1. It is 1 if it does nothing like that. */
	public float getSmash(float partialTick) {
		return this.smashTicks == 0 ? 1.0F : Mth.clamp((SMASH_TICKS - this.smashTicks + partialTick) / SMASH_TICKS, 0.0F, 1.0F);
	}

	@Override
	public float getVoicePitch() {
		return 0.6F * super.getVoicePitch();
	}

	/** Like someone who moves heavy rocks around. */
	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return isResting() ? null : this.kind.sounds.getPlaceSound();
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return this.kind.sounds.getHitSound();
	}

	@Override
	protected SoundEvent getDeathSound() {
		return this.kind.sounds.getBreakSound();
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.IRON_GOLEM_STEP, isResting() ? 0.15F : 0.6F, 0.7F);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("deepslate", isDeepslate());
		output.putBoolean("resting", this.isResting);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(DEEPSLATE, input.getBooleanOr("deepslate", false));
		this.isResting = input.getBooleanOr("resting", false);
	}
}
