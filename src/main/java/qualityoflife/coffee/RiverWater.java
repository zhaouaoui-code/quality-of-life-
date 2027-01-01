package qualityoflife.coffee;

import java.util.Comparator;
import java.util.HashSet;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The surface of a river that someone looks at. For clicks the game looks through water and finds the bed of the river, so the pan has to look for it itself. */
record RiverWater(BlockPos pos, Vec3 surface) {
	/** Waves don't matter to someone whose head is this far below the surface for a moment. */
	private static final double WAVES = 0.5;
	/** How far water can be from where the biome of its river ends. */
	private static final int EDGE = 48;
	private static final int EDGE_STEP = 4;
	/** Most water is joined to its river right ahead. After this many blocks it gives up, or large lakes would take too long. */
	private static final int SEARCHED = 1500;

	/** Whether the water here is that of a river. Far from its middle it can already belong to the desert or mesa around it, and then it is as high as the sea, like all rivers. */
	static boolean isRiver(Level level, BlockPos pos) {
		Holder<Biome> biome = level.getBiome(pos);

		if (biome.is(BiomeTags.IS_RIVER)) {
			return true;
		}

		Deposit land = Deposit.of(biome);
		return (land == Deposit.DESERT || land == Deposit.MESA) && pos.getY() == level.getSeaLevel() - 1 && isJoinedToRiver(level, pos);
	}

	/** Whether someone could swim from here to a river. Wells and pools are joined to nothing. */
	private static boolean isJoinedToRiver(Level level, BlockPos pos) {
		BlockPos river = nearestRiver(level, pos);

		if (river == null) {
			return false;
		}

		Queue<BlockPos> next = new PriorityQueue<>(Comparator.comparingDouble(river::distSqr));
		Set<BlockPos> seen = new HashSet<>();
		next.add(pos);

		while (!next.isEmpty() && seen.size() < SEARCHED) {
			BlockPos here = next.remove();

			if (Deposit.biomeAt(level, here).is(BiomeTags.IS_RIVER)) {
				return true;
			}

			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos near = here.relative(side);

				if (near.closerThan(pos, EDGE + EDGE_STEP) && seen.add(near) && level.isLoaded(near) && level.getFluidState(near).is(FluidTags.WATER)) {
					next.add(near);
				}
			}
		}

		return false;
	}

	/** Roughly where the nearest river is, or null if there is none or the sea is nearer. */
	private static @Nullable BlockPos nearestRiver(Level level, BlockPos pos) {
		boolean isAtSea = false;

		for (int distance = EDGE_STEP; distance <= EDGE && !isAtSea; distance += EDGE_STEP) {
			for (int i = 0; i < Deposit.DIRECTIONS; i++) {
				BlockPos near = Deposit.around(pos, distance, i);
				Holder<Biome> biome = Deposit.biomeAt(level, near);

				if (biome.is(BiomeTags.IS_RIVER)) {
					return near;
				}

				isAtSea |= biome.is(BiomeTags.IS_OCEAN);
			}
		}

		return null;
	}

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

		if (hit.getType() != HitResult.Type.BLOCK || !fluid.is(FluidTags.WATER) || !isRiver(level, pos)) {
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
		return depth > 0.0 && depth < WAVES && isRiver(player.level(), BlockPos.containing(eyes));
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
