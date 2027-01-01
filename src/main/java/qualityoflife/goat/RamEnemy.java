package qualityoflife.goat;

import java.util.Comparator;
import java.util.Map;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.RamTarget;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.goat.GoatAi;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Goes near, lowers its head, runs at the enemy and hits it as hard as wild goats do. Unlike theirs, its run follows an enemy that moves. */
final class RamEnemy extends Behavior<Goat> {
	private static final float DAMAGE = 6.0F;
	private static final float KID_DAMAGE = 3.0F;
	/** After this many ticks it can ram again. */
	private static final int COOLDOWN = 80;
	/** After a miss it doesn't wait as long. */
	private static final int COOLDOWN_AFTER_MISS = 20;
	/** From this close it starts its run. */
	private static final double RUN_UP = 8.0;
	/** Swimming is much slower. */
	private static final double RUN_UP_IN_WATER = 3.0;
	/** It starts over if the enemy gets further away than this before it runs. */
	private static final double TOO_FAR = 10.0;
	/** Closer than this it runs straight at the enemy instead of looking for a way. */
	private static final double STRAIGHT = 3.0;
	/** It runs about this far in a tick. An enemy this close is hit next. */
	private static final double REACH = 1.0;
	static final double REACH_UP = 0.3;
	/** Players see others this much later than they are there. It hits when they see its horns touch the enemy. */
	private static final int HIT_DELAY = 4;
	/** The enemy gets away if it is further away than this by then. */
	private static final double ESCAPED = 3.0;
	private static final double APPROACH_SPEED = 1.5;
	/** As fast as wild goats ram. */
	private static final double RAM_SPEED = 3.0;
	/** When it is faster than this, it slides on for a while. That is too far if the enemy went behind some lava. */
	private static final double SLIDING = 0.25;
	private static final int MOST_APPROACH_TICKS = 100;
	private static final int MOST_RUN_TICKS = 40;

	private enum Step {
		APPROACH, AIM, RUN, HIT, DONE
	}

	private Step step = Step.DONE;
	/** How long it has been doing this. */
	private int ticks;
	/** Where its run began. */
	private Vec3 start = Vec3.ZERO;
	/** Whom it hits in the end, which may be another enemy that was in the way. */
	private @Nullable LivingEntity victim;

	RamEnemy() {
		super(Map.of(MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT, MemoryModuleType.RAM_COOLDOWN_TICKS, MemoryStatus.VALUE_ABSENT));
	}

	@Override
	protected boolean canStillUse(ServerLevel level, Goat goat, long time) {
		LivingEntity enemy = goat.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
		return this.step != Step.DONE && enemy != null && goat.getBrain().isActive(Activity.RAM) && !goat.isPassenger()
				&& ChooseEnemy.mayRam(goat, TameGoats.owner(goat), enemy);
	}

	/** It has limits of its own for each step. */
	@Override
	protected boolean timedOut(long time) {
		return false;
	}

	@Override
	protected void start(ServerLevel level, Goat goat, long time) {
		goat.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		goat.getNavigation().stop();
		begin(Step.APPROACH);
	}

	private void begin(Step step) {
		this.step = step;
		this.ticks = 0;
	}

	@Override
	protected void tick(ServerLevel level, Goat goat, long time) {
		LivingEntity enemy = goat.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElseThrow();
		goat.getLookControl().setLookAt(enemy, 30.0F, goat.getMaxHeadXRot());

		switch (this.step) {
			case APPROACH -> approach(level, goat, enemy);
			case AIM -> aim(level, goat, enemy);
			case RUN -> run(level, goat, enemy);
			case HIT -> touch(level, goat);
			default -> {
			}
		}

		TameGoats.TRACE.put(goat, this.step + "/" + this.ticks + (this.victim == null ? "" : "/" + this.victim.getType().toShortString()));
		this.ticks++;
	}

	private void approach(ServerLevel level, Goat goat, LivingEntity enemy) {
		boolean swims = goat.isInWater();

		if ((goat.onGround() || swims) && goat.closerThan(enemy, swims || enemy.isInWater() ? RUN_UP_IN_WATER : RUN_UP)
				&& goat.getSensing().hasLineOfSight(enemy) && StraightWay.isSafe(goat, enemy)) {
			goat.getNavigation().stop();
			level.broadcastEntityEvent(goat, TameGoats.LOWER_HEAD);
			begin(Step.AIM);
		} else if (this.ticks > MOST_APPROACH_TICKS) {
			this.step = Step.DONE;
		} else if (this.ticks % 5 == 0) {
			goat.getNavigation().moveTo(enemy, swims ? RAM_SPEED : APPROACH_SPEED);
		}
	}

	private void aim(ServerLevel level, Goat goat, LivingEntity enemy) {
		if (!goat.closerThan(enemy, TOO_FAR)) {
			level.broadcastEntityEvent(goat, TameGoats.RAISE_HEAD);
			begin(Step.APPROACH);
		} else if (this.ticks >= GoatAi.RAM_PREPARE_TIME) {
			level.playSound(null, goat, sound(goat, SoundEvents.GOAT_PREPARE_RAM, SoundEvents.GOAT_SCREAMING_PREPARE_RAM), goat.getSoundSource(), 1.0F, goat.getVoicePitch());
			this.start = goat.position();
			begin(Step.RUN);
			run(level, goat, enemy);
		}
	}

