package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.apple.SilverHunger;
import qualityoflife.coffee.Coffee;
import qualityoflife.lightning.HammerLeap;
import qualityoflife.lightning.ReturningHammers;
import qualityoflife.metallurgy.Alloy;
import qualityoflife.metallurgy.SeabedWalker;

// Vanilla turns every sprint underwater into swimming. With sea armor, a sprint on the bottom stays a run.
@Mixin(Player.class)
abstract class PlayerMixin extends LivingEntity implements SeabedWalker {
	@Unique
	private boolean qualityOfLife$onSeabed;
	/** How many more ticks the server remembers a tap on the jump key, of which it may only see the end. */
	@Unique
	private int qualityOfLife$jumpTicks;

	private PlayerMixin(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	@Shadow
	public abstract Abilities getAbilities();

	@Shadow
	public abstract boolean isLocalPlayer();

	@Shadow
	protected abstract boolean canPlayerFitWithinBlocksAndEntitiesWhen(Pose pose);

	@Inject(method = "dropEquipment", at = @At("TAIL"))
	private void qualityOfLife$keepHammerInMenu(ServerLevel level, CallbackInfo info) {
		if ((Object) this instanceof ServerPlayer player) {
			ReturningHammers.emptyMenu(player);
		}
	}

	/** The game asks this when someone hits the ground. */
	@Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$landOnSomebody(double distance, float multiplier, DamageSource source, CallbackInfoReturnable<Boolean> info) {
		if ((Object) this instanceof ServerPlayer player && HammerLeap.land(player, distance)) {
			info.setReturnValue(false);
		}
	}

	/** Whether they can sprint. */
	@ModifyReturnValue(method = "hasEnoughFoodToDoExhaustiveManoeuvres", at = @At("RETURN"))
	private boolean qualityOfLife$sprintWhileHungry(boolean enough) {
		return enough || hasEffect(Coffee.COFFEE_RUSH) || SilverHunger.left((Player) (Object) this) > 0;
	}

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
		} else if (!canPlayerFitWithinBlocksAndEntitiesWhen(Pose.STANDING) || qualityOfLife$isLowGapAhead()) {
			// Keep swimming through gaps too low to stand in, and into them.
			this.qualityOfLife$onSeabed = false;
		} else if (onGround() || qualityOfLife$touchesGround()) {
			this.qualityOfLife$onSeabed = true;
		} else if (qualityOfLife$isHoldingJump()) {
			this.qualityOfLife$onSeabed = false;
		}

		if (this.qualityOfLife$jumpTicks > 0) {
			this.qualityOfLife$jumpTicks--;
		}

		if (this.qualityOfLife$onSeabed) {
			setSwimming(false);
			info.cancel();
		}
	}

	@Unique
	private boolean qualityOfLife$isHoldingJump() {
		return (Object) this instanceof ServerPlayer player ? this.qualityOfLife$jumpTicks > 0 || player.getLastClientInput().jump() : isJumping();
	}

	/** Swimmers can glide along the bottom without the game noticing that they are on the ground. */
	@Unique
	private boolean qualityOfLife$touchesGround() {
		return !level().noCollision(this, getBoundingBox().move(0.0, -0.001, 0.0));
	}

	@Unique
	private boolean qualityOfLife$isLowGapAhead() {
		Vec3 ahead = position().add(Vec3.directionFromRotation(0.0F, getYRot()));
		return qualityOfLife$fitsAt(ahead, Pose.SWIMMING) && !qualityOfLife$fitsAt(ahead, Pose.STANDING);
	}

	@Unique
	private boolean qualityOfLife$fitsAt(Vec3 pos, Pose pose) {
		return level().noCollision(this, getDimensions(pose).makeBoundingBox(pos).deflate(1.0E-7));
	}

	@Override
	public boolean qualityOfLife$isOnSeabed() {
		return this.qualityOfLife$onSeabed;
	}

	@Override
	public void qualityOfLife$noticeJump() {
		this.qualityOfLife$jumpTicks = 2;
	}
}
