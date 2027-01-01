package qualityoflife.mixin;

import java.util.Optional;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.loader.ResourceManagerTemplateSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.apple.PurestIronApples;

/** The structures of the game, of mods and of data packs, but not those that somebody has saved in their world. */
@Mixin(ResourceManagerTemplateSource.class)
abstract class StructureChestMixin {
	@Inject(method = "load(Lnet/minecraft/resources/Identifier;)Ljava/util/Optional;", at = @At("RETURN"))
	private void qualityOfLife$addPurestIronApples(Identifier name, CallbackInfoReturnable<Optional<StructureTemplate>> info) {
		info.getReturnValue().ifPresent(PurestIronApples::addToChests);
	}
}
