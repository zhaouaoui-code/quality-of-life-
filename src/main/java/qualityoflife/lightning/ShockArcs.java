package qualityoflife.lightning;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/** Lightning that crawls over someone who was struck by a charged weapon or frozen by an electrified floor. It only is something to look at. */
public class ShockArcs extends Entity {
	private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(ShockArcs.class, EntityDataSerializers.INT);

	private int ticksLeft;
	/** Only known on the server. Whoever comes back from death has the same id, but wasn't struck. */
	private @Nullable Entity struck;

	public ShockArcs(EntityType<? extends ShockArcs> type, Level level) {
		super(type, level);
	}

	/** Lets lightning crackle over someone for this long. If it already does, it goes on for longer. */
	public static void show(ServerLevel level, Entity target, int ticks) {
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.getX(), target.getY(0.5), target.getZ(), 10,
				target.getBbWidth() / 2, target.getBbHeight() / 4, target.getBbWidth() / 2, 0.2);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS,
				0.4F, 1.6F + level.getRandom().nextFloat() * 0.3F);

		for (ShockArcs other : level.getEntitiesOfClass(ShockArcs.class, target.getBoundingBox().inflate(2.0))) {
			if (other.struck == target) {
				other.ticksLeft = Math.max(other.ticksLeft, ticks);
				return;
			}
		}

		ShockArcs arcs = new ShockArcs(Lightning.SHOCK_ARCS, level);
		arcs.entityData.set(TARGET, target.getId());
		arcs.struck = target;
		arcs.ticksLeft = ticks;
		arcs.snapTo(target.position());
		level.addFreshEntity(arcs);
	}

	/** Who it crawls over, or null if they are gone or too far away for this client to know them. */
	public @Nullable Entity getTarget() {
		return level().getEntity(this.entityData.get(TARGET));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		data.define(TARGET, 0);
	}

	@Override
	public void tick() {
		Entity target = getTarget();

		if (target != null) {
			setPos(target.position());
		}

		if (!level().isClientSide() && (target == null || target != this.struck || target.isRemoved() || --this.ticksLeft <= 0)) {
			discard();
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public PushReaction getPistonPushReaction() {
		return PushReaction.IGNORE_ENTITY;
	}

	@Override
	public boolean isIgnoringBlockTriggers() {
		return true;
	}

	/** It never lives long enough to be worth saving. */
	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}
}
