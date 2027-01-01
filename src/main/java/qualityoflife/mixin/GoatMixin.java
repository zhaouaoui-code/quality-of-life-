package qualityoflife.mixin;

import java.util.Objects;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.goat.TameGoat;
import qualityoflife.goat.TameGoatAi;
import qualityoflife.goat.TameGoats;

/** Goats can have an owner, like wolves. Nothing here changes those that have none. */
@Mixin(Goat.class)
abstract class GoatMixin extends Animal implements OwnableEntity {
	/** What its brain was made for. A wild goat keeps the one from the game. */
	@Unique
	private @Nullable TameGoat qualityOfLife$brainFor;

	private GoatMixin(EntityType<? extends Animal> type, Level level) {
		super(type, level);
	}

	@Override
	public @Nullable EntityReference<LivingEntity> getOwnerReference() {
		TameGoat tame = getAttached(TameGoats.TAME);
		return tame == null ? null : tame.owner();
	}

	@Inject(method = "customServerAiStep", at = @At("HEAD"))
	private void qualityOfLife$changeBrain(ServerLevel level, CallbackInfo info) {
		TameGoat tame = getAttached(TameGoats.TAME);

		if (tame != null && !Objects.equals(tame, this.qualityOfLife$brainFor)) {
			Goat goat = (Goat) (Object) this;
			goat.getBrain().stopAll(level, goat);
			this.brain = TameGoatAi.makeBrain(goat);
			this.qualityOfLife$brainFor = tame;
		}
	}

	@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
	private void qualityOfLife$feedOrTellToStay(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> info) {
		InteractionResult result = TameGoats.interact((Goat) (Object) this, player, hand);

		if (result != null) {
			info.setReturnValue(result);
		}
	}

	@ModifyReturnValue(method = "getBreedOffspring(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/AgeableMob;)Lnet/minecraft/world/entity/animal/goat/Goat;",
			at = @At("RETURN"))
	private @Nullable Goat qualityOfLife$inheritOwner(@Nullable Goat kid, ServerLevel level, AgeableMob partner) {
		if (kid != null) {
			TameGoats.inherit(kid, (Goat) (Object) this, partner.getAttached(TameGoats.TAME));
		}

		return kid;
	}

	/** Otherwise a lead would make it turn back again and again on its way to an enemy. */
	@Override
	protected boolean shouldStayCloseToLeashHolder() {
		return super.shouldStayCloseToLeashHolder() && !(hasAttached(TameGoats.TAME) && getBrain().isActive(Activity.RAM));
	}

	/** Otherwise the boat of an enemy would pick it up before it hits. */
	@Override
	protected boolean canRide(Entity vehicle) {
		return super.canRide(vehicle) && !TameGoats.keepsOutOf((Goat) (Object) this, vehicle);
	}

	// The rest is the same as for other tame animals.

	@Override
	public void die(DamageSource source) {
		if (level() instanceof ServerLevel level && level.getGameRules().get(GameRules.SHOW_DEATH_MESSAGES) && getOwner() instanceof ServerPlayer owner) {
			Component message = getCombatTracker().getDeathMessage();
			owner.sendSystemMessage(message);
		}

		super.die(source);
	}

	@Override
	public @Nullable PlayerTeam getTeam() {
		PlayerTeam team = super.getTeam();
		LivingEntity owner = team == null ? getRootOwner() : null;
		return owner == null ? team : owner.getTeam();
	}

	@Override
	protected boolean considersEntityAsAlly(Entity entity) {
		LivingEntity owner = getRootOwner();
		return owner != null && (entity == owner || owner.isAlliedTo(entity)) || super.considersEntityAsAlly(entity);
	}
}
