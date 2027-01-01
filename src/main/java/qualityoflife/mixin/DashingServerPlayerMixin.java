package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.katana.Dash;

@Mixin(ServerPlayer.class)
abstract class DashingServerPlayerMixin {
	/** Except for commands and the void. */
	@ModifyReturnValue(method = "isInvulnerableTo", at = @At("RETURN"))
	private boolean qualityOfLife$rushThrough(boolean isInvulnerable, ServerLevel level, DamageSource source) {
		return isInvulnerable || Dash.isUntouchable((ServerPlayer) (Object) this) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
	}
}
