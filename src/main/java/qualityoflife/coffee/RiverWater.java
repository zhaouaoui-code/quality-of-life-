package qualityoflife.coffee;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The surface of a river that someone looks at. For clicks the game looks through water and finds the bed of the river, so the pan has to look for it itself. */
record RiverWater(BlockPos pos, Vec3 surface) {
	/** Waves don't matter to someone whose head is this far below the surface for a moment. */
	private static final double WAVES = 0.5;

	static @Nullable RiverWater lookedAt(Player player) {
		// Their head turns a tick later than they do.
		return before(player, player.getEyePosition().add(player.getLookAngle().scale(player.blockInteractionRange())));
	}

	/** Where someone looks into a river on the way to this point, or null. From below there is no surface to look at. */
	static @Nullable RiverWater before(Player player, Vec3 point) {
		Level level = player.level();
		Vec3 eyes = player.getEyePosition();

		if (depth(level, eyes) > 0.0) {
			return null;
		}

		// What is clicked can be as high as the water, for example tall seagrass.
		Vec3 end = point.add(point.subtract(eyes).normalize().scale(0.01));
		BlockHitResult hit = level.clip(new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player));
		BlockPos pos = hit.getBlockPos();
		FluidState fluid = level.getFluidState(pos);

		if (hit.getType() != HitResult.Type.BLOCK || !fluid.is(FluidTags.WATER) || !level.getBiome(pos).is(BiomeTags.IS_RIVER)) {
			return null;
		}

		// A slab with water in it can stick out of the water.
		double surface = pos.getY() + fluid.getHeight(level, pos);
		boolean solid = !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
		return solid && hit.getLocation().y > surface + 0.01 ? null : new RiverWater(pos, hit.getLocation());
	}

	/** Whether someone looks out of a river with their eyes just below its surface. */
	static boolean isBetweenWaves(Player player) {
		Vec3 eyes = player.getEyePosition();
		double depth = depth(player.level(), eyes);
		return depth > 0.0 && depth < WAVES && player.level().getBiome(BlockPos.containing(eyes)).is(BiomeTags.IS_RIVER);
	}

	/** How far the surface of the water is above this point. 0 if it is not in the water. */
	private static double depth(Level level, Vec3 point) {
		BlockPos pos = BlockPos.containing(point);
		FluidState fluid = level.getFluidState(pos);

		if (!fluid.is(FluidTags.WATER)) {
			return 0.0;
		}

		BlockPos above = pos.above();
		FluidState fluidAbove = level.getFluidState(above);
		double surface = fluidAbove.is(FluidTags.WATER) ? above.getY() + fluidAbove.getHeight(level, above) : pos.getY() + fluid.getHeight(level, pos);
		return Math.max(surface - point.y, 0.0);
	}
}
