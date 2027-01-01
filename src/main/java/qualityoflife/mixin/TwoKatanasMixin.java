package qualityoflife.mixin;

import java.util.List;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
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

	@WrapMethod(method = "causeExtraKnockback")
	private void qualityOfLife$pushSoftly(Entity target, float strength, Vec3 movement, DamageSource source, float damage, boolean blocked, Operation<Void> push) {
		TwoKatanas.pushOn((Player) (Object) this, target, source, strength, softer -> push.call(target, softer, movement, source, damage, blocked));
	}

	/** Nobody gets here who was hurt by the way, and wasn't the target of a hit. */
	@Inject(method = "itemAttackInteraction", at = @At("HEAD"))
	private void qualityOfLife$noticeHit(Entity target, ItemStack weapon, DamageSource source, boolean hurt, CallbackInfo info) {
		if (hurt) {
			TwoKatanas.onHit((Player) (Object) this);
		}
	}

	@WrapWithCondition(method = "itemAttackInteraction", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/ItemStack;postHurtEnemy(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)V"))
	private boolean qualityOfLife$wearOut(ItemStack weapon, LivingEntity target, LivingEntity attacker) {
		return TwoKatanas.wearsOut((Player) (Object) this);
	}

	@ModifyExpressionValue(method = "attack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isSweepAttack(ZZZ)Z"))
	private boolean qualityOfLife$sweep(boolean sweeps) {
		return TwoKatanas.sweeps((Player) (Object) this, sweeps);
	}

	@ModifyExpressionValue(method = "doSweepAttack", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
	private List<LivingEntity> qualityOfLife$spareFriends(List<LivingEntity> swept) {
		return swept.stream().filter(entity -> TwoKatanas.isSwept((Player) (Object) this, entity)).toList();
	}

	@WrapOperation(method = "doSweepAttack", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerLevel;sendParticles(Lnet/minecraft/core/particles/ParticleOptions;DDDIDDDD)I"))
	private int qualityOfLife$showSwing(ServerLevel level, ParticleOptions sweep, double x, double y, double z, int count, double xSpread, double ySpread, double zSpread, double speed,
			Operation<Integer> send) {
		return TwoKatanas.showSwing((Player) (Object) this) ? 1 : send.call(level, sweep, x, y, z, count, xSpread, ySpread, zSpread, speed);
	}

	@WrapWithCondition(method = {"attack", "attackVisualEffects"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;playServerSideSound(Lnet/minecraft/sounds/SoundEvent;)V"))
	private boolean qualityOfLife$soundLikeCut(Player player, SoundEvent sound) {
		return TwoKatanas.isHeard(player, sound);
	}
}
