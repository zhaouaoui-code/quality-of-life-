package qualityoflife.obsidian;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** A thrown shuriken. One in four shatters on impact, and the others stay where they land until someone picks them up. */
public class ObsidianShuriken extends AbstractArrow {
	/** An arrow from a fully drawn bow does 6, and a shuriken, which needs no bow and no drawing, one less: two and a half hearts. */
	public static final int DAMAGE = 5;
	/** One in this many shatters. */
	private static final int SHATTER_CHANCE = 4;
	/** Blocks per tick of an arrow from a fully drawn bow. */
	private static final double ARROW_SPEED = 3.0;
	/** Degrees per tick. */
	private static final float SPIN = 50.0F;

	private static final EntityDataAccessor<Boolean> GLEAMS = SynchedEntityData.defineId(ObsidianShuriken.class, EntityDataSerializers.BOOLEAN);

	/** Set once it has hit something, so one that drops off a mob or out of a wall hurts nobody. */
	private boolean spent;
	private boolean striking;
	private float spin;
	private float oldSpin;

	public ObsidianShuriken(EntityType<? extends ObsidianShuriken> type, Level level) {
		super(type, level);
	}

	/**
	 * Creates one that is about to be thrown.
	 *
	 * @param pouch where it comes from, whose enchantments it gets
	 */
	public ObsidianShuriken(Level level, LivingEntity owner, ItemStack stack, @Nullable ItemStack pouch) {
		super(Obsidian.THROWN_SHURIKEN, owner, level, stack.copyWithCount(1), pouch);
		takeGleamFrom(pouch);
	}

	private void takeGleamFrom(@Nullable ItemStack pouch) {
		this.entityData.set(GLEAMS, pouch != null && pouch.hasFoil());
	}

	/** Whether it shimmers, because it was thrown from an enchanted pouch. */
	public boolean gleams() {
		return this.entityData.get(GLEAMS);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		super.defineSynchedData(data);
		data.define(GLEAMS, false);
	}

	@Override
	public void tick() {
		super.tick();
		this.oldSpin = this.spin;

		if (!isStuck()) {
			this.spin += SPIN;
		}
	}

	/** Arrows vanish after a minute. */
	@Override
	protected void tickDespawn() {
	}

	/**
	 * They would pile up in places where nobody comes back to, so they are gone once nobody is near enough to keep the
	 * place loaded: it is saved a last time then, without them. Those around the players are still there after closing
	 * and opening the world.
	 */
	@Override
	public boolean save(ValueOutput output) {
		return level() instanceof ServerLevel level && (!level.getServer().isRunning() || level.getChunkSource().hasChunk(chunkPosition().x(), chunkPosition().z())) && super.save(output);
	}

	/** How far it has turned, in degrees. */
	public float getSpin(float partialTick) {
		return Mth.lerp(partialTick, this.oldSpin, this.spin);
	}

	public boolean isStuck() {
		return isInGround();
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (this.spent) {
			return;
		}

		// Arrows do more damage the faster they fly, rounded up. A shuriken always counts as fast as an arrow from a
		// fully drawn bow, so it does the same at every distance, and Power adds as much as it does to a bow.
		Vec3 movement = getDeltaMovement();
		setDeltaMovement(movement.normalize().scale(ARROW_SPEED));
		setBaseDamage((DAMAGE - 0.1) / ARROW_SPEED);
		LivingEntity living = hit.getEntity() instanceof LivingEntity target ? target : null;
		int arrows = living == null ? 0 : living.getArrowCount();
		// What pierces also goes through shields, so against the living it only starts after the blow.
		this.striking = living == null;
		super.onHitEntity(hit);
		this.striking = false;

		if (living != null) {
			// None stays stuck in them.
			living.setArrowCount(arrows);
		}

		// It drops at their feet.
		setDeltaMovement(movement.multiply(-0.02, -0.2, -0.02));
		impact();
	}

	@Override
	protected void doPostHurtEffects(LivingEntity target) {
		super.doPostHurtEffects(target);
		this.striking = true;
	}

	/** Arrows vanish into whoever they hit unless they pierce, and a shuriken should stay. */
	@Override
	public byte getPierceLevel() {
		return this.striking ? 1 : super.getPierceLevel();
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		impact();
	}

	/** Shatters or not, once per throw. */
	private void impact() {
		if (this.spent) {
			return;
		}

		this.spent = true;

		if (!isRemoved() && level() instanceof ServerLevel level && this.random.nextInt(SHATTER_CHANCE) == 0) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OBSIDIAN.defaultBlockState()), getX(), getY(0.5), getZ(), 24, 0.15, 0.15, 0.15, 0.1);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_BREAK, getSoundSource(), 0.8F, 1.2F + this.random.nextFloat() * 0.3F);
			discard();
		}
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return !this.spent && super.canHitEntity(entity);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("spent", this.spent);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.spent = input.getBooleanOr("spent", false);
		takeGleamFrom(getWeaponItem());
	}

	@Override
	protected SoundEvent getDefaultHitGroundSoundEvent() {
		return SoundEvents.TRIDENT_HIT_GROUND;
	}

	@Override
	protected ItemStack getDefaultPickupItem() {
		return new ItemStack(Obsidian.SHURIKEN);
	}
}
