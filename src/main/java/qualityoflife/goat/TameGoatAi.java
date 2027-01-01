package qualityoflife.goat;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Pair;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.ActivityData;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.AnimalMakeLove;
import net.minecraft.world.entity.ai.behavior.AnimalPanic;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.CountDownCooldownTicks;
import net.minecraft.world.entity.ai.behavior.DoNothing;
import net.minecraft.world.entity.ai.behavior.FollowTemptation;
import net.minecraft.world.entity.ai.behavior.LookAtTargetSink;
import net.minecraft.world.entity.ai.behavior.MoveToTargetSink;
import net.minecraft.world.entity.ai.behavior.RandomStroll;
import net.minecraft.world.entity.ai.behavior.RunOne;
import net.minecraft.world.entity.ai.behavior.SetEntityLookTargetSometimes;
import net.minecraft.world.entity.ai.behavior.SetWalkTargetFromLookTarget;
import net.minecraft.world.entity.ai.behavior.Swim;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.sensing.SensorType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.schedule.Activity;

/**
 * What goes on in the head of a tame goat. It has the brain of a wild one with a few differences: it follows its owner, rams only
 * enemies, doesn't run away from them, and no longer leaps about at random. One that was told to stay doesn't walk about.
 */
public final class TameGoatAi {
	/** As fast as in the game. */
	private static final float STROLLING = 1.0F;
	private static final float TEMPTED = 1.25F;
	private static final float PANICKING = 2.0F;

	private static final Brain.Provider<Goat> BRAIN = Brain.provider(
			List.of(MemoryModuleType.ATTACK_TARGET, MemoryModuleType.RAM_COOLDOWN_TICKS, MemoryModuleType.WALK_TARGET, MemoryModuleType.LOOK_TARGET,
					MemoryModuleType.BREED_TARGET, MemoryModuleType.TEMPTING_PLAYER, MemoryModuleType.IS_PANICKING),
			List.of(SensorType.NEAREST_LIVING_ENTITIES, SensorType.NEAREST_PLAYERS, SensorType.HURT_BY, SensorType.FOOD_TEMPTATIONS),
			TameGoatAi::activities);

	private TameGoatAi() {
	}

	/** A new brain for a goat that was just tamed or loaded, or that was told something else. */
	public static Brain<Goat> makeBrain(Goat goat) {
		Brain<Goat> brain = BRAIN.makeBrain(goat, Brain.Packed.EMPTY);
		brain.setCoreActivities(Set.of(Activity.CORE));
		brain.setDefaultActivity(Activity.IDLE);
		brain.useDefaultActivity();
		// Or it would take a while to notice who is there.
		brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES, goat.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES));
		return brain;
	}

	private static List<ActivityData<Goat>> activities(Goat goat) {
		TameGoat tame = goat.getAttached(TameGoats.TAME);

		if (tame == null || tame.stays()) {
			return List.of(ActivityData.create(Activity.CORE, 0, core()), ActivityData.create(Activity.IDLE, 0, ImmutableList.of(lookAround(), new MakeLove())));
		}

		return List.of(
				ActivityData.create(Activity.CORE, 0, ImmutableList.<BehaviorControl<? super Goat>>builder().addAll(core()).add(new ChooseEnemy(goat)).build()),
				// The game puts ramming first, as for wild goats.
				ActivityData.create(Activity.RAM, 0, ImmutableList.of(new RamEnemy()), Set.of(
						Pair.of(MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT),
						Pair.of(MemoryModuleType.RAM_COOLDOWN_TICKS, MemoryStatus.VALUE_ABSENT),
						Pair.of(MemoryModuleType.IS_PANICKING, MemoryStatus.VALUE_ABSENT))),
				ActivityData.create(Activity.IDLE, ImmutableList.of(
						Pair.of(0, new FollowOwner()),
						Pair.of(0, lookAround()),
						Pair.of(1, new MakeLove()),
						Pair.of(2, new Tempted()),
						Pair.of(3, stroll()))));
	}

	private static ImmutableList<BehaviorControl<? super Goat>> core() {
		return ImmutableList.of(
				new Swim<>(0.8F),
				new AnimalPanic<>(PANICKING, goat -> DamageTypeTags.PANIC_ENVIRONMENTAL_CAUSES),
				new LookAtTargetSink(45, 90),
				new MoveToTargetSink(),
				forgetLove(),
				new CountDownCooldownTicks(MemoryModuleType.TEMPTATION_COOLDOWN_TICKS),
				new CountDownCooldownTicks(MemoryModuleType.RAM_COOLDOWN_TICKS));
	}

	/**
	 * When love comes to nothing, because they can't get together or one of them dies, the game never lets the one who was asked forget
	 * the other. Wild goats don't mind, but this one would not follow its owner any more.
	 */
	private static BehaviorControl<Goat> forgetLove() {
		return BehaviorBuilder.create(instance -> instance.group(instance.present(MemoryModuleType.BREED_TARGET)).apply(instance, partner -> (level, goat, time) -> {
			if (instance.get(partner) instanceof Animal other && other.isAlive() && goat.canMate(other)) {
				return false;
			}

			partner.erase();
			return true;
		}));
	}

	private static BehaviorControl<? super Goat> lookAround() {
		return SetEntityLookTargetSometimes.create(EntityTypes.PLAYER, 6.0F, UniformInt.of(30, 60));
	}

	/** Not while there is an enemy. It waits for the next run then. */
	private static BehaviorControl<? super Goat> stroll() {
		return new RunOne<>(Map.of(MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_ABSENT, MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_ABSENT), ImmutableList.of(
				Pair.of(RandomStroll.stroll(STROLLING), 2),
				Pair.of(SetWalkTargetFromLookTarget.create(STROLLING, 3), 2),
				Pair.of(new DoNothing(30, 60), 1)));
	}

	/** Ramming an enemy can't wait, unlike this. */
	private static class MakeLove extends AnimalMakeLove {
		MakeLove() {
			super(EntityTypes.GOAT);
		}

		@Override
		protected boolean canStillUse(ServerLevel level, Animal goat, long time) {
			return goat.getBrain().isActive(Activity.IDLE) && super.canStillUse(level, goat, time);
		}
	}

	/** Nor can it wait until somebody puts the wheat away. */
	private static class Tempted extends FollowTemptation {
		Tempted() {
			super(player -> TEMPTED);
		}

		@Override
		protected boolean canStillUse(ServerLevel level, PathfinderMob goat, long time) {
			return goat.getBrain().isActive(Activity.IDLE) && super.canStillUse(level, goat, time);
		}
	}
}
