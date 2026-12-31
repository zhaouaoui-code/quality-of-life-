package qualityoflife.gremlin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/** Something that gives off a little light: gremlins and ore jocks. See {@link GremlinGlowBlock}. */
interface Shining {
	/** Where its light comes from. */
	BlockPos glowPos();

	/** The place where it stands, or the one above if something like a plant is there. */
	static BlockPos glowPos(LivingEntity entity) {
		Level level = entity.level();
		BlockPos pos = BlockPos.containing(entity.getX(), entity.getY(0.5), entity.getZ());
		return !GremlinGlowBlock.canShine(level.getBlockState(pos)) && GremlinGlowBlock.canShine(level.getBlockState(pos.above())) ? pos.above() : pos;
	}
}
