package qualityoflife.elemental;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The ground that an earthquake or a wave runs over. It goes up and down one block at a time, but walls and chasms stop it. */
public final class QuakeGround {
	/** Carpets, pressure plates and a little snow only lie on the ground. */
	private static final double MIN_HEIGHT = 0.5;

	/** One block of the ground. */
	public record Piece(BlockPos pos, double top, double distance) {
	}

	private QuakeGround() {
	}

	/** All of the ground around here, by column. The height of a column is always 0. */
	static Map<BlockPos, Piece> around(BlockGetter level, Vec3 center, double radius) {
		Map<BlockPos, Piece> pieces = new HashMap<>();
		BlockPos middle = findGround(level, BlockPos.containing(center.x, center.y - 0.2, center.z));

		if (middle == null) {
			return pieces;
		}

		Queue<BlockPos> open = new ArrayDeque<>();
		add(level, pieces, open, center, middle);

		while (!open.isEmpty()) {
			BlockPos from = open.remove();

			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos column = column(from.relative(side));
				double distance = distance(center, column);

				if (distance <= radius && !pieces.containsKey(column)) {
					BlockPos next = findGround(level, from.relative(side));

					if (next != null) {
						add(level, pieces, open, center, next);
					}
				}
			}
		}

		return pieces;
	}

	static BlockPos column(BlockPos pos) {
		return pos.atY(0);
	}

	private static void add(BlockGetter level, Map<BlockPos, Piece> pieces, Queue<BlockPos> open, Vec3 center, BlockPos pos) {
		double top = pos.getY() + level.getBlockState(pos).getCollisionShape(level, pos).max(Direction.Axis.Y);
		pieces.put(column(pos), new Piece(pos, top, distance(center, pos)));
		open.add(pos);
	}

	private static double distance(Vec3 center, BlockPos pos) {
		double x = pos.getX() + 0.5 - center.x;
		double z = pos.getZ() + 0.5 - center.z;
		return Math.sqrt(x * x + z * z);
	}

	/** The ground here, or up to one block above or below, or null if there is a wall or a chasm. */
	private static @Nullable BlockPos findGround(BlockGetter level, BlockPos pos) {
		if (isGround(level, pos.above())) {
			return isGround(level, pos.above(2)) ? null : pos.above();
		}

		if (isGround(level, pos)) {
			return pos;
		}

		return isGround(level, pos.below()) ? pos.below() : null;
	}

	static boolean isGround(BlockGetter level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return !state.isAir() && state.getCollisionShape(level, pos).max(Direction.Axis.Y) >= MIN_HEIGHT;
	}
}
