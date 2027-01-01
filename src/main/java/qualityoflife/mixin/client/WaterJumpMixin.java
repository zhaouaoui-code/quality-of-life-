package qualityoflife.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.client.katana.WaterJumper;

@Mixin(LocalPlayer.class)
abstract class WaterJumpMixin extends AbstractClientPlayer {
	/** Whether they are on their way up out of the water. */
	@Unique
	private boolean qualityOfLife$leavesWater;
	@Unique
	private boolean qualityOfLife$autoJumps;

	private WaterJumpMixin(ClientLevel level, GameProfile profile) {
		super(level, profile);
	}

	@Inject(method = "aiStep", at = @At("HEAD"))
	private void qualityOfLife$leaveWater(CallbackInfo info) {
		this.qualityOfLife$autoJumps = false;
		this.qualityOfLife$leavesWater &= super.isInWater() && getDeltaMovement().y > 0.0;
	}

	/** The game presses the key itself for those who walk against a step. */
	@Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/ClientInput;makeJump()V"))
	private void qualityOfLife$noticeAutoJump(CallbackInfo info) {
		this.qualityOfLife$autoJumps = true;
	}

	/** The game comes here when the key goes down in the air, unless that was the second time and made them fly in creative mode. */
	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;tryToStartFallFlying()Z"))
	private boolean qualityOfLife$jumpOffWater(LocalPlayer player, Operation<Boolean> tryToGlide) {
		if (!this.qualityOfLife$autoJumps && WaterJumper.tryToJump(player, getJumpPower())) {
			this.qualityOfLife$leavesWater = super.isInWater();
			return false;
		}

		return tryToGlide.call(player);
	}

	/** The water would slow down the jump, and end the sprint. */
	@Override
	public boolean isInWater() {
		return !this.qualityOfLife$leavesWater && super.isInWater();
	}
}
