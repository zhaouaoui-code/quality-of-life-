package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Cave spiders don't poison anyone. Their bite hurts a little more instead. */
@Mixin(CaveSpider.class)
abstract class CaveSpiderMixin {
	/** In the game it is 2. */
	private static final double qualityOfLife$BITE = 3.0;

	@WrapOperation(method = "doHurtTarget", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z"))
	private boolean qualityOfLife$dontPoison(LivingEntity victim, MobEffectInstance poison, Entity spider, Operation<Boolean> addEffect) {
		return false;
	}

	@ModifyReturnValue(method = "createCaveSpider", at = @At("RETURN"))
	private static AttributeSupplier.Builder qualityOfLife$biteHarder(AttributeSupplier.Builder attributes) {
		return attributes.add(Attributes.ATTACK_DAMAGE, qualityOfLife$BITE);
	}
}
