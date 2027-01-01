package qualityoflife.goat;

import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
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

	/** Asks for ways without changing where the goat is going. Its own one often answers with the way that it is on. */
	private final PathNavigation scout;
	/** Who had no way to them, and how old the goat was then. The others have their turn before them. */
	private final Map<LivingEntity, Integer> unreachable = new WeakHashMap<>();

	ChooseEnemy(Goat goat) {
		super(Map.of());
		this.scout = new GroundPathNavigation(goat, goat.level());
		this.scout.setCanFloat(goat.getNavigation().canFloat());
	}

	@Override
	protected boolean checkExtraStartConditions(ServerLevel level, Goat goat) {
		return (goat.tickCount + goat.getId()) % INTERVAL == 0 && !goat.getBrain().isActive(Activity.RAM) && (goat.onGround() || goat.isInWater());
	}

	@Override
	protected void start(ServerLevel level, Goat goat, long time) {
		Brain<?> brain = goat.getBrain();
		Optional<LivingEntity> enemy = choose(goat, TameGoats.owner(goat), brain);
		TameGoats.CHOICE.put(goat, "t" + goat.tickCount + " " + enemy.map(e -> e.getType().toShortString() + "@" + e.blockPosition().subtract(goat.blockPosition()).toShortString()).orElse("nobody")
				+ " unreachable " + this.unreachable.size());
		brain.setMemory(MemoryModuleType.ATTACK_TARGET, enemy);
		enemy.ifPresent(found -> brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(found, true)));
	}

	private Optional<LivingEntity> choose(Goat goat, @Nullable LivingEntity owner, Brain<?> brain) {
		if (goat.isPassenger()) {
			return Optional.empty();
		}

		Stream<LivingEntity> provoked = owner == null ? Stream.of(goat.getLastHurtByMob(), brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null))
				: Stream.of(owner.getLastHurtByMob(), lastVictim(owner), goat.getLastHurtByMob(), brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null));
		Stream<LivingEntity> monsters = brain.getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).stream()
				.flatMap(seen -> seen.find(entity -> isThreat(goat, owner, entity) && mayRam(goat, owner, entity)))
				.sorted(Comparator.comparingInt(entity -> this.unreachable.getOrDefault(entity, 0))).limit(MOST_WAYS);
		return Stream.concat(provoked.filter(entity -> entity != null && mayRam(goat, owner, entity)), monsters).filter(entity -> canReach(goat, entity)).findFirst();
	}

	private static @Nullable LivingEntity lastVictim(LivingEntity owner) {
		return owner.tickCount - owner.getLastHurtMobTimestamp() < MEMORY ? owner.getLastHurtMob() : null;
	}

	/** Whether it is worth ramming even if it did nothing yet. Somebody may keep those that sit in a boat or a minecart. */
	static boolean isThreat(Goat goat, @Nullable LivingEntity owner, LivingEntity entity) {
		return (goat.closerThan(entity, NEAR) || owner != null && owner.closerThan(entity, NEAR)) && Foes.isWorthSeeking(owner, entity, null)
				&& !(entity.getVehicle() instanceof VehicleEntity)
				&& !(entity instanceof Spider spider && spider.getTarget() == null && spider.getLightLevelDependentMagicValue() >= SPIDER_LIGHT);
	}

	/** Never friends and helpers, whatever they did. */
	static boolean mayRam(Goat goat, @Nullable LivingEntity owner, LivingEntity entity) {
		if (entity == goat || !entity.isAlive() || entity.level() != goat.level() || !goat.canAttack(entity) || !Foes.isFoe(owner, entity)
				|| entity instanceof AbstractVillager || entity instanceof ZombieVillager zombie && isBeingCured(zombie) || entity instanceof IronGolem
				|| owner != null && !owner.closerThan(entity, FAR)) {
			return false;
		}

		Entity holder = goat.getLeashHolder();

		if (holder != null && !holder.closerThan(entity, LEAD)) {
			return false;
		}

		if (entity instanceof Player) {
			return owner != null && owner.getLastHurtMob() == entity;
		}

		// Its owner may have hit a pet by mistake. The owner of the pet may not be there.
		if (entity instanceof OwnableEntity pet && pet.getOwnerReference() != null) {
			return (goat.getLastHurtByMob() == entity || owner != null && owner.getLastHurtByMob() == entity)
					&& !(pet.getOwner() instanceof Player other && owner instanceof Player player && !player.canHarmPlayer(other));
		}

		return true;
	}

	/** Weakness is the first step. */
	private static boolean isBeingCured(ZombieVillager zombie) {
		return zombie.isConverting() || zombie.hasEffect(MobEffects.WEAKNESS);
	}

	private boolean canReach(Goat goat, LivingEntity entity) {
		BlockPos pos = entity.blockPosition();
		// Goats swim on top of the water, and their horns also hit somebody who is a little deeper.
		Path path = this.scout.createPath(entity.level().getFluidState(pos.above()).is(FluidTags.WATER) ? pos.above() : pos, 1);

		// The way to somebody who flies leads to the ground below them.
		if (path != null && path.canReach() && entity.getY() < path.getEndNode().y + goat.getBbHeight() + RamEnemy.REACH_UP
				&& entity.getY() + entity.getBbHeight() > path.getEndNode().y) {
			this.unreachable.remove(entity);
			return true;
		}

		this.unreachable.put(entity, goat.tickCount);
		return false;
	}
}
