package qualityoflife.goat;

import java.util.EnumSet;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;

/** The ways that the game finds lead around lava, fire, powder snow and holes. Running straight at somebody doesn't. */
final class StraightWay {
	private static final double INTERVAL = 0.5;
	private static final Set<PathType> HURTS = EnumSet.of(PathType.LAVA, PathType.FIRE, PathType.DAMAGING, PathType.DAMAGE_CAUTIOUS, PathType.POWDER_SNOW);

	private StraightWay() {
	}

	/** Whether nothing hurts the goat until its horns touch the enemy, and it doesn't have to climb or fall more than a block at once. */
	static boolean isSafe(Goat goat, LivingEntity enemy) {
		Vec3 way = enemy.position().subtract(goat.position()).horizontal();
		Vec3 ahead = way.normalize();
		Vec3 side = new Vec3(-ahead.z, 0.0, ahead.x).scale(goat.getBbWidth() / 2.0);
		double length = way.length() - goat.getBbWidth() - enemy.getBbWidth() / 2.0;
		boolean swims = goat.isInWater() || enemy.isInWater();
		double y = goat.getY();
		int steps = Mth.ceil(length / INTERVAL);

		for (int i = 1; i <= steps; i++) {
			Vec3 pos = goat.position().add(ahead.scale(length * i / steps));
			PathType type = type(goat, pos, y);

			if (type == PathType.BLOCKED || type == PathType.OPEN) {
				y = Math.floor(y) + (type == PathType.BLOCKED ? 1.0 : -1.0);
				type = type(goat, pos, y);
			}

			if (type == PathType.OPEN || HURTS.contains(type) || type == PathType.WATER && !swims || goat.getPathfindingMalus(type) < 0.0F
					|| HURTS.contains(type(goat, pos.add(side), y)) || HURTS.contains(type(goat, pos.subtract(side), y))) {
				return false;
			}
		}

		// Somebody who jumps comes down again.
		return !enemy.onGround() || enemy.getY() < y + goat.getBbHeight() + RamEnemy.REACH_UP && enemy.getY() + enemy.getBbHeight() > y - RamEnemy.REACH_UP;
	}

	private static PathType type(Goat goat, Vec3 pos, double y) {
		return WalkNodeEvaluator.getPathTypeStatic(goat, BlockPos.containing(pos.x, y, pos.z));
	}
}
