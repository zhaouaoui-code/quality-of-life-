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

/** Something that players throw once: a graze ball, a wave ball or a shulker bullet. */
public class BallItem extends Item {
	private final Projectile.ProjectileFactory<?> ball;
	private final SoundEvent sound;
	/** In blocks per tick. */
	private final float speed;

	public BallItem(Projectile.ProjectileFactory<?> ball, SoundEvent sound, float speed, Properties properties) {
		super(properties);
		this.ball = ball;
		this.sound = sound;
		this.speed = speed;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), this.sound, SoundSource.PLAYERS,
				0.6F, 0.8F + 0.3F * level.getRandom().nextFloat());

		if (level instanceof ServerLevel serverLevel) {
			Projectile.spawnProjectileFromRotation(this.ball, serverLevel, stack, player, 0.0F, this.speed, 1.0F);
		}

		player.awardStat(Stats.ITEM_USED.get(this));
		stack.consume(1, player);
		return InteractionResult.SUCCESS;
	}
}
