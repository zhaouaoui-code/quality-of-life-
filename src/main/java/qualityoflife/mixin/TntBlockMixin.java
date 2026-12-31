package qualityoflife.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import qualityoflife.dynamite.FilledTntBlock;

@Mixin(TntBlock.class)
abstract class TntBlockMixin {
	/** The game lights every kind as its own TNT, and takes the block away afterwards. */
	@ModifyArg(method = "prime(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)Z",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
	private static Entity qualityOfLife$rememberKind(Entity entity, @Local(argsOnly = true) Level level, @Local(argsOnly = true) BlockPos pos) {
		BlockState state = level.getBlockState(pos);

		if (entity instanceof PrimedTnt tnt && state.getBlock() instanceof FilledTntBlock block) {
			tnt.setBlockState(block.defaultBlockState());
		}

		return entity;
	}
}
