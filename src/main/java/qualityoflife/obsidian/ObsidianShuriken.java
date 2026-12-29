package qualityoflife.obsidian;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;

/** A thrown shuriken. It sticks in blocks and can be picked up again, like an arrow. */
public class ObsidianShuriken extends AbstractArrow {
	/** An arrow from a fully drawn bow does 6, and a shuriken two more: four hearts. */
	public static final int DAMAGE = 8;
	/** Degrees per tick. */
	private static final float SPIN = 50.0F;

	private float spin;
	private float oldSpin;

	public ObsidianShuriken(EntityType<? extends ObsidianShuriken> type, Level level) {
		super(type, level);
	}

	public ObsidianShuriken(Level level, LivingEntity owner, ItemStack stack) {
		super(Obsidian.THROWN_SHURIKEN, owner, level, stack.copyWithCount(1), null);
	}

	@Override
	public void tick() {
		super.tick();
		this.oldSpin = this.spin;

		if (!isStuck()) {
			this.spin += SPIN;
		}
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
		// Arrows do more damage the faster they fly, rounded up. This makes it the same at every speed.
		setBaseDamage((DAMAGE - 0.5) / Math.max(getDeltaMovement().length(), 0.01));
		int arrows = hit.getEntity() instanceof LivingEntity living ? living.getArrowCount() : 0;
		super.onHitEntity(hit);

		// It breaks on whoever it hits, so no arrow stays stuck in them.
		if (hit.getEntity() instanceof LivingEntity living) {
			living.setArrowCount(arrows);
		}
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
