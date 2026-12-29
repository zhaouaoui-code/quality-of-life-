package qualityoflife.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import qualityoflife.metallurgy.SeabedWalker;

// Vanilla stops sprinting in shallow water, so a run would end just before reaching the shore.
@Mixin(Entity.class)
abstract class EntityMixin {
	@ModifyReturnValue(method = "isInShallowWater", at = @At("RETURN"))
	private boolean qualityOfLife$runInShallowWater(boolean shallow) {
		return shallow && !(this instanceof SeabedWalker walker && walker.qualityOfLife$isOnSeabed());
	}
}
