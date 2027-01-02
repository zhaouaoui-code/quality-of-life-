package qualityoflife.sapling.shape;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

/**
 * Draws one large plant into the room there is. Positions count from the lowest block of the trunk. The trunk needs
 * all of its room, while branches end where something is in their way, and leaves grow around it.
 */
public final class PlantShape {
	/** Leaves further than this from a log would decay. */
	public static final int LEAF_REACH = 6;
	/** A plant that loses more of its branches than this looks wrong. */
	private static final double MOST_LOST = 0.45;
	private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

	public record Cell(int x, int y, int z) {
		public Cell offset(int x, int y, int z) {
			return new Cell(this.x + x, this.y + y, this.z + z);
		}
	}

	/** Knows which blocks a plant may take the place of, and which ones a root can stand on. */
	public interface Room {
		boolean isFree(Cell cell);

		boolean isFirm(Cell cell);
	}

	private final Room room;
	private final RandomGenerator random;
	private final Map<Cell, PlantPart> parts = new LinkedHashMap<>();
	private int branches;
	private int lost;

	public PlantShape(Room room, RandomGenerator random) {
		this.room = room;
		this.random = random;
	}

	public RandomGenerator random() {
		return this.random;
	}

	/** A number from {@code low} to {@code high}, both included. */
	public int between(int low, int high) {
		return this.random.nextInt(low, high + 1);
	}

	public double between(double low, double high) {
		return low + this.random.nextDouble() * (high - low);
	}

	public boolean isFree(Cell cell) {
		return this.room.isFree(cell);
	}

	public boolean isFirm(Cell cell) {
		return this.room.isFirm(cell);
	}

	public PlantPart get(Cell cell) {
		return this.parts.get(cell);
	}

	public Map<Cell, PlantPart> parts() {
		return Collections.unmodifiableMap(this.parts);
	}

	/** A part the plant can't do without. If its place is taken, the whole plant doesn't fit. */
	public void trunk(Cell cell, PlantPart part) {
		if (this.room.isFree(cell)) {
			this.parts.put(cell, part);
		} else {
			throw new NoRoomException();
		}
	}

	/** Lets someone draw a plant. Returns false if it doesn't fit, at once if that already is so for its trunk. */
	public boolean draw(Consumer<PlantShape> artist, boolean leavesNeedLogs) {
		try {
			artist.accept(this);
		} catch (NoRoomException e) {
			return false;
		}

		return finish(leavesNeedLogs);
	}

	/** Ends the drawing. It has no stack trace, because making one takes long. */
	private static final class NoRoomException extends RuntimeException {
		NoRoomException() {
			super(null, null, false, false);
		}
	}

	/** An upright trunk, {@code width} blocks wide towards positive x and z, from {@code from} up to {@code to}. */
	public void trunk(int from, int to, int width) {
		for (int y = from; y <= to; y++) {
			for (int x = 0; x < width; x++) {
				for (int z = 0; z < width; z++) {
					trunk(new Cell(x, y, z), PlantPart.LOG_Y);
				}
			}
		}
	}

	/** Part of a branch. Returns false if its place is taken. */
	public boolean branch(Cell cell, PlantPart part) {
		PlantPart now = this.parts.get(cell);

		if (now != null && now.isTrunk()) {
			return true;
		}

		this.branches++;

		if (!this.room.isFree(cell)) {
			this.lost++;
			return false;
		}

		this.parts.put(cell, part);
		return true;
	}

	/** What would have come after the end of a branch is lost too. */
	void lose(int blocks) {
		this.branches += blocks;
		this.lost += blocks;
	}

	/**
	 * A straight branch that ends where something is in its way. Returns its last block, which is {@code from} if
	 * there was no room at all.
	 */
	public Cell branch(Cell from, Cell to) {
		int x = to.x - from.x;
		int y = to.y - from.y;
		int z = to.z - from.z;
		int steps = Math.max(Math.max(Math.abs(x), Math.abs(y)), Math.abs(z));
		PlantPart part = Math.abs(y) >= Math.max(Math.abs(x), Math.abs(z)) ? PlantPart.LOG_Y : Math.abs(x) >= Math.abs(z) ? PlantPart.LOG_X : PlantPart.LOG_Z;
		Cell last = from;

		for (int i = 1; i <= steps; i++) {
			Cell next = from.offset(Math.round((float) x * i / steps), Math.round((float) y * i / steps), Math.round((float) z * i / steps));

			if (!branch(next, part)) {
				lose(steps - i);
				return last;
			}

			last = next;
		}

		return last;
	}

