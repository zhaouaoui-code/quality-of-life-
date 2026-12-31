package qualityoflife.dynamite;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Bursts where it lands, and lets its gas out. It hurts nobody and breaks nothing. */
public class ThrownGasBomb extends ThrowableItemProjectile {
	private static final double WEIGHT = 0.05;
	/** From the block it hit, so that it is on the right side of it. */
	private static final double DISTANCE = 0.1;

	public ThrownGasBomb(EntityType<? extends ThrownGasBomb> type, Level level) {
		super(type, level);
	}

	public ThrownGasBomb(Level level, LivingEntity owner, ItemStack stack) {
		super(Dynamite.THROWN_GAS_BOMB, owner, level, stack);
	}

	public ThrownGasBomb(Level level, double x, double y, double z, ItemStack stack) {
		super(Dynamite.THROWN_GAS_BOMB, x, y, z, level, stack);
	}

	@Override
	protected Item getDefaultItem() {
		return Dynamite.SMOKE_BOMB;
	}

	@Override
	protected double getDefaultGravity() {
		return WEIGHT;
	}

	@Override
	public void tick() {
		super.tick();

		// Not right in front of the eyes of whoever threw it.
		if (level().isClientSide() && !isRemoved() && this.tickCount > 2) {
			level().addParticle(ParticleTypes.SMOKE, this.xo, this.yo + getBbHeight(), this.zo, 0.0, 0.02, 0.0);
		}
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);

		if (level() instanceof ServerLevel level && !isRemoved()) {
			Vec3 spot = hit instanceof BlockHitResult block ? hit.getLocation().relative(block.getDirection(), DISTANCE) : hit.getLocation();
			Gas gas = getItem().getItem() instanceof GasBombItem bomb ? bomb.gas : Gas.SMOKE;
			gas.spill(level, spot, Filling.Amount.BOMB, getOwner());
			discard();
		}
	}
}