	private void run(ServerLevel level, Goat goat, LivingEntity enemy) {
		LivingEntity owner = TameGoats.owner(goat);
		// Players should see such a fast run as it is.
		goat.needsSync = true;
		this.victim = level.getEntitiesOfClass(LivingEntity.class, goat.getBoundingBox().inflate(REACH, REACH_UP, REACH),
				entity -> entity == enemy || ChooseEnemy.isThreat(goat, owner, entity) && ChooseEnemy.mayRam(goat, owner, entity))
				.stream().filter(goat.getSensing()::hasLineOfSight).min(Comparator.comparingDouble(goat::distanceToSqr)).orElse(null);

		if (this.victim != null) {
			goat.getNavigation().stop();
			begin(Step.HIT);
			touch(level, goat);
		} else if (this.ticks > MOST_RUN_TICKS) {
			this.step = Step.DONE;
		} else if (!StraightWay.isSafe(goat, enemy)) {
			if (goat.getDeltaMovement().horizontalDistance() > SLIDING) {
				goat.setDeltaMovement(0.0, goat.getDeltaMovement().y, 0.0);
			}

			goat.getNavigation().moveTo(enemy, APPROACH_SPEED);
		} else if (goat.closerThan(enemy, STRAIGHT) && goat.getSensing().hasLineOfSight(enemy)) {
			goat.getNavigation().stop();
			goat.getMoveControl().setWantedPosition(enemy.getX(), enemy.getY(), enemy.getZ(), RAM_SPEED);
		} else if (this.ticks % 3 == 0) {
			goat.getNavigation().moveTo(enemy, RAM_SPEED);
		}
	}

	/** Goes on until its horns touch the enemy, and hits a moment later. */
	private void touch(ServerLevel level, Goat goat) {
		LivingEntity owner = TameGoats.owner(goat);
		Vec3 way = this.victim.position().subtract(goat.position()).horizontal();
		// Its horns are half its width in front of it.
		double gap = way.length() - goat.getBbWidth() - this.victim.getBbWidth() / 2.0;
		Vec3 step = this.ticks == 0 && gap > 0.0 && StraightWay.isSafe(goat, this.victim) ? way.normalize().scale(gap) : Vec3.ZERO;
		goat.setDeltaMovement(step.x, goat.getDeltaMovement().y, step.z);
		goat.needsSync = true;

		if (this.ticks >= HIT_DELAY) {
			if (goat.closerThan(this.victim, ESCAPED) && ChooseEnemy.mayRam(goat, owner, this.victim)) {
				hit(level, goat, this.victim, owner);
			}

			this.step = Step.DONE;
		}
	}

	private void hit(ServerLevel level, Goat goat, LivingEntity victim, @Nullable LivingEntity owner) {
		// Mobs that die of it drop experience and everything else, as if a wolf had killed them.
		victim.setLastHurtByPlayer(((OwnableEntity) goat).getOwnerReference().getUUID(), LivingEntity.PLAYER_HURT_EXPERIENCE_TIME);
		float damage = goat.isBaby() ? KID_DAMAGE : DAMAGE;
		DamageSource source = level.damageSources().noAggroMobAttack(goat);
		boolean blocks = victim.isBlocking();
		boolean blocked = !victim.hurtServer(level, source, damage) && blocks;
		double speed = Mth.clamp(goat.getAttributeValue(Attributes.MOVEMENT_SPEED) * RAM_SPEED * RamTarget.RAM_SPEED_FORCE_FACTOR, 0.2, 3.0);
		double force = goat.isBaby() ? GoatAi.BABY_RAM_KNOCKBACK_FORCE : GoatAi.ADULT_RAM_KNOCKBACK_FORCE;
		Vec3 push = push(victim, owner);
		// The game pushes away from where this points.
		victim.knockback((blocked ? 0.5 : 1.0) * speed * force, -push.x, -push.z, source, damage);
		level.playSound(null, goat, sound(goat, SoundEvents.GOAT_RAM_IMPACT, SoundEvents.GOAT_SCREAMING_RAM_IMPACT), goat.getSoundSource(), 1.0F, 1.0F);
		goat.getBrain().setMemory(MemoryModuleType.RAM_COOLDOWN_TICKS, COOLDOWN);
	}

	/** Along its run, but past its owner if they stand there. */
	private Vec3 push(LivingEntity victim, @Nullable LivingEntity owner) {
		Vec3 push = victim.position().subtract(this.start).horizontal().normalize();

		if (owner == null) {
			return push;
		}

		Vec3 toOwner = owner.position().subtract(victim.position()).horizontal().normalize();
		double towards = push.dot(toOwner);

		if (towards <= 0.0) {
			return push;
		}

		Vec3 past = push.subtract(toOwner.scale(towards));
		return past.lengthSqr() < 0.01 ? new Vec3(-toOwner.z, 0.0, toOwner.x) : past.normalize();
	}

	private static SoundEvent sound(Goat goat, SoundEvent normal, SoundEvent screaming) {
		return goat.isScreamingGoat() ? screaming : normal;
	}

	@Override
	protected void stop(ServerLevel level, Goat goat, long time) {
		level.broadcastEntityEvent(goat, TameGoats.RAISE_HEAD);
		goat.getNavigation().stop();
		TameGoats.TRACE.put(goat, "stopped at " + this.step + "/" + this.ticks);
		this.step = Step.DONE;
		this.victim = null;

		if (!goat.getBrain().hasMemoryValue(MemoryModuleType.RAM_COOLDOWN_TICKS)) {
			goat.getBrain().setMemory(MemoryModuleType.RAM_COOLDOWN_TICKS, COOLDOWN_AFTER_MISS);
		}
	}
}
