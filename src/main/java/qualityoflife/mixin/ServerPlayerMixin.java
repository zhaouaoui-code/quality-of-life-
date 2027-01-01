package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.coffee.CoffeeRushEffect;
import qualityoflife.katana.Dash;
import qualityoflife.katana.Guard;
import qualityoflife.katana.TwoKatanas;
import qualityoflife.lightning.GroundSlam;
import qualityoflife.lightning.HammerBolt;
import qualityoflife.lightning.HammerLeap;
import qualityoflife.lightning.SlammingPlayer;
import qualityoflife.metallurgy.SeabedWalker;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin implements SlammingPlayer {
	@Unique
	private InteractionHand qualityOfLife$slamHand = InteractionHand.MAIN_HAND;
	/** In how many ticks the hammer hits the ground, or 0. */
	@Unique
	private int qualityOfLife$slamTicks;

	@Override
	public void qualityOfLife$startSlam(InteractionHand hand) {
		this.qualityOfLife$slamHand = hand;
		this.qualityOfLife$slamTicks = GroundSlam.WINDUP;
	}

	@Override
	public boolean qualityOfLife$isSlamming() {
		return this.qualityOfLife$slamTicks > 0;
	}

	@Override
	public void qualityOfLife$stopSlam() {
		this.qualityOfLife$slamTicks = 0;
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void qualityOfLife$slam(CallbackInfo info) {
		if (this.qualityOfLife$slamTicks > 0) {
			this.qualityOfLife$slamTicks--;

			if (!GroundSlam.continueSlam((ServerPlayer) (Object) this, this.qualityOfLife$slamHand, this.qualityOfLife$slamTicks)) {
				this.qualityOfLife$slamTicks = 0;
			}
		}

		HammerBolt.tick((ServerPlayer) (Object) this);
		HammerLeap.tick((ServerPlayer) (Object) this);
		TwoKatanas.tick((ServerPlayer) (Object) this);
		Guard.tick((ServerPlayer) (Object) this);
		Dash.tick((ServerPlayer) (Object) this);
	}

	@WrapWithCondition(method = {"checkMovementStatistics", "jumpFromGround"},
			at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;causeFoodExhaustion(F)V"))
	private boolean qualityOfLife$sprintForFree(ServerPlayer player, float exhaustion) {
		return !CoffeeRushEffect.sprintsForFree(player);
	}

	// Two messages can arrive within one tick, and then only the last would count.
	@Inject(method = "setLastClientInput", at = @At("HEAD"))
	private void qualityOfLife$noticeJump(Input input, CallbackInfo info) {
		if (input.jump()) {
			((SeabedWalker) this).qualityOfLife$noticeJump();
		}
	}
}
