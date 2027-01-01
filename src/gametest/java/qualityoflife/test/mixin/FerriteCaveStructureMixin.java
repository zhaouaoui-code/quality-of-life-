package qualityoflife.test.mixin;

import java.util.Optional;

import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.ferrite.FerriteCaveStructure;
import qualityoflife.test.WithoutCaves;

@Mixin(FerriteCaveStructure.class)
abstract class FerriteCaveStructureMixin {
	@Inject(method = "findGenerationPoint", at = @At("HEAD"), cancellable = true)
	private void qualityOfLifeTest$leaveOut(Structure.GenerationContext context, CallbackInfoReturnable<Optional<Structure.GenerationStub>> info) {
		if (WithoutCaves.isOn) {
			info.setReturnValue(Optional.empty());
		}
	}
}
