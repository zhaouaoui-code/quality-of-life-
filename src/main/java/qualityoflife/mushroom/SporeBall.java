package qualityoflife.mushroom;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public class SporeBall extends ThrowableItemProjectile {
	public SporeBall(EntityType<? extends SporeBall> type, Level level) {
		super(type, level);
	}

	public SporeBall(Level level, LivingEntity owner, ItemStack stack) {
		super(Mushrooms.SPORE_BALL, owner, level, stack);
	}

	@Override
	protected Item getDefaultItem() {
		return Mushrooms.SPORE_BALLS.get(MushroomType.BROWN);
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);

		if (level() instanceof ServerLevel level && !isRemoved()) {
			if (getItem().getItem() instanceof SporeBallItem item) {
				BlockPos pos = hit instanceof BlockHitResult block
						? block.getBlockPos().relative(block.getDirection())
						: BlockPos.containing(hit.getLocation());
				SporeEffects.burst(item.mushroom, level, hit.getLocation(), pos, getOwner());
			}

			discard();
		}
	}
}
