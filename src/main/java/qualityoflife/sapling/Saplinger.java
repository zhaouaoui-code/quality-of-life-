package qualityoflife.sapling;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/** A walking sapling. Feed it, and it plants a large version of its plant where it stands. */
public class Saplinger extends PathfinderMob {
	/** Five minutes between plants. */
	public static final int REST_TICKS = 5 * 60 * 20;

	private static final EntityDataAccessor<Boolean> RESTING = SynchedEntityData.defineId(Saplinger.class, EntityDataSerializers.BOOLEAN);

	public final SaplingerType sapling;
	private int restTicks;

	public Saplinger(EntityType<? extends Saplinger> type, Level level, SaplingerType sapling) {
		super(type, level);
		this.sapling = sapling;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 8.0)
				.add(Attributes.MOVEMENT_SPEED, 0.2)
				.add(Attributes.TEMPT_RANGE, 10.0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new PanicGoal(this, 1.5));
		this.goalSelector.addGoal(2, new TemptGoal(this, 1.1, stack -> this.sapling.likes(stack), false));
		this.goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, 1.0));
		this.goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 6.0F));
		this.goalSelector.addGoal(5, new RandomLookAroundGoal(this));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		super.defineSynchedData(data);
		data.define(RESTING, false);
	}

	/** Its leaves are small until it can plant again. */
	public boolean isResting() {
		return this.entityData.get(RESTING);
	}

	private void rest(int ticks) {
		this.restTicks = ticks;
		this.entityData.set(RESTING, ticks > 0);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);

		if (this.restTicks > 0 && --this.restTicks == 0) {
			rest(0);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY(0.7), getZ(), 10, 0.3, 0.3, 0.3, 0.0);
		}
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);

		if (!this.sapling.likes(stack) || !player.getAbilities().mayBuild) {
			return super.mobInteract(player, hand);
		}

		if (level() instanceof ServerLevel level && level.mayInteract(player, blockPosition())) {
			Component problem = plant(level);

			if (problem == null) {
				stack.consume(1, player);
			} else {
				player.sendOverlayMessage(problem);
				playSound(SoundEvents.AZALEA_LEAVES_HIT, 1.0F, 0.6F);
				level.sendParticles(ParticleTypes.SMOKE, getX(), getY(0.9), getZ(), 8, 0.2, 0.1, 0.2, 0.0);
			}
		}

		return InteractionResult.SUCCESS;
	}

	/** Plants where it stands and starts resting, or returns why it can't. */
	private @Nullable Component plant(ServerLevel level) {
		if (this.restTicks > 0) {
			int seconds = Mth.positiveCeilDiv(this.restTicks, 20);
			return message("resting", String.format("%d:%02d", seconds / 60, seconds % 60));
		}

		// Half a block up, because it sinks into ground such as farmland.
		BlockPos spot = BlockPos.containing(getX(), getY() + 0.5, getZ());

		if (!this.sapling.canGrowAt(level, spot)) {
			return message("ground." + this.sapling.groundName());
		}

		List<BlockPos> trunks = this.sapling.trunkSpots(level, spot);

		if (trunks.isEmpty()) {
			return message("needs_square");
		}

		// Prefer a place where nobody is standing.
		trunks.sort(Comparator.comparingInt(trunk -> countOthersIn(level, trunk)));

		for (BlockPos trunk : trunks) {
			List<GrowingPlant.Growth> plan = this.sapling.plan(level, trunk);

			if (plan != null) {
				stepAside(level, spot, plan);
				GrowingPlant.grow(level, trunk, plan);
				playSound(SoundEvents.BONE_MEAL_USE, 1.0F, 1.0F);
				rest(REST_TICKS);
				return null;
			}
		}

		return message("no_room");
	}

	private static Component message(String name, Object... arguments) {
		return Component.translatable("saplinger.quality_of_life." + name, arguments);
	}

	private int countOthersIn(ServerLevel level, BlockPos trunk) {
		AABB space = new AABB(trunk).expandTowards(this.sapling.trunkWidth - 1, 1.0, this.sapling.trunkWidth - 1).inflate(0.3, 0.0, 0.3);
		return level.getEntitiesOfClass(LivingEntity.class, space, entity -> entity != this && !entity.isSpectator()).size();
	}

	/** Hops out of the way of its own plant. If there is nowhere to go, the plant grows around it instead. */
	private void stepAside(ServerLevel level, BlockPos spot, List<GrowingPlant.Growth> plan) {
		Set<BlockPos> taken = new HashSet<>();
		plan.forEach(growth -> taken.add(growth.pos()));
		float start = getRandom().nextFloat() * Mth.TWO_PI;

		for (int distance = 2; distance <= 5; distance++) {
			for (int turn = 0; turn < 12; turn++) {
				float angle = start + turn * Mth.TWO_PI / 12.0F;
				BlockPos column = spot.offset(Math.round(Mth.cos(angle) * distance), 0, Math.round(Mth.sin(angle) * distance));

				for (int up = 1; up >= -2; up--) {
					BlockPos pos = column.above(up);

					AABB landing = getType().getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);

					if (level.getFluidState(pos).isEmpty()
							&& !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty()
							&& level.noCollision(this, landing)
							&& BlockPos.betweenClosedStream(landing.inflate(0.4, 0.0, 0.4)).noneMatch(taken::contains)) {
						getNavigation().stop();
						makePoofParticles();
						teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
						return;
					}
				}
			}
		}
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("rest_ticks", this.restTicks);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		rest(input.getIntOr("rest_ticks", 0));
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.AZALEA_LEAVES_HIT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.AZALEA_LEAVES_BREAK;
	}
}
