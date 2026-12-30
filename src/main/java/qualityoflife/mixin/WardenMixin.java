package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.warden.Warden;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.gremlin.Gremlin;

/** The warden leaves gremlins alone. It would hunt one after the other in its ancient city, and never leave. */
@Mixin(Warden.class)
abstract class WardenMixin {
	@ModifyReturnValue(method = "canTargetEntity", at = @At("RETURN"))
	private boolean qualityOfLife$leaveGremlinsAlone(boolean canTarget, @Nullable Entity entity) {
		return canTarget && !(entity instanceof Gremlin);
	}
}
