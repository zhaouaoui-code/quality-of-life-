package qualityoflife.lightning;

import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import qualityoflife.QualityOfLife;

/** Stuns whoever was struck by a charged weapon or frozen by an electrified floor: they can't walk, fly, swim or attack, only fall. */
public class ShockEffect extends MobEffect {
	private static final Identifier STANDSTILL = QualityOfLife.id("shocked");

	public ShockEffect() {
		super(MobEffectCategory.HARMFUL, 0x6FB8FF);
		addAttributeModifier(Attributes.MOVEMENT_SPEED, STANDSTILL, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}

	/**
	 * Works on clients too. The server only tells them about the effects of the player and of what they ride, but about
	 * the speed of everyone. Players hear about their effects first, before a blow could push them away.
	 */
	public static boolean isShocked(LivingEntity entity) {
		AttributeInstance speed = entity.getAttribute(Attributes.MOVEMENT_SPEED);
		return speed != null && speed.hasModifier(STANDSTILL) || entity.hasEffect(Lightning.SHOCKED);
	}

	/** Takes away all the speed they got since the last tick, be it from a blow, from water or from their own wings. */
	public static void hold(LivingEntity entity) {
		boolean falls = !entity.isNoGravity() && !entity.isInWater() && !entity.isInLava();
		entity.yya = 0.0F;
		entity.setDeltaMovement(0.0, falls ? Math.min(entity.getDeltaMovement().y, 0.0) : 0.0, 0.0);
	}
}
