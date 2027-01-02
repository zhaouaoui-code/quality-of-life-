package qualityoflife.mixin;

import java.util.List;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;

/** The command "/teleport colory" works out the structures around several places at the same time, while new land is made somewhere else. All of them ask the same templates, which remember what they were asked and can't do that for two at once. */
@Mixin(StructureTemplate.Palette.class)
abstract class StructurePaletteMixin {
	@WrapMethod(method = "blocks(Lnet/minecraft/world/level/block/Block;)Ljava/util/List;")
	private List<StructureTemplate.StructureBlockInfo> qualityOfLife$answerOneAfterTheOther(Block block, Operation<List<StructureTemplate.StructureBlockInfo>> original) {
		synchronized (this) {
			return original.call(block);
		}
	}
}
