package qualityoflife.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.client.katana.DashPose;
import qualityoflife.client.lightning.BoltAim;
import qualityoflife.lightning.ShockEffect;

// The slower a player is, the more vanilla zooms in. At a standstill they would only see half as much.
@Mixin(AbstractClientPlayer.class)
abstract class AbstractClientPlayerMixin {
	@WrapOperation(method = "getFieldOfViewModifier", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/AbstractClientPlayer;getAttributeValue(Lnet/minecraft/core/Holder;)D"))
	private double qualityOfLife$keepView(AbstractClientPlayer player, Holder<Attribute> speed, Operation<Double> getAttributeValue) {
		return ShockEffect.isShocked(player) ? player.getAbilities().getWalkingSpeed() : getAttributeValue.call(player, speed);
	}

	@ModifyReturnValue(method = "getFieldOfViewModifier", at = @At("RETURN"))
	private float qualityOfLife$aimBolt(float view, boolean firstPerson, float strength) {
		return firstPerson ? BoltAim.zoom((AbstractClientPlayer) (Object) this, view, strength) : view;
	}

	@ModifyReturnValue(method = "getFieldOfViewModifier", at = @At("RETURN"))
	private float qualityOfLife$dash(float view, boolean firstPerson, float strength) {
		return DashPose.widen((AbstractClientPlayer) (Object) this, view, strength);
	}
}
