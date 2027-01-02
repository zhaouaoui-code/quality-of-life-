package qualityoflife.corn;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;

/**
 * The walls of one maze, which follow from a number. It is made of cells of two by two blocks with walls of one block between
 * them. Its way in is in the south, and in the middle there is a room as large as four cells. From every cell one gets to all others.
 */
public final class MazePlan {
	/** How many cells there are to each side. */
	private static final int CELLS = 8;
	/** From one cell to the next. */
	private static final int PITCH = 3;
	/** How many blocks a maze is long and wide, with its outer walls. */
	public static final int SIZE = CELLS * PITCH + 1;
	private static final int FIRST_OF_ROOM = CELLS / 2 - 1;
	/** How many cells one has to walk through at least. */
	public static final int MIN_WAY = 15;
	/** So many walls are open that would be closed in a strict maze. So there is more than one way, and no wall that one could follow to the end. */
	private static final int EXTRA_GAPS = 3;
	/** How many cells one is led at once. Golems and cats don't find ways that are much longer. */
	private static final int LEAD = 3;
	private static final int OUTSIDE = 3;
	private static final int MIN_LANTERNS = 2;
	private static final int MAX_LANTERNS = 3;
	/** How much luck counts for where the room is open, in cells of the way to it. */
	private static final int DOOR_LUCK = 6;

	private record Cell(int x, int z) {
		Cell relative(Direction direction) {
			return new Cell(x + direction.getStepX(), z + direction.getStepZ());
		}

		boolean isInside() {
			return x >= 0 && z >= 0 && x < CELLS && z < CELLS;
		}

		boolean isInRoom() {
			return x >= FIRST_OF_ROOM && z >= FIRST_OF_ROOM && x <= FIRST_OF_ROOM + 1 && z <= FIRST_OF_ROOM + 1;
		}
	}

	/** A column of blocks, counted from the corner in the northwest. */
	public record Column(int x, int z) {
	}

	private final Map<Cell, Set<Direction>> openings = new HashMap<>();
	private final Cell start;
	private final int way;
	private final List<Column> lanterns;
	private final List<Column> corners;

	public static MazePlan of(long seed) {
		RandomSource random = RandomSource.create(seed);
		MazePlan plan = new MazePlan(random);

		while (plan.way < MIN_WAY) {
			plan = new MazePlan(random);
		}

		return plan;
	}

	private MazePlan(RandomSource random) {
		start = new Cell(FIRST_OF_ROOM + random.nextInt(2), CELLS - 1);
		dig(random);
		Map<Cell, Integer> steps = countSteps();
		Map<Cell, Double> doors = new HashMap<>();
		IntStream.range(0, CELLS * CELLS).mapToObj(i -> new Cell(i % CELLS, i / CELLS)).filter(cell -> !cell.isInRoom() && findRoom(cell) != null)
				.forEach(cell -> doors.put(cell, steps.get(cell) + random.nextDouble() * DOOR_LUCK));
		Cell door = Collections.max(doors.entrySet(), Map.Entry.comparingByValue()).getKey();
		open(door, findRoom(door));
		corners = findCorners(door.relative(findRoom(door)));
		openMore(random);
		way = countSteps().get(door) + 1;
		lanterns = findDeadEnds(random);
	}

	private void open(Cell cell, Direction direction) {
		openings.computeIfAbsent(cell, key -> EnumSet.noneOf(Direction.class)).add(direction);
		openings.computeIfAbsent(cell.relative(direction), key -> EnumSet.noneOf(Direction.class)).add(direction.getOpposite());
	}

	private boolean isOpen(Cell cell, Direction direction) {
		return openings.getOrDefault(cell, Set.of()).contains(direction);
	}

	/** Goes on from cell to cell until there is no new one beside it, and then back to where there is one. */
	private void dig(RandomSource random) {
		ArrayDeque<Cell> trail = new ArrayDeque<>(List.of(start));
		Set<Cell> seen = new HashSet<>(trail);

		while (!trail.isEmpty()) {
			Cell cell = trail.peek();
			List<Direction> next = Direction.Plane.HORIZONTAL.stream().filter(direction -> cell.relative(direction).isInside() && !cell.relative(direction).isInRoom() && !seen.contains(cell.relative(direction))).toList();

			if (next.isEmpty()) {
				trail.pop();
				continue;
			}

			Direction direction = Util.getRandom(next, random);
			open(cell, direction);
			seen.add(cell.relative(direction));
			trail.push(cell.relative(direction));
		}
	}

	private void openMore(RandomSource random) {
		for (int gaps = 0; gaps < EXTRA_GAPS;) {
			Cell cell = new Cell(random.nextInt(CELLS), random.nextInt(CELLS));
			Cell other = cell.relative(random.nextBoolean() ? Direction.EAST : Direction.SOUTH);
			Direction direction = other.x == cell.x ? Direction.SOUTH : Direction.EAST;

			if (other.isInside() && !cell.isInRoom() && !other.isInRoom() && !isOpen(cell, direction)) {
				open(cell, direction);
				gaps++;
			}
		}
	}

