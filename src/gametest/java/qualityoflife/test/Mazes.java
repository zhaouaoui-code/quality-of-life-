package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

import qualityoflife.QualityOfLife;
import qualityoflife.corn.Corn;
import qualityoflife.corn.CornMazePiece;
import qualityoflife.corn.CornStalksBlock;
import qualityoflife.corn.MazePlan;

/** Looks at corn mazes block by block, in the flat world of the tests and in real ones. */
final class Mazes {
	static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, QualityOfLife.id("corn_maze"));
	static final int SIZE = MazePlan.SIZE;
	static final int HALF = SIZE / 2;
	/** How far the land around a maze is looked at. */
	private static final int AROUND = 8;

	private Mazes() {
	}

	static Holder<Structure> structure(ServerLevel level) {
		return Structures.get(level, "corn_maze");
	}

	static boolean isInside(int x, int z) {
		return x >= 0 && z >= 0 && x < SIZE && z < SIZE;
	}

	/** The blocks of the maze itself, without the land around it. */
	static BoundingBox corn(CornMazePiece maze) {
		return BoundingBox.fromCorners(maze.at(0, 0).atY(-64), maze.at(SIZE - 1, SIZE - 1).atY(319));
	}

	/** How many blocks somebody walks from the way in to the middle, or -1, and how many columns they reach of how many that are open. */
	record Walk(int toMiddle, int reached, int open) {
	}

	/** From block to block, as somebody walks who jumps up one block at most. */
	static Walk walk(ServerLevel level, CornMazePiece maze) {
		BlockPos start = maze.at(maze.plan().entrance(), SIZE - 1).above();
		BlockPos goal = maze.at(HALF, HALF + 1).above();
		BoundingBox corn = corn(maze);
		Map<BlockPos, BlockPos> floor = new HashMap<>();
		IntStream.range(0, SIZE * SIZE).mapToObj(i -> maze.at(i % SIZE, i / SIZE).above()).forEach(pos -> floor.put(pos.atY(0), pos));
		Map<BlockPos, Integer> steps = new HashMap<>(Map.of(start, 0));
		ArrayDeque<BlockPos> waiting = new ArrayDeque<>(List.of(start));

		while (!waiting.isEmpty()) {
			BlockPos pos = waiting.poll();

			for (Direction side : Direction.Plane.HORIZONTAL) {
				if (!corn.isInside(pos.relative(side))) {
					continue;
				}

				// On the floor, and not over hay and lanterns.
				BlockPos next = floor.get(pos.relative(side).atY(0));
				BlockPos higher = next.getY() > pos.getY() ? next : pos;
				boolean hasRoom = Structures.isFree(level, next) && Structures.isFree(level, next.above()) && Structures.isFree(level, pos.atY(higher.getY() + 1)) && Structures.isFree(level, next.atY(higher.getY() + 1));

				if (!steps.containsKey(next) && hasRoom && Math.abs(next.getY() - pos.getY()) <= 1 && !Structures.isFree(level, next.below())) {
					steps.put(next, steps.get(pos) + 1);
					waiting.add(next);
				}
			}
		}

		int open = 0;

		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				open += !maze.plan().isWall(x, z) && Structures.isFree(level, maze.at(x, z).above()) && Structures.isFree(level, maze.at(x, z).above(2)) ? 1 : 0;
			}
		}

		return new Walk(steps.getOrDefault(goal, -1), steps.size(), open);
	}

	private static String at(int x, int z) {
		return " at " + x + ", " + z;
	}

	/** Everything that is not as it should be in and around a maze that was just built, and nobody was there. */
	static List<String> inspect(ServerLevel level, CornMazePiece maze) {
		List<String> problems = new ArrayList<>();
		MazePlan plan = maze.plan();

		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				BlockPos ground = maze.at(x, z);
				BlockState floor = level.getBlockState(ground);

				if (!floor.is(Blocks.COARSE_DIRT) && !floor.is(Blocks.DIRT)) {
					problems.add(floor + " is the floor" + at(x, z));
				}

				if (Structures.isFree(level, ground.below()) || !level.getFluidState(ground.below()).isEmpty()) {
					problems.add("there is " + level.getBlockState(ground.below()) + " below the floor" + at(x, z));
				}

				for (int above = 1; above <= CornStalksBlock.MAX_HEIGHT; above++) {
					BlockState state = level.getBlockState(ground.above(above));
					boolean isRight = plan.isWall(x, z) ? state.is(Corn.STALKS) && state.getValue(CornStalksBlock.PART).ordinal() == above - 1 && (!state.getValue(CornStalksBlock.EARS) || above == 2)
							: state.isAir() || isThing(state);

					if (!isRight) {
						problems.add(state + " " + above + " blocks above the floor" + at(x, z));
					}
				}

				int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, ground.getX(), ground.getZ()) - 1;

				if (top > ground.getY() + CornStalksBlock.MAX_HEIGHT) {
					problems.add(level.getBlockState(ground.atY(top)) + " " + (top - ground.getY()) + " blocks above the floor" + at(x, z));
				}

				for (Direction side : new Direction[] {Direction.EAST, Direction.SOUTH}) {
					if (isInside(x + side.getStepX(), z + side.getStepZ()) && Math.abs(maze.at(x + side.getStepX(), z + side.getStepZ()).getY() - ground.getY()) > 1) {
						problems.add("a step is too high" + at(x, z));
					}
				}
			}
		}

		for (MazePlan.Column corner : plan.corners()) {
			BlockPos pos = maze.at(corner.x(), corner.z()).above(2);
			boolean canStand = Structures.isFree(level, pos.above()) || Direction.Plane.HORIZONTAL.stream().map(pos::relative).anyMatch(beside -> Structures.isFree(level, beside) && !Structures.isFree(level, beside.below()));

			if (level.getBlockState(pos).is(Blocks.BARREL) && canStand) {
				problems.add("a villager can stand beside the barrel or on it" + at(corner.x(), corner.z()));
			}
		}

		// The hay bales at the way in, the scarecrow and the three things in the corners of the room.
		Map<Block, Integer> things = new HashMap<>();

		for (BlockPos pos : BlockPos.betweenClosed(maze.at(-1, -1).atY(maze.middle().getY() - 12), maze.at(SIZE, SIZE).atY(maze.middle().getY() + 15))) {
			if (isThing(level.getBlockState(pos))) {
				things.merge(level.getBlockState(pos).getBlock(), 1, Integer::sum);
			}
		}

		Map<Block, Integer> expected = Map.of(Blocks.HAY_BLOCK, 7, Blocks.JACK_O_LANTERN, 3 + plan.lanterns().size(), Blocks.BARREL, 1, Blocks.CARVED_PUMPKIN, 1, Blocks.OAK_FENCE, 3);

		if (!things.equals(expected)) {
			problems.add("there are " + things + " and not " + expected);
		}

		Walk walk = walk(level, maze);

		if (walk.toMiddle < 40 || walk.reached != walk.open) {
			problems.add("somebody walks there like this: " + walk);
		}

		return problems;
	}

	private static boolean isThing(BlockState state) {
		return state.is(Blocks.HAY_BLOCK) || state.is(Blocks.JACK_O_LANTERN) || state.is(Blocks.BARREL) || state.is(Blocks.CARVED_PUMPKIN) || state.is(Blocks.OAK_FENCE);
	}

	/** How high the steps in the land around a maze are, from a block to the one that is further out, and how often there is each. Trees don't count. */
	static Map<Integer, Integer> steps(ServerLevel level, CornMazePiece maze, int from, int to) {
		Map<Integer, Integer> steps = new TreeMap<>();

		for (int x = -AROUND; x < SIZE + AROUND; x++) {
			for (int z = -AROUND; z < SIZE + AROUND; z++) {
				int distance = Math.max(Math.max(-x, x - SIZE + 1), Math.max(-z, z - SIZE + 1));

				if (distance >= from && distance <= to) {
					int inner = ground(level, maze, Math.clamp(x, 1 - distance, SIZE - 2 + distance), Math.clamp(z, 1 - distance, SIZE - 2 + distance));
					steps.merge(Math.abs(ground(level, maze, x, z) - inner), 1, Integer::sum);
				}
			}
		}

		return steps;
	}

	/** What is there where somebody cannot walk in the land right beside it. */
	static List<String> tooHigh(ServerLevel level, CornMazePiece maze) {
		List<String> places = new ArrayList<>();

		for (int x = -5; x < SIZE + 5; x++) {
			for (int z = -5; z < SIZE + 5; z++) {
				BlockPos outer = maze.at(x, z).atY(ground(level, maze, x, z));
				int distance = Math.max(Math.max(-x, x - SIZE + 1), Math.max(-z, z - SIZE + 1));
				int innerX = Math.clamp(x, 1 - distance, SIZE - 2 + distance);
				int innerZ = Math.clamp(z, 1 - distance, SIZE - 2 + distance);
				BlockPos inner = maze.at(innerX, innerZ).atY(ground(level, maze, innerX, innerZ));

				if (!isInside(x, z) && Math.abs(outer.getY() - inner.getY()) > 1) {
					places.add(level.getBlockState(outer) + at(x, z) + " at " + outer.toShortString() + " beside " + level.getBlockState(inner) + " at " + inner.toShortString());
				}
			}
		}

		return places;
	}

	private static int ground(ServerLevel level, CornMazePiece maze, int x, int z) {
		if (isInside(x, z)) {
			return maze.at(x, z).getY();
		}

		BlockPos column = maze.at(x, z);
		int y = Structures.ground(level, column);
		// The hay beside the way in is not the land.
		return isThing(level.getBlockState(column.atY(y))) ? y - 2 : y;
	}
}
