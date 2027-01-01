package qualityoflife.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import qualityoflife.katana.Guard;

@Mixin(Player.class)
abstract class BrokenGuardMixin {
	/** The game puts a shield away here if an axe hits it. */
	@Inject(method = "blockUsingItem", at = @At("TAIL"))
	private void qualityOfLife$breakOpen(ServerLevel level, LivingEntity attacker, DamageSource source, float damage, boolean isDirect, CallbackInfo info) {
		if (attacker.getSecondsToDisableBlocking() > 0.0F && (Object) this instanceof ServerPlayer player) {
			Guard.breakOpen(player);
		}
	}
}
