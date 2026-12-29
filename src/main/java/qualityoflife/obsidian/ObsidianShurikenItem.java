package qualityoflife.obsidian;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public class ObsidianShurikenItem extends Item {
	private static final float SPEED = 2.5F;
	/** Mobs can't be hurt again for half a second, so throwing any faster would waste shuriken. */
	private static final int COOLDOWN = 10;

	public ObsidianShurikenItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS,
				0.5F, 1.5F + level.getRandom().nextFloat() * 0.3F);

		if (level instanceof ServerLevel serverLevel) {
			ObsidianShuriken shuriken = Projectile.spawnProjectileFromRotation(ObsidianShuriken::new, serverLevel, stack, player, 0.0F, SPEED, 0.5F);

			if (player.hasInfiniteMaterials()) {
				shuriken.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
			}
		}

		player.awardStat(Stats.ITEM_USED.get(this));
		player.getCooldowns().addCooldown(stack, COOLDOWN);
		stack.consume(1, player);
		return InteractionResult.SUCCESS;
	}
}
