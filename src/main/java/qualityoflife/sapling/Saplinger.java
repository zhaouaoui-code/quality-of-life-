package qualityoflife.sapling;

import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Prediction;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** A walking sapling. Feed it, and it turns into a large plant of its kind. */
public class Saplinger extends PathfinderMob {
	public final SaplingerType sapling;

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

	/** Clicking a mob you hold on a lead lets go of it. With a treat in hand, it gets fed instead. */
	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		if (isAlive() && getLeashHolder() == player && this.sapling.likes(player.getItemInHand(hand)) && !player.isSecondaryUseActive()) {
			return mobInteract(player, hand);
		}

		return super.interact(player, hand, location);
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);

		if (!this.sapling.likes(stack) || !player.getAbilities().mayBuild) {
			return super.mobInteract(player, hand);
		}

		if (level() instanceof ServerLevel level && level.mayInteract(player, blockPosition())) {
			Component problem = turnIntoPlant(level, player);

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

	/** Its plant takes its place, or this returns why it can't. */
	private @Nullable Component turnIntoPlant(ServerLevel level, Player player) {
		// Half a block up, because it sinks into ground such as farmland.
		BlockPos spot = this.sapling.groundBelow(level, BlockPos.containing(getX(), getY() + 0.5, getZ()));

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
				disappear(level, player);
				GrowingPlant.grow(level, trunk, plan);
				return null;
			}
		}

		return message("no_room");
	}

	/** Its lead goes to whoever fed it, because it would end up inside the trunk. */
	private void disappear(ServerLevel level, Player player) {
		if (isLeashed()) {
			removeLeash();

			if (!player.hasInfiniteMaterials()) {
				player.getInventory().placeItemBackInInventory(new ItemStack(Items.LEAD), Prediction.SERVER_ONLY);
			}
		}

		level.sendParticles(ParticleTypes.POOF, getX(), getY(0.5), getZ(), 12, 0.25, 0.4, 0.25, 0.02);
		level.playSound(null, blockPosition(), SoundEvents.BONE_MEAL_USE, getSoundSource(), 1.0F, 1.0F);
		stopRiding();
		discard();
	}

	private static Component message(String name) {
		return Component.translatable("saplinger.quality_of_life." + name);
	}

	private int countOthersIn(ServerLevel level, BlockPos trunk) {
		AABB space = new AABB(trunk).expandTowards(this.sapling.trunkWidth - 1, 1.0, this.sapling.trunkWidth - 1).inflate(0.3, 0.0, 0.3);
		return level.getEntitiesOfClass(LivingEntity.class, space, entity -> entity != this && !entity.isSpectator()).size();
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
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
