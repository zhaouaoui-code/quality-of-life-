package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.katana.TwoKatanas;

@Mixin(Player.class)
abstract class TwoKatanasMixin {
	@WrapMethod(method = "attack")
	private void qualityOfLife$followPattern(Entity target, Operation<Void> attack) {
		if ((Object) this instanceof ServerPlayer player) {
			TwoKatanas.attack(player, target, () -> attack.call(target));
		} else {
			attack.call(target);
		}
	}

	/** Nobody gets here who was hurt by the way, and wasn't the target of a hit. */
	@Inject(method = "itemAttackInteraction", at = @At("HEAD"))
	private void qualityOfLife$noticeHit(Entity target, ItemStack weapon, DamageSource source, boolean hurt, CallbackInfo info) {
		if (hurt) {
			TwoKatanas.onHit((Player) (Object) this, target);
		}
	}

	@WrapWithCondition(method = "itemAttackInteraction", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/ItemStack;postHurtEnemy(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)V"))
	private boolean qualityOfLife$wearOutOnce(ItemStack weapon, LivingEntity target, LivingEntity attacker) {
		return !TwoKatanas.isInOneTwo((Player) (Object) this);
	}

	@WrapWithCondition(method = "attack", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;doSweepAttack(Lnet/minecraft/world/entity/Entity;FLnet/minecraft/world/damagesource/DamageSource;F)V"))
	private boolean qualityOfLife$dontSweep(Player player, Entity target, float damage, DamageSource source, float charge) {
		return !TwoKatanas.isInOneTwo(player);
	}

	@WrapWithCondition(method = {"attack", "attackVisualEffects"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;playServerSideSound(Lnet/minecraft/sounds/SoundEvent;)V"))
	private boolean qualityOfLife$soundOnce(Player player, SoundEvent sound) {
		return TwoKatanas.isHeard(player, sound);
	}

	@WrapWithCondition(method = {"attack", "stabAttack"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;causeFoodExhaustion(F)V"))
	private boolean qualityOfLife$getHungryOnce(Player player, float exhaustion) {
		return TwoKatanas.makesHungry(player);
	}
}
