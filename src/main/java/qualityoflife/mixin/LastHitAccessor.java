package qualityoflife.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** When someone last hit, how hard they were last hit themselves, and how hard their weapon pushes. */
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

	@Invoker("getKnockback")
	float qualityOfLife$getKnockback(Entity target, DamageSource source);
}