	/**
	 * A thick root beside the trunk. It starts {@code height} blocks up and goes down to the ground, up to four blocks
	 * deeper than the trunk, so it also stands well on a slope. Without ground in reach there is no root.
	 */
	public void root(int x, int z, int height) {
		int bottom = height;

		while (bottom > -5 && this.room.isFree(new Cell(x, bottom, z))) {
			bottom--;
		}

		if (bottom == -5) {
			return;
		}

		for (int y = bottom + 1; y <= height; y++) {
			this.parts.putIfAbsent(new Cell(x, y, z), y == height ? PlantPart.WOOD : PlantPart.LOG_Y);
		}
	}

	/** Leaves, light or vines, wherever there is room and nothing else of the plant. */
	public void fill(Cell cell, PlantPart part) {
		if (!this.parts.containsKey(cell) && this.room.isFree(cell)) {
			this.parts.put(cell, part);
		}
	}

	/** A cloud of leaves with an uneven edge. {@code edge} from 0 to 1 is how much of the edge is missing. */
	public void cloud(Cell middle, double wide, double up, double down, double edge) {
		cloud(middle, wide, up, down, edge, PlantPart.LEAVES);
	}

	public void cloud(Cell middle, double wide, double up, double down, double edge, PlantPart leaves) {
		int reach = (int) Math.ceil(wide);

		for (int y = -(int) Math.ceil(down); y <= Math.ceil(up); y++) {
			for (int x = -reach; x <= reach; x++) {
				for (int z = -reach; z <= reach; z++) {
					double height = y >= 0 ? y / (up + 0.35) : y / (down + 0.35);
					double distance = (x * x + z * z) / ((wide + 0.35) * (wide + 0.35)) + height * height;

					if (distance <= 1.0 && (distance < 0.72 || this.random.nextDouble() >= edge)) {
						fill(middle.offset(x, y, z), leaves);
					}
				}
			}
		}
	}

	/** Whether every branch had all the room it wanted. */
	public boolean isWhole() {
		return this.lost == 0;
	}

	/** Takes out leaves that would decay, and whatever hangs with nothing to hold on to. Returns false if the plant doesn't fit. */
	private boolean finish(boolean leavesNeedLogs) {
		if (this.branches > 0 && this.lost > MOST_LOST * this.branches) {
			return false;
		}

		if (leavesNeedLogs) {
			Map<Cell, Integer> distances = leafDistances();
			this.parts.entrySet().removeIf(entry -> entry.getValue().isLeaves() && !distances.containsKey(entry.getKey()));
		}

		// From the top down, because they hang from each other.
		this.parts.entrySet().stream().filter(entry -> entry.getValue().isHanging()).map(Map.Entry::getKey)
				.sorted((one, other) -> other.y - one.y).toList().forEach(hanging -> {
					PlantPart part = this.parts.get(hanging);
					PlantPart above = this.parts.get(hanging.offset(0, 1, 0));
					boolean held = above != null && (part == PlantPart.PROPAGULE ? above.isLeaves() : !above.isHanging() || above == part);

					for (int[] side : SIDES) {
						PlantPart near = this.parts.get(hanging.offset(side[0], side[1], side[2]));
						held |= part == PlantPart.VINE && side[1] == 0 && near != null && near.holdsVines();
					}

					if (!held) {
						this.parts.remove(hanging);
					}
				});
		return true;
	}

	/** How many blocks each leaf is from the nearest log, as leaves count it. Those out of reach are left out. */
	public Map<Cell, Integer> leafDistances() {
		Map<Cell, Integer> distances = new HashMap<>();
		Queue<Cell> edge = new ArrayDeque<>();
		this.parts.forEach((cell, part) -> {
			if (part.isWood()) {
				distances.put(cell, 0);
				edge.add(cell);
			}
		});

		while (!edge.isEmpty()) {
			Cell cell = edge.remove();
			int distance = distances.get(cell) + 1;

			for (int[] side : SIDES) {
				Cell near = cell.offset(side[0], side[1], side[2]);

				if (distance <= LEAF_REACH && this.parts.containsKey(near) && this.parts.get(near).isLeaves() && distances.putIfAbsent(near, distance) == null) {
					edge.add(near);
				}
			}
		}

		distances.keySet().removeIf(cell -> this.parts.get(cell).isWood());
		return distances;
	}
}
