package qualityoflife.gremlin;

import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/** A little piece of ore that walks around in caves and shines a bit. It harms nobody. */
public class Gremlin extends PathfinderMob {
	private static final EntityDataAccessor<Boolean> DEEPSLATE = SynchedEntityData.defineId(Gremlin.class, EntityDataSerializers.BOOLEAN);

	public final GremlinType ore;

	public Gremlin(EntityType<? extends Gremlin> type, Level level, GremlinType ore) {
		super(type, level);
		this.ore = ore;
		this.xpReward = ore.experience;
	}

	public static AttributeSupplier.Builder createAttributes(GremlinType ore) {
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, ore.health)
				.add(Attributes.MOVEMENT_SPEED, 0.22);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new PanicGoal(this, 1.6));
		this.goalSelector.addGoal(2, new WaterAvoidingRandomStrollGoal(this, 1.0));
		this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(4, new RandomLookAroundGoal(this));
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

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData group) {
		this.entityData.set(DEEPSLATE, this.ore.canBeDeepslate() && level.getBlockState(blockPosition().below()).is(BlockTags.DEEPSLATE_ORE_REPLACEABLES));
		return super.finalizeSpawn(level, difficulty, reason, group);
	}

	/** Where its light comes from: the place where it stands, or the one above if something like a plant is there. */
	public BlockPos glowPos() {
		BlockPos pos = BlockPos.containing(getX(), getY(0.5), getZ());
		return !GremlinGlowBlock.canShine(level().getBlockState(pos)) && GremlinGlowBlock.canShine(level().getBlockState(pos.above())) ? pos.above() : pos;
	}

	@Override
	public void aiStep() {
		super.aiStep();

		if (level() instanceof ServerLevel level && isAlive()) {
			GremlinGlowBlock.shine(level, glowPos());
		}
	}

	/** They are so light that sculk doesn't hear them. In ancient cities it would never be quiet, and the warden would hunt them. */
	@Override
	public boolean dampensVibrations() {
		return true;
	}

	/** Like bats, they are gone when nobody is around, unless someone keeps them. A lead is only tied again some time after loading. */
	@Override
	public boolean removeWhenFarAway(double distance) {
		return !mayBeLeashed();
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return this.ore.sounds.getHitSound();
	}

	@Override
	protected SoundEvent getDeathSound() {
		return this.ore.sounds.getBreakSound();
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("deepslate", isDeepslate());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(DEEPSLATE, input.getBooleanOr("deepslate", false));
	}
}
