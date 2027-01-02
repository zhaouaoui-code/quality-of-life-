package qualityoflife.test.mixin;

import java.util.stream.Stream;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import qualityoflife.test.BiomeMod;

@Mixin(MultiNoiseBiomeSource.class)
abstract class MultiNoiseBiomeSourceMixin {
	@Inject(method = "collectPossibleBiomes", at = @At("RETURN"), cancellable = true)
	private void qualityOfLifeTest$add(CallbackInfoReturnable<Stream<Holder<Biome>>> info) {
		info.setReturnValue(BiomeMod.add((BiomeSource) (Object) this, info.getReturnValue()));
	}

	@Inject(method = "createResolver", at = @At("RETURN"), cancellable = true)
	private void qualityOfLifeTest$change(Climate.Sampler climate, CallbackInfoReturnable<BiomeResolver> info) {
		info.setReturnValue(BiomeMod.change((BiomeSource) (Object) this, info.getReturnValue()));
	}
}
