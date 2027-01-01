package qualityoflife.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** When someone last hit, and how hard they were last hit themselves. */
@Mixin(LivingEntity.class)
public interface LastHitAccessor {
	@Accessor("attackStrengthTicker")
	int qualityOfLife$getAttackStrengthTicker();

	@Accessor("attackStrengthTicker")
	void qualityOfLife$setAttackStrengthTicker(int ticks);

	@Accessor("lastHurt")
	float qualityOfLife$getLastHurt();

	@Accessor("lastHurt")
	void qualityOfLife$setLastHurt(float damage);
}
