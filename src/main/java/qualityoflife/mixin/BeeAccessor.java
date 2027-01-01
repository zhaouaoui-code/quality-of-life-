package qualityoflife.mixin;

import net.minecraft.world.entity.animal.bee.Bee;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Bee.class)
interface BeeAccessor {
	@Invoker("incrementNumCropsGrownSincePollination")
	void qualityOfLife$countGrownCrop();
}
