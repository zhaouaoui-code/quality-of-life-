package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.katana.TwoKatanas;

@Mixin(Player.class)
abstract class TwoKatanasMixin extends LivingEntity {
	/** For how long the player had waited before the click that lands right now, or -1. */
	@Unique
	private int qualityOfLife$charge = -1;

	private TwoKatanasMixin(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	/** The attack itself starts the wait over. */
	@WrapMethod(method = "attack")
	private void qualityOfLife$rememberCharge(Entity target, Operation<Void> attack) {
		this.qualityOfLife$charge = this.attackStrengthTicker;

		try {
			attack.call(target);
		} finally {
			this.qualityOfLife$charge = -1;
		}
	}

	/** Spears get here too, but without a click, and nobody else who got hurt by the way does. */
	@Inject(method = "itemAttackInteraction", at = @At("HEAD"))
	private void qualityOfLife$hitTwice(Entity target, ItemStack weapon, DamageSource source, boolean hurt, CallbackInfo info) {
		if (hurt && this.qualityOfLife$charge >= 0 && (Object) this instanceof ServerPlayer player) {
			TwoKatanas.onHit(player, target, weapon, this.qualityOfLife$charge);
		}
	}
}
