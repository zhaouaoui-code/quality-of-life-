package qualityoflife.corn;

import java.util.Comparator;
import java.util.stream.IntStream;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import qualityoflife.building.TeleportCommand;

/** What "/teleport corn_maze" does: one stands on the path in front of the way in and looks into it. */
final class MazeArrival {
	/** From the way in, in blocks. */
	private static final int BEST = 4;
	private static final int FURTHEST = 10;
	private static final double LOOK_AT = 1.3;

	private MazeArrival() {
	}

	static @Nullable Component arrive(ServerPlayer player, ServerLevel level, StructureStart start) {
		CornMazePiece maze = CornMazePiece.of(start);
		Vec3 entrance = between(Vec3.atBottomCenterOf(maze.at(maze.plan().entrance(), MazePlan.SIZE - 1)), Vec3.atBottomCenterOf(maze.at(maze.plan().entrance() + 1, MazePlan.SIZE - 1))).add(0.0, 1.0 + LOOK_AT, 0.0);
		Vec3 feet = findOnPath(level, maze);

		if (feet == null || !TeleportCommand.isOpen(level, TeleportCommand.eyes(feet), entrance)) {
			feet = findBeside(level, maze, entrance);
		}

		return feet != null && TeleportCommand.stand(player, level, feet, entrance) ? Component.translatable(TeleportCommand.text(CornMaze.NAME, "success"), TeleportCommand.place(start)) : null;
	}

	private static Vec3 between(Vec3 one, Vec3 other) {
		return one.lerp(other, 0.5);
	}

	/** The path is two blocks wide, and one stands in the middle. */
	private static @Nullable Vec3 findOnPath(ServerLevel level, CornMazePiece maze) {
		Vec3 one = TeleportCommand.findGround(level, maze.at(maze.plan().entrance(), MazePlan.SIZE - 1 + BEST));
		Vec3 other = TeleportCommand.findGround(level, maze.at(maze.plan().entrance() + 1, MazePlan.SIZE - 1 + BEST));
		return one == null || other == null || one.y != other.y ? null : between(one, other);
	}

	private static @Nullable Vec3 findBeside(ServerLevel level, CornMazePiece maze, Vec3 entrance) {
		return IntStream.rangeClosed(1, FURTHEST).boxed()
				.flatMap(distance -> IntStream.rangeClosed(-FURTHEST, FURTHEST).mapToObj(aside -> TeleportCommand.findGround(level, maze.at(maze.plan().entrance() + aside, MazePlan.SIZE - 1 + distance))))
				.filter(feet -> feet != null && TeleportCommand.isOpen(level, TeleportCommand.eyes(feet), entrance))
				.min(Comparator.comparingDouble(feet -> Math.abs(feet.distanceTo(entrance) - BEST))).orElse(null);
	}
}
