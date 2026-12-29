package qualityoflife.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.metallurgy.Alloy;
import qualityoflife.metallurgy.SeabedWalker;

// Vanilla turns every sprint underwater into swimming. With sea armor, a sprint on the bottom stays a run.
@Mixin(Player.class)
abstract class PlayerMixin extends LivingEntity implements SeabedWalker {
	@Unique
	private boolean qualityOfLife$onSeabed;

	private PlayerMixin(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	@Shadow
	public abstract Abilities getAbilities();

	@Shadow
	public abstract boolean isLocalPlayer();

	@Shadow
	protected abstract boolean canPlayerFitWithinBlocksAndEntitiesWhen(Pose pose);

	@Inject(method = "updateSwimming", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$runOnSeabed(CallbackInfo info) {
		if (!Alloy.SEA.isActive(this)) {
			this.qualityOfLife$onSeabed = false;
			return;
		}

		// Other players' jumps are only known to the server, which also tells us whether they swim.
		if (level().isClientSide() && !isLocalPlayer()) {
			info.cancel();
			return;
		}

		if (!isInWater() || isPassenger() || getAbilities().flying) {
			this.qualityOfLife$onSeabed = false;
		} else if (onGround()) {
			// Keep swimming through gaps too low to stand in.
			this.qualityOfLife$onSeabed = canPlayerFitWithinBlocksAndEntitiesWhen(Pose.STANDING);
		} else if (qualityOfLife$isHoldingJump()) {
			this.qualityOfLife$onSeabed = false;
		}

		if (this.qualityOfLife$onSeabed) {
			setSwimming(false);
			info.cancel();
		}
	}

	@Unique
	private boolean qualityOfLife$isHoldingJump() {
		return (Object) this instanceof ServerPlayer player ? player.getLastClientInput().jump() : isJumping();
	}

	@Override
	public boolean qualityOfLife$isOnSeabed() {
		return this.qualityOfLife$onSeabed;
	}
}
