package qualityoflife.mushroom;

import java.util.EnumSet;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The little creature a mushroom can turn into. Shy, but fond of beetroot. */
public class Mushling extends Animal {
	public final MushroomType mushroom;

	public Mushling(EntityType<? extends Mushling> type, Level level, MushroomType mushroom) {
		super(type, level);
		this.mushroom = mushroom;
	}

	/** The same health and speed as a chicken. */
	public static AttributeSupplier.Builder createAttributes() {
		return Animal.createAnimalAttributes()
				.add(Attributes.MAX_HEALTH, 4.0)
				.add(Attributes.MOVEMENT_SPEED, 0.25);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new PanicGoal(this, 1.4));
		this.goalSelector.addGoal(2, new BreedGoal(this, 1.0));
		this.goalSelector.addGoal(3, new TemptGoal(this, 1.0, Ingredient.of(Items.BEETROOT), false));
		this.goalSelector.addGoal(4, new FleePlayersGoal(this));
		this.goalSelector.addGoal(5, new FollowParentGoal(this, 1.1));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 1.0));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(Items.BEETROOT);
	}

	@Override
	public boolean canMate(Animal partner) {
		return super.canMate(partner) && partner.getType() == getType();
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		return Mushrooms.MUSHLINGS.get(this.mushroom).create(level, EntitySpawnReason.BREEDING);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.FUNGUS_HIT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.FUNGUS_BREAK;
	}

	private static boolean isOfferingFood(Player player) {
		return player.getMainHandItem().is(Items.BEETROOT) || player.getOffhandItem().is(Items.BEETROOT);
	}

	/** Runs from players, except ones offering beetroot. Unlike the vanilla goal, this works in creative and on peaceful too. */
	private static class FleePlayersGoal extends Goal {
		private static final double SCARE_DISTANCE = 8.0;
		private static final double FLEE_SPEED = 1.2;
		/** Whoever stops sooner than this is in a corner, and takes a rest before looking for a way again. That takes long in a full pen. */
		private static final int CORNERED_TICKS = 10;
		private static final int REST_TICKS = 20;

		private final Mushling mushling;
		private @Nullable Player threat;
		private @Nullable Path path;
		private int startedAt;
		private int restUntil;

		FleePlayersGoal(Mushling mushling) {
			this.mushling = mushling;
			setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (this.mushling.tickCount < this.restUntil) {
				return false;
			}

			this.threat = this.mushling.level().getNearestPlayer(this.mushling.getX(), this.mushling.getY(), this.mushling.getZ(),
					SCARE_DISTANCE, entity -> entity instanceof Player player && !player.isSpectator() && !isOfferingFood(player));

			if (this.threat == null) {
				return false;
			}

			Vec3 goal = DefaultRandomPos.getPosAway(this.mushling, 16, 7, this.threat.position());

			if (goal == null || this.threat.distanceToSqr(goal) < this.threat.distanceToSqr(this.mushling)) {
				return false;
			}

			this.path = this.mushling.getNavigation().createPath(goal.x, goal.y, goal.z, 0);
			return this.path != null;
		}

		@Override
		public boolean canContinueToUse() {
			return !this.mushling.getNavigation().isDone() && this.threat != null && !isOfferingFood(this.threat);
		}

		@Override
		public void start() {
			this.startedAt = this.mushling.tickCount;
			this.mushling.getNavigation().moveTo(this.path, FLEE_SPEED);
		}

		@Override
		public void stop() {
			if (this.mushling.tickCount - this.startedAt < CORNERED_TICKS) {
				this.restUntil = this.mushling.tickCount + REST_TICKS;
			}

			this.mushling.getNavigation().stop();
			this.threat = null;
		}
	}
}
