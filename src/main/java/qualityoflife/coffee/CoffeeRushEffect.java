package qualityoflife.coffee;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.player.Player;

/** Whoever drank coffee can sprint for as long as they like, even with an empty stomach. */
public class CoffeeRushEffect extends MobEffect {
	public CoffeeRushEffect() {
		super(MobEffectCategory.BENEFICIAL, 0x7B4A26);
	}

	/** Whether moving makes them hungry at the moment. Everything else still does. */
	public static boolean sprintsForFree(Player player) {
		return (player.isSprinting() || player.isSwimming()) && player.hasEffect(Coffee.COFFEE_RUSH);
	}
}
