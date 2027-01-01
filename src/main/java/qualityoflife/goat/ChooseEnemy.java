package qualityoflife.goat;

import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.pathfinder.Path;
import org.jspecify.annotations.Nullable;

import qualityoflife.Foes;

/** Looks for someone to ram: whoever attacks its owner, whom its owner attacks, whoever attacks the goat itself, and monsters nearby. */
final class ChooseEnemy extends Behavior<Goat> {
	private static final int INTERVAL = 10;
	/** How near monsters have to come to the goat or its owner. */
	private static final double NEAR = 10.0;
	/** It doesn't go further away from its owner than this. */
	private static final double FAR = 16.0;
	/** A lead tears when they are much further apart. */
	private static final double LEAD = 6.0;
	/** It doesn't think about more monsters than this at once. Finding a way takes the game a while. */
	private static final int MOST_WAYS = 3;
	/** For so many ticks it remembers whom its owner hit. The game remembers for the same time who hit them. */
	private static final int MEMORY = 100;
	/** Spiders are peaceful when it is brighter than this. */
	private static final float SPIDER_LIGHT = 0.5F;

	ChooseEnemy() {
		super(Map.of());
	}

	@Override
	protected boolean checkExtraStartConditions(ServerLevel level, Goat goat) {
		return (goat.tickCount + goat.getId()) % INTERVAL == 0 && !goat.getBrain().isActive(Activity.RAM) && (goat.onGround() || goat.isInWater());
	}

	@Override
	protected void start(ServerLevel level, Goat goat, long time) {
		Brain<?> brain = goat.getBrain();
		Optional<LivingEntity> enemy = choose(goat, ((OwnableEntity) goat).getOwner(), brain);
		brain.setMemory(MemoryModuleType.ATTACK_TARGET, enemy);
		enemy.ifPresent(found -> brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(found, true)));
	}

	private static Optional<LivingEntity> choose(Goat goat, @Nullable LivingEntity owner, Brain<?> brain) {
		if (goat.isPassenger()) {
			return Optional.empty();
		}

		Stream<LivingEntity> provoked = owner == null ? Stream.of(goat.getLastHurtByMob(), brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null))
				: Stream.of(owner.getLastHurtByMob(), lastVictim(owner), goat.getLastHurtByMob(), brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null));
		Stream<LivingEntity> monsters = brain.getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).stream()
				.flatMap(seen -> seen.find(entity -> isThreat(goat, owner, entity) && mayRam(goat, owner, entity))).limit(MOST_WAYS);
		return Stream.concat(provoked.filter(entity -> entity != null && mayRam(goat, owner, entity)), monsters).filter(entity -> canReach(goat, entity)).findFirst();
	}

	private static @Nullable LivingEntity lastVictim(LivingEntity owner) {
		return owner.tickCount - owner.getLastHurtMobTimestamp() < MEMORY ? owner.getLastHurtMob() : null;
	}

	/** Whether it is worth ramming even if it did nothing yet. */
	static boolean isThreat(Goat goat, @Nullable LivingEntity owner, LivingEntity entity) {
		return (goat.closerThan(entity, NEAR) || owner != null && owner.closerThan(entity, NEAR)) && Foes.isWorthSeeking(owner, entity, null)
				&& !(entity instanceof Spider spider && spider.getTarget() == null && spider.getLightLevelDependentMagicValue() >= SPIDER_LIGHT);
	}

	/** Never friends and helpers, whatever they did. */
	static boolean mayRam(Goat goat, @Nullable LivingEntity owner, LivingEntity entity) {
		if (entity == goat || !entity.isAlive() || entity.level() != goat.level() || !goat.canAttack(entity) || !Foes.isFoe(owner, entity)
				|| entity instanceof AbstractVillager || entity instanceof IronGolem || owner != null && !owner.closerThan(entity, FAR)) {
			return false;
		}

		Entity holder = goat.getLeashHolder();

		if (holder != null && !holder.closerThan(entity, LEAD)) {
			return false;
		}

		if (entity instanceof Player) {
			return owner != null && owner.getLastHurtMob() == entity;
		}

		return !(entity instanceof OwnableEntity pet && pet.getOwner() instanceof Player other && owner instanceof Player player && !player.canHarmPlayer(other));
	}

	private static boolean canReach(Goat goat, LivingEntity entity) {
		Path path = goat.getNavigation().createPath(entity, 1);
		return path != null && path.canReach();
	}
}
