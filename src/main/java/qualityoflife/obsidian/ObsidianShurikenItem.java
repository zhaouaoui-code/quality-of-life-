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
import org.jspecify.annotations.Nullable;

public class ObsidianShurikenItem extends Item {
	/** Blocks per tick. That is about half as far as an arrow from a fully drawn bow, which starts with 3, because nobody has to draw it. */
	public static final float SPEED = 1.75F;
	/** Half as long again as it takes to draw a bow, because each hits a little harder than an arrow. */
	private static final int COOLDOWN = 30;

	public ObsidianShurikenItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		throwOne(level, player, stack, stack, null);
		stack.consume(1, player);
		return InteractionResult.SUCCESS;
	}

	/**
	 * Throws a shuriken with the item in the player's hand.
	 *
	 * @param pouch where it comes from, whose enchantments it gets
	 */
	static void throwOne(Level level, Player player, ItemStack held, ItemStack shuriken, @Nullable ItemStack pouch) {
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS,
				0.5F, 1.5F + level.getRandom().nextFloat() * 0.3F);

		if (level instanceof ServerLevel serverLevel) {
			ObsidianShuriken thrown = Projectile.spawnProjectileFromRotation((world, owner, stack) -> new ObsidianShuriken(world, owner, stack, pouch),
					serverLevel, shuriken, player, 0.0F, SPEED, 0.5F);

			if (player.hasInfiniteMaterials()) {
				thrown.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
			}
		}

		player.awardStat(Stats.ITEM_USED.get(held.getItem()));
		// Both share it, so changing between a pouch and loose shuriken can't throw any faster.
		player.getCooldowns().addCooldown(new ItemStack(Obsidian.SHURIKEN), COOLDOWN);
		player.getCooldowns().addCooldown(new ItemStack(Obsidian.SHURIKEN_POUCH), COOLDOWN);
	}
}
