package qualityoflife.dynamite;

import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;

public class DynamiteItem extends Item implements ProjectileItem {
	private static final float SPEED = 1.2F;
	/** As long as between two wind charges. */
	private static final int COOLDOWN = 10;

	final Filling filling;

	public DynamiteItem(Filling filling, Properties properties) {
		super(properties);
		this.filling = filling;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		// In adventure mode nobody may break blocks.
		if (!player.mayBuild()) {
			return InteractionResult.FAIL;
		}

		// Only the server knows whether explosives are switched off, so the client leaves the rest to it.
		if (!(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.SUCCESS;
		}

		if (!serverLevel.getGameRules().get(GameRules.TNT_EXPLODES)) {
			if (player instanceof ServerPlayer serverPlayer) {
				serverPlayer.sendOverlayMessage(Component.translatable("item.quality_of_life.dynamite.disabled"));
			}

			return InteractionResult.FAIL;
		}

		ItemStack stack = player.getItemInHand(hand);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS,
				0.5F, 0.4F / (level.getRandom().nextFloat() * 0.4F + 0.8F));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TNT_PRIMED, SoundSource.PLAYERS, 0.7F, 1.3F);
		Projectile.spawnProjectileFromRotation(ThrownDynamite::new, serverLevel, stack, player, 0.0F, SPEED, 1.0F);
		player.awardStat(Stats.ITEM_USED.get(this));
		player.getCooldowns().addCooldown(stack, COOLDOWN);
		stack.consume(1, player);
		return InteractionResult.SUCCESS;
	}

	@Override
	public Projectile asProjectile(Level level, Position position, ItemStack stack, Direction direction) {
		return new ThrownDynamite(level, position.x(), position.y(), position.z(), stack);
	}
}
