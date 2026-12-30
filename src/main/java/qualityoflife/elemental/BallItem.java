package qualityoflife.elemental;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** A ball that players throw: a graze ball or a wave ball. */
public class BallItem extends Item {
	private static final float SPEED = 1.5F;

	private final Projectile.ProjectileFactory<?> ball;
	private final SoundEvent sound;

	public BallItem(Projectile.ProjectileFactory<?> ball, SoundEvent sound, Properties properties) {
		super(properties);
		this.ball = ball;
		this.sound = sound;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), this.sound, SoundSource.PLAYERS,
				0.6F, 0.8F + 0.3F * level.getRandom().nextFloat());

		if (level instanceof ServerLevel serverLevel) {
			Projectile.spawnProjectileFromRotation(this.ball, serverLevel, stack, player, 0.0F, SPEED, 1.0F);
		}

		player.awardStat(Stats.ITEM_USED.get(this));
		stack.consume(1, player);
		return InteractionResult.SUCCESS;
	}
}
