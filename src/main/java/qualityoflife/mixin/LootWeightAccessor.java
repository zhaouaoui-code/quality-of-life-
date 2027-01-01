package qualityoflife.mixin;

import net.minecraft.world.level.storage.loot.entries.UniformContainerBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(UniformContainerBase.class)
public interface LootWeightAccessor {
	@Accessor("weight")
	int qualityOfLife$getWeight();

	@Accessor("quality")
	int qualityOfLife$getQuality();
}
