package qualityoflife.shroom;

import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.mushroom.Mushling;
import qualityoflife.mushroom.MushroomType;

/**
 * A mushling that the shroomlord calls. Unlike all others it goes after players. It belongs to him, withers after a while or when he
 * is gone, and leaves nothing behind.
 */
public class AngryMushling extends Mushling implements Enemy {
	/** In ticks: how long it takes to grow out of the ground, when it begins to wither, and how long that takes. */
	public static final int GROWTH_TICKS = 16;
	public static final int LIFETIME = 600;
	public static final int WITHER_TICKS = 20;
	/** Ticks without a sign of him until it gives up. When a world is opened, he may be there a little later than it is. */
	private static final int PATIENCE = 60;

	/** When it began to grow, in the time of the world. So its time also runs out while this part of the world is put away. */
	private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(AngryMushling.class, EntityDataSerializers.LONG);

	/** Who called it. Nobody if it comes from a command. */
	private @Nullable UUID lord;
	private int lonelyTicks;

	public AngryMushling(EntityType<? extends AngryMushling> type, Level level, MushroomType mushroom) {
		super(type, level, mushroom);
		this.entityData.set(START, level.getGameTime());
	}

	/** A bit faster than someone who walks, and slower than someone who runs. */
	public static AttributeSupplier.Builder createAttributes() {
		return Mushling.createAttributes()
				.add(Attributes.MAX_HEALTH, 8.0)
				.add(Attributes.ATTACK_DAMAGE, 2.0)
				.add(Attributes.MOVEMENT_SPEED, 0.32)
				.add(Attributes.FOLLOW_RANGE, 32.0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.0, true));
		this.goalSelector.addGoal(2, new WaterAvoidingRandomStrollGoal(this, 0.8));
		this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		super.defineSynchedData(data);
		data.define(START, 0L);
	}

	void setLord(Shroomlord lord) {
		this.lord = lord.getUUID();
	}

	/** How many ticks ago it began to grow. */
	public float getTime(float partialTick) {
		return level().getGameTime() - this.entityData.get(START) + partialTick;
	}

	/** It stands still while it grows and while it withers. */
	@Override
	protected boolean isImmobile() {
		return super.isImmobile() || getTime(0.0F) < GROWTH_TICKS || getTime(0.0F) >= LIFETIME;
	}

	@Override
	public void tick() {
		super.tick();

		if (level().isClientSide()) {
			shedParticles();
		}
	}

	private void shedParticles() {
		float time = getTime(0.0F);

		if (time < GROWTH_TICKS) {
			BlockParticleOption earth = new BlockParticleOption(ParticleTypes.BLOCK, getBlockStateOn());

			for (int i = 0; i < 4; i++) {
				level().addParticle(earth, getRandomX(0.8), getY() + 0.1, getRandomZ(0.8), 0.0, 0.2, 0.0);
			}
		} else if (time >= LIFETIME) {
			level().addParticle(new DustParticleOptions(this.mushroom.sporeColor, 1.0F), getRandomX(0.6), getRandomY(), getRandomZ(0.6), 0.0, 0.0, 0.0);
		}
	}

	/** It never stays longer than it should. The game asks every tick. */
	@Override
	public void checkDespawn() {
		if (!(level() instanceof ServerLevel level) || !isAlive()) {
			return;
		}

		if (getTime(0.0F) < LIFETIME && (level.getDifficulty() == Difficulty.PEACEFUL || isForsaken(level))) {
			this.entityData.set(START, level.getGameTime() - LIFETIME);
		}

		if (getTime(0.0F) >= LIFETIME + WITHER_TICKS) {
			level.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.2, getZ(), 8, 0.2, 0.1, 0.2, 0.03);
			playSound(SoundEvents.FUNGUS_BREAK, 0.6F, 0.7F);
			discard();
		}
	}

	/** Whether the shroomlord is dead or gone, or has called others meanwhile. */
	private boolean isForsaken(ServerLevel level) {
		if (this.lord == null) {
			return false;
		}

		if (level.getEntity(this.lord) instanceof Shroomlord caller) {
			this.lonelyTicks = 0;
			return !caller.isAlive() || !caller.hasCalled(this);
		}

		return ++this.lonelyTicks > PATIENCE;
	}

	/** Because there are several of them, each one only gives a small push. */
	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		Vec3 before = target.getDeltaMovement();
		boolean hurt = super.doHurtTarget(level, target);
		target.setDeltaMovement(before.lerp(target.getDeltaMovement(), 0.5));
		return hurt;
	}

	@Override
	public boolean shouldDropExperience() {
		return false;
	}

	@Override
	public boolean canBeLeashed() {
		return false;
	}

	/** It would be out of his reach on the other side. */
	@Override
	public boolean canUsePortal(boolean ignorePassenger) {
		return false;
	}

	@Override
	public SoundSource getSoundSource() {
		return SoundSource.HOSTILE;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putLong("start", this.entityData.get(START));
		output.storeNullable("lord", UUIDUtil.CODEC, this.lord);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(START, input.getLongOr("start", level().getGameTime()));
		this.lord = input.read("lord", UUIDUtil.CODEC).orElse(null);
	}
}
