package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.goat.TameGoats;

/** Tame wolves spare all other tame animals, even if their owner hits one by mistake. */
@Mixin(Wolf.class)
abstract class WolfMixin {
	@ModifyReturnValue(method = "wantsToAttack", at = @At("RETURN"))
	private boolean qualityOfLife$spareTameGoats(boolean wants, LivingEntity target, LivingEntity owner) {
		return wants && !(target instanceof Goat goat && goat.hasAttached(TameGoats.TAME));
	}
}