	/** From the way in to each cell. */
	private Map<Cell, Integer> countSteps() {
		Map<Cell, Integer> steps = new HashMap<>(Map.of(start, 0));
		ArrayDeque<Cell> waiting = new ArrayDeque<>(List.of(start));

		while (!waiting.isEmpty()) {
			Cell cell = waiting.poll();
			openings.get(cell).stream().map(cell::relative).filter(next -> !steps.containsKey(next)).forEach(next -> {
				steps.put(next, steps.get(cell) + 1);
				waiting.add(next);
			});
		}

		return steps;
	}

	/** On which side of a cell the room is, or null. */
	private static Direction findRoom(Cell cell) {
		return Direction.Plane.HORIZONTAL.stream().filter(direction -> cell.relative(direction).isInRoom()).findFirst().orElse(null);
	}

	/** Those of the room, without the one right behind its door. */
	private static List<Column> findCorners(Cell entered) {
		return Stream.of(new Cell(0, 0), new Cell(1, 0), new Cell(1, 1), new Cell(0, 1)).filter(corner -> corner.x + FIRST_OF_ROOM != entered.x || corner.z + FIRST_OF_ROOM != entered.z)
				.map(corner -> new Column(SIZE / 2 - 2 + 4 * corner.x, SIZE / 2 - 2 + 4 * corner.z)).toList();
	}

	/** Some of them, and in each the corner that is the furthest from its opening. */
	private List<Column> findDeadEnds(RandomSource random) {
		List<Cell> ends = new ArrayList<>(openings.entrySet().stream().filter(entry -> entry.getValue().size() == 1 && !entry.getKey().equals(start)).map(Map.Entry::getKey)
				.sorted(Comparator.comparingInt((Cell cell) -> cell.x).thenComparingInt(cell -> cell.z)).toList());
		Util.shuffle(ends, random);
		int count = Math.min(ends.size(), MIN_LANTERNS + random.nextInt(MAX_LANTERNS - MIN_LANTERNS + 1));
		return ends.subList(0, count).stream().map(cell -> {
			Direction opening = openings.get(cell).iterator().next();
			return new Column(cell.x * PITCH + (opening == Direction.EAST ? 1 : 2), cell.z * PITCH + (opening == Direction.SOUTH ? 1 : 2));
		}).toList();
	}

	/** Whether corn stands there. */
	public boolean isWall(int x, int z) {
		Cell cell = new Cell(Math.min(x / PITCH, CELLS - 1), Math.min(z / PITCH, CELLS - 1));
		boolean isWestWall = x % PITCH == 0;
		boolean isNorthWall = z % PITCH == 0;

		if (!isWestWall && !isNorthWall || isInRoom(x) && isInRoom(z)) {
			return false;
		}

		if (isWestWall && isNorthWall) {
			return true;
		}

		if (z == SIZE - 1) {
			return !isEntrance(x);
		}

		return x == SIZE - 1 || !isOpen(cell, isWestWall ? Direction.WEST : Direction.NORTH);
	}

	private static boolean isInRoom(int block) {
		return block > FIRST_OF_ROOM * PITCH && block < (FIRST_OF_ROOM + 2) * PITCH;
	}

	/** Whether the way in goes through here. */
	public boolean isEntrance(int x) {
		return x == entrance() || x == entrance() + 1;
	}

	/** The first of the two columns of the way in. */
	public int entrance() {
		return start.x * PITCH + 1;
	}

	/** How many cells one walks through on the shortest way, from the way in to the one before the room. */
	public int way() {
		return way;
	}

	/** In which cell somebody is who stands in a column. Of the room only the cell behind its door is counted. */
	private static Cell cell(int x, int z, Map<Cell, Integer> steps) {
		Cell cell = new Cell(Math.min(x / PITCH, CELLS - 1), Math.min(z / PITCH, CELLS - 1));
		return cell.isInRoom() ? steps.keySet().stream().filter(Cell::isInRoom).findFirst().orElseThrow() : cell;
	}

	/** How many cells there are between a column and the way in, on the shortest way. */
	public int stepsOut(int x, int z) {
		Map<Cell, Integer> steps = countSteps();
		return steps.get(cell(x, z, steps));
	}

	/** Where somebody goes on who stands in a column and wants to leave the maze: a few cells further on the shortest way, and in the end outside. */
	public Column wayOut(int x, int z) {
		Map<Cell, Integer> steps = countSteps();
		Cell cell = cell(x, z, steps);

		for (int i = 0; i < LEAD; i++) {
			if (cell.equals(start)) {
				return new Column(entrance(), SIZE + OUTSIDE);
			}

			cell = openings.get(cell).stream().map(cell::relative).min(Comparator.comparingInt(steps::get)).orElseThrow();
		}

		return new Column(cell.x * PITCH + 1, cell.z * PITCH + 1);
	}

	/** Where a jack o'lantern lights up a dead end. */
	public List<Column> lanterns() {
		return lanterns;
	}

	/** Three corners of the room where something can stand without being in the way. */
	public List<Column> corners() {
		return corners;
	}
}
