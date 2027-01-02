package qualityoflife.ferrite;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;

import org.jspecify.annotations.Nullable;

/**
 * Thinks up one ferrite cave: uneven rooms at different heights, tunnels that wind from one to the other and into the caves that
 * the land has there anyway, and what lies in them. Everything comes from the seed and the land, so it is always the same one.
 */
final class CavePlan {
	/** How far the places are apart where the land is looked at. */
	private static final int GRID = 8;
	private static final int LOWEST_FLOOR = 3;
	/** Steeper than this nobody would walk up. */
	private static final double SLOPE = 0.55;
	/** The space between the grass and the highest air of the cave. */
	static final int COVER = 5;
	private static final int TRIES = 6;
	/** At least so far to each side it looks for other caves. */
	private static final double NEIGHBORHOOD = 64.0;
	/** A tunnel rather leads to a cave of the land that has at least so many places on the grid. */
	private static final int WIDE = 8;
	/** How many numbers each part of a spike has. */
	static final int PART = 5;
	private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}};

	private final CaveLand land;
	private final Random random;
	private final CaveNoise noise;
	private final int middleX;
	private final int middleZ;
	private final double reach;
	private final int furthest;
	private final @Nullable CaveGrove grove;
	private CaveLook look;

	private final int gridX;
	private final int gridZ;
	private final int gridSize;
	private final byte[][] columns;
	/** How high the ground is in each of them. */
	private final int[] grounds;
	private final List<Room> rooms = new ArrayList<>();
	private final List<Way> ways = new ArrayList<>();
	private final List<Pocket> pockets;
	/** Where a tunnel leads into a cave of the land. */
	private final List<Pocket> joined = new ArrayList<>();

	private int minX;
	private int minY;
	private int minZ;
	private int sizeX;
	private int sizeY;
	private int sizeZ;
	private byte[] cells;
	/** The ground above each column of the cells, or NaN where nobody has asked yet. */
	private double[] above = {};
	/** Where the spike stands, or the opening is, or the middle of the biggest room. */
	private int showX;
	private int showZ;
	private int[] spike = {};
	private int[] start = {};
	private final List<int[]> ores = new ArrayList<>();

	/** A part of a room, which is an egg that lies on the floor. */
	private record Lobe(double x, double z, double floor, double wide, double deep, double turn, double high) {
		/** 0 in the middle of it and 1 at its edge, seen from above. */
		double outside(double atX, double atZ) {
			double cos = Math.cos(turn);
			double sin = Math.sin(turn);
			double along = (atX - x) * cos + (atZ - z) * sin;
			double across = (atZ - z) * cos - (atX - x) * sin;
			return Math.sqrt(along * along / (wide * wide) + across * across / (deep * deep));
		}

		double size() {
			return Math.min(wide, deep);
		}
	}

	/** @param ledges parts with a floor of their own, high up in its walls */
	private record Room(double x, double z, double size, double high, List<Lobe> lobes, List<Lobe> ledges) {
		/** Whether this place is in it or right beside it. */
		boolean isAt(double atX, double atZ) {
			double near = 1.0 + 2.5 / size;

			for (Lobe lobe : lobes) {
				// Far away nobody has to know it exactly.
				if (isWithin(atX - lobe.x, atZ - lobe.z, near * Math.max(lobe.wide, lobe.deep) + 0.1) && lobe.outside(atX, atZ) < near) {
					return true;
				}
			}

			return false;
		}

		double outside(double atX, double atZ) {
			double nearest = Double.MAX_VALUE;

			for (Lobe lobe : lobes) {
				nearest = Math.min(nearest, lobe.outside(atX, atZ));
			}

			return nearest;
		}

		/** The floors of its parts run into each other without a step. */
		double floor(double atX, double atZ) {
			double sum = 0.0;
			double weights = 0.0;

			for (Lobe lobe : lobes) {
				double outside = lobe.outside(atX, atZ);
				double weight = Math.exp(-1.6 * outside * outside) + 1.0E-9;
				sum += weight * lobe.floor;
				weights += weight;
			}

			return sum / weights;
		}
	}

	/** The middle line of a tunnel, with a point about every block. */
	private static final class Way {
		final double[] x;
		final double[] z;
		final double[] floor;
		final double[] wide;
		final double[] high;
		/** Above it the ground is gone, where it would be thinner than this. */
		double openness;

		Way(int length) {
			x = new double[length];
			z = new double[length];
			floor = new double[length];
			wide = new double[length];
			high = new double[length];
		}

		int length() {
			return x.length;
		}
	}

	/** A place to stand in a cave of the land, and from how many of them one can probably walk there. */
	private record Pocket(int x, int z, int floor, int size) {
	}

	private CavePlan(CaveLand land, long seed, int middleX, int middleZ, double reach, int furthest, CaveLook look, byte[][] columns, int[] grounds, int gridX, int gridZ, int gridSize) {
		this.land = land;
		this.middleX = middleX;
		this.middleZ = middleZ;
		this.reach = reach;
		this.furthest = furthest;
		this.look = look;
		grove = land.grove(middleX, middleZ);
		this.columns = columns;
		this.grounds = grounds;
		this.gridX = gridX;
		this.gridZ = gridZ;
		this.gridSize = gridSize;
		random = new Random(seed);
		noise = new CaveNoise(seed);
		pockets = findPockets();
	}

	/** How far to each side it looks at the land, in blocks. */
	static int around(double reach) {
		return (int) Math.ceil(Math.max(reach + 24, NEIGHBORHOOD) / GRID) * GRID;
	}

	/**
	 * @param reach about how far it goes to each side
	 * @param furthest nothing of it is further away than this
	 * @return a cave that one can walk through, or null if there is no room for one
	 */
	static @Nullable CavePlan make(CaveLand land, long seed, int middleX, int middleZ, double reach, int furthest, CaveLook look) {
		int half = around(reach) / GRID;
		int size = 2 * half + 1;
		byte[][] columns = new byte[size * size][];

		for (int i = 0; i < columns.length; i++) {
			columns[i] = land.column(middleX + (i / size - half) * GRID, middleZ + (i % size - half) * GRID);
		}

		int[] grounds = Arrays.stream(columns).mapToInt(CavePlan::ground).toArray();

		// Now and then the first one has a tunnel that nobody can walk through.
		for (int i = 0; i < TRIES; i++) {
			CavePlan plan = new CavePlan(land, seed + i * 7919L, middleX, middleZ, reach, furthest, look, columns, grounds, middleX - half * GRID, middleZ - half * GRID, size);

			if (plan.build()) {
				plan.furnish();
				return plan;
			}
		}

		return null;
	}

	CaveModel model(long seed) {
		return new CaveModel(seed, minX, minY, minZ, sizeX, sizeY, sizeZ, CaveModel.pack(cells, sizeY));
	}

	CaveLook look() {
		return look;
	}

	@Nullable CaveGrove grove() {
		return grove;
	}

	int showX() {
		return showX;
	}

	int showZ() {
		return showZ;
	}

	/** The parts of the spike: where each is from its middle, how far above the grass it starts, how high it is, and 1 if it is of ferrite. */
	int[] spike() {
		return spike;
	}

	/** For each vein of an ordinary ore one of its blocks and the number of its kind. */
	int[] ores() {
		return ores.stream().flatMapToInt(Arrays::stream).toArray();
	}

	/** A place on the floor of the first room. */
	int[] start() {
		return start;
	}

	private double between(double from, double to) {
		return from + random.nextDouble() * (to - from);
	}

	private boolean build() {
		makeRooms();

		if (rooms.isEmpty()) {
			return false;
		}

		joinRooms();

		if (look == CaveLook.OPENING) {
			open();
		}

		joinCaves();
		branch();
		measure();
		carve();
		return clean();
	}

	// The land

	private byte[] column(int indexX, int indexZ) {
		return columns[Math.clamp(indexX, 0, gridSize - 1) * gridSize + Math.clamp(indexZ, 0, gridSize - 1)];
	}

	private static int ground(byte[] column) {
		return CaveLand.BOTTOM + column.length;
	}

	/** The height of the first air above the ground, about. */
	private double ground(double x, double z) {
		double partX = (x - gridX) / GRID;
		double partZ = (z - gridZ) / GRID;
		int indexX = (int) Math.floor(partX);
		int indexZ = (int) Math.floor(partZ);
		partX -= indexX;
		partZ -= indexZ;
		return (1 - partX) * ((1 - partZ) * gridGround(indexX, indexZ) + partZ * gridGround(indexX, indexZ + 1))
				+ partX * ((1 - partZ) * gridGround(indexX + 1, indexZ) + partZ * gridGround(indexX + 1, indexZ + 1));
	}

	private int gridGround(int indexX, int indexZ) {
		return grounds[Math.clamp(indexX, 0, gridSize - 1) * gridSize + Math.clamp(indexZ, 0, gridSize - 1)];
	}

	/** The same for a whole block. Those of the cave are asked for again and again. */
	private double ground(int x, int z) {
		int index = (x - minX) * sizeZ + z - minZ;

		if (x < minX || z < minZ || z >= minZ + sizeZ || index >= above.length) {
			return ground((double) x, (double) z);
		}

		if (Double.isNaN(above[index])) {
			above[index] = ground((double) x, (double) z);
		}

		return above[index];
	}

	private double lowestGround(double x, double z, double around) {
		double lowest = Double.MAX_VALUE;

		for (double offsetX = -around; offsetX <= around; offsetX += Math.max(1.0, around / 2)) {
			for (double offsetZ = -around; offsetZ <= around; offsetZ += Math.max(1.0, around / 2)) {
				lowest = Math.min(lowest, ground(x + offsetX, z + offsetZ));
			}
		}

		return lowest;
	}

	private double highestGround(Room room) {
		double highest = -Double.MAX_VALUE;

		for (int i = 0; i < 9; i++) {
			highest = Math.max(highest, ground(room.x + (i / 3 - 1) * GRID, room.z + (i % 3 - 1) * GRID));
		}

		return highest;
	}

	// Rooms

	private void makeRooms() {
		int count = Math.clamp(Math.round(1.1 + (reach - 11) * 0.14 + random.nextGaussian() * 0.8), 1, 9);
		double turn = between(0, Math.PI);
		double narrow = between(0.55, 0.95);
		double biggest = (5.2 + reach * 0.19) * between(0.85, 1.2);

		for (int i = 0; i < count; i++) {
			boolean isFirst = rooms.isEmpty();
			double size = isFirst ? biggest : biggest * between(0.45, 0.9);

			for (int attempt = 0; attempt < 30; attempt++) {
				double angle = between(0, 2 * Math.PI);
				double far = isFirst ? between(0, 0.3) * reach : Math.sqrt(random.nextDouble()) * Math.max(0, reach - size);
				double along = far * Math.cos(angle);
				double across = far * Math.sin(angle) * narrow;
				double x = middleX + along * Math.cos(turn) - across * Math.sin(turn);
				double z = middleZ + along * Math.sin(turn) + across * Math.cos(turn);

				// Only tunnels lead out of the grove.
				if (land.grove((int) Math.round(x), (int) Math.round(z)) != grove) {
					continue;
				}

				double high = (4.5 + size * between(0.35, 0.65)) * (random.nextInt(8) == 0 ? 1.5 : 1.0);
				double highestFloor = lowestGround(x, z, size + 2) - COVER - high - between(1, 4);
				double floor = highestFloor;

				if (!isFirst) {
					Room first = rooms.get(0);
					double apart = Math.hypot(x - first.x, z - first.z);
					floor = first.floor(first.x, first.z) + between(-0.95, 0.3) * Math.min(apart, 34);
				} else if (look == CaveLook.HIDDEN) {
					floor -= between(0, 14);
				}

				Pocket pocket = random.nextInt(5) < 2 ? nearestPocket(x, z, floor, size + 14) : null;
				floor = Math.min(highestFloor, pocket != null && !isFirst ? pocket.floor + between(-2, 2) : floor);

				if (floor >= LOWEST_FLOOR && hasRoom(x, z, floor, size, high) && !isCavern(x, z, floor, size, high)) {
					rooms.add(room(x, z, floor, size, high));
					break;
				}
			}
		}

		if (rooms.isEmpty()) {
			// The land is low here, so it lies as high as it can.
			double high = 6.0;
			double floor = Math.max(LOWEST_FLOOR, lowestGround(middleX, middleZ, 7) - COVER - high - 1);

			if (!isCavern(middleX, middleZ, floor, 5.0, high)) {
				rooms.add(room(middleX, middleZ, floor, 5.0, high));
			}
		}
	}

	private boolean hasRoom(double x, double z, double floor, double size, double high) {
		for (Room other : rooms) {
			double apart = Math.hypot(x - other.x, z - other.z);
			double otherFloor = other.floor(other.x, other.z);

			if (apart < 0.95 * (size + other.size) + 3 && floor + high + 5 > otherFloor && floor < otherFloor + other.high + 5) {
				return false;
			}
		}

		return true;
	}

	/** Whether the land already has a large hole there, in which nothing would be left of a room. */
	private boolean isCavern(double x, double z, double floor, double size, double high) {
		int holes = 0;

		for (int i = 0; i < 75; i++) {
			double atX = x + (i / 15 - 2) * 0.4 * size;
			double atZ = z + (i / 3 % 5 - 2) * 0.4 * size;
			holes += isRock((int) Math.round(atX), (int) Math.round(floor + (i % 3 + 0.5) / 3 * high), (int) Math.round(atZ)) ? 0 : 1;
		}

		return holes > 30;
	}

	private Room room(double x, double z, double floor, double size, double high) {
		List<Lobe> lobes = new ArrayList<>();
		List<Lobe> ledges = new ArrayList<>();
		double wide = size * between(0.6, 0.85);
		lobes.add(new Lobe(x, z, floor, wide, wide * between(0.6, 0.95), between(0, Math.PI), high));
		int more = 1 + random.nextInt(3) + (size > 9 ? 1 : 0);
		double angle = between(0, 2 * Math.PI);

		for (int i = 0; i < more; i++) {
			angle += between(0.9, 2.6);
			double far = size * between(0.4, 0.75);
			wide = size * between(0.35, 0.65);
			lobes.add(new Lobe(x + far * Math.cos(angle), z + far * Math.sin(angle), Math.max(LOWEST_FLOOR, floor + between(-0.28, 0.28) * size),
					wide, wide * between(0.6, 1.0), between(0, Math.PI), high * between(0.55, 1.05)));
		}

		if (size > 6.5 && random.nextInt(3) > 0) {
			angle = between(0, 2 * Math.PI);
			wide = between(2.2, 2.6 + size * 0.14);
			ledges.add(new Lobe(x + size * 0.85 * Math.cos(angle), z + size * 0.85 * Math.sin(angle), floor + between(2.5, high * 0.5), wide, wide * between(0.6, 1.0), angle, between(3, 4)));
		}

		return new Room(x, z, size, high, lobes, ledges);
	}

	// Caves of the land

	private List<Pocket> findPockets() {
		List<Pocket> found = new ArrayList<>();
		Map<Integer, List<Integer>> places = new HashMap<>();

		for (int i = 1; i < gridSize - 1; i++) {
			for (int j = 1; j < gridSize - 1; j++) {
				byte[] column = column(i, j);

				for (int y = -1 - CaveLand.BOTTOM; y < column.length - COVER; y++) {
					if (column[y] != CaveLand.AIR || column[y - 1] != CaveLand.ROCK) {
						continue;
					}

					int top = y;

					while (top < column.length && column[top] == CaveLand.AIR) {
						top++;
					}

					if (top - y >= 3 && top < column.length - COVER && column[top] == CaveLand.ROCK) {
						places.computeIfAbsent(i * gridSize + j, key -> new ArrayList<>()).add(found.size());
						found.add(new Pocket(gridX + i * GRID, gridZ + j * GRID, y + CaveLand.BOTTOM, 0));
					}

					y = top;
				}
			}
		}

		boolean[] seen = new boolean[found.size()];

		for (int start = 0; start < seen.length; start++) {
			if (seen[start]) {
				continue;
			}

			List<Integer> cave = new ArrayList<>(List.of(start));
			seen[start] = true;

			for (int i = 0; i < cave.size(); i++) {
				Pocket pocket = found.get(cave.get(i));
				int place = (pocket.x - gridX) / GRID * gridSize + (pocket.z - gridZ) / GRID;

				for (int side : new int[] {-gridSize, -1, 1, gridSize}) {
					for (int next : places.getOrDefault(place + side, List.of())) {
						if (!seen[next] && Math.abs(found.get(next).floor - pocket.floor) <= GRID) {
							seen[next] = true;
							cave.add(next);
						}
					}
				}
			}

			cave.forEach(index -> found.set(index, new Pocket(found.get(index).x, found.get(index).z, found.get(index).floor, cave.size())));
		}

		return found;
	}

	private static boolean hasAir(byte[] column, int from, int to) {
		for (int y = Math.max(0, from); y < Math.min(column.length - COVER, to); y++) {
			if (column[y] == CaveLand.AIR) {
				return true;
			}
		}

		return false;
	}

	private Pocket nearestPocket(double x, double z, double floor, double around) {
		return pockets.stream().filter(pocket -> pocket.size > 1 && Math.hypot(pocket.x - x, pocket.z - z) < around && Math.abs(pocket.floor - floor) < 30)
				.min(Comparator.comparingDouble(pocket -> Math.hypot(pocket.x - x, pocket.z - z) + Math.abs(pocket.floor - floor))).orElse(null);
	}

	/** If one can stand there and no water is near, looked at more closely than on the grid. */
	private boolean isDry(Pocket pocket) {
		int open = 0;

		for (int i = 0; i < 4; i++) {
			byte[] column = land.column(pocket.x + SIDES[i][0] * 3, pocket.z + SIDES[i][2] * 3);
			int floor = pocket.floor - CaveLand.BOTTOM;

			for (int y = floor - 4; y < Math.min(floor + 5, column.length); y++) {
				if (y >= 0 && column[y] == CaveLand.FLUID) {
					return false;
				}
			}

			open += hasAir(column, floor - 1, floor + 3) ? 1 : 0;
		}

		return open > 0;
	}

	// Tunnels

	private void joinRooms() {
		List<Room> done = new ArrayList<>(List.of(rooms.get(0)));
		List<Room> left = new ArrayList<>(rooms.subList(1, rooms.size()));

		while (!left.isEmpty()) {
			Room from = null;
			Room to = null;

			for (Room one : done) {
				for (Room other : left) {
					if (from == null || cost(one, other) < cost(from, to)) {
						from = one;
						to = other;
					}
				}
			}

			ways.add(way(from, to));
			done.add(to);
			left.remove(to);
		}

		// A few more, so that one can go in a circle.
		for (int i = 0; i < rooms.size(); i++) {
			for (int j = i + 1; j < rooms.size(); j++) {
				if (ways.size() < rooms.size() * 1.4 && cost(rooms.get(i), rooms.get(j)) < 50 && random.nextInt(3) == 0) {
					Way way = way(rooms.get(i), rooms.get(j));

					if (clashes(way) == 0) {
						ways.add(way);
					}
				}
			}
		}
	}

	private static double cost(Room from, Room to) {
		return Math.hypot(from.x - to.x, from.z - to.z) + 1.6 * Math.abs(from.floor(from.x, from.z) - to.floor(to.x, to.z));
	}

	private Way way(Room from, Room to) {
		return bestWay(from.x, from.z, from.floor(from.x, from.z), from, to.x, to.z, to.floor(to.x, to.z), to, between(1.7, 2.6));
	}

	private Way bestWay(double x, double z, double floor, Room from, double toX, double toZ, double toFloor, Room to, double wide) {
		Way best = null;
		int fewest = Integer.MAX_VALUE;

		for (int attempt = 0; attempt < 14 && fewest > 0; attempt++) {
			Way way = trace(x, z, floor, from, toX, toZ, toFloor, to, wide);
			int clashes = clashes(way);

			if (clashes < fewest) {
				fewest = clashes;
				best = way;
			}
		}

		return best;
	}

	/** Winds from one place to another, and makes a detour where it would be too steep. */
	private Way trace(double x, double z, double floor, Room from, double toX, double toZ, double toFloor, Room to, double wide) {
		double inside = (from == null ? 2 : from.size * 0.8) + (to == null ? 2 : to.size * 0.8);
		double needed = Math.abs(toFloor - floor) / SLOPE + inside;
		double side = random.nextBoolean() ? 1 : -1;
		double heading = Math.atan2(toZ - z, toX - x) + side * between(0.2, 1.0);
		double salt = between(0, 1000);
		List<double[]> points = new ArrayList<>();
		double atX = x;
		double atZ = z;

		for (int i = 0; i < 260; i++) {
			points.add(new double[] {atX, atZ});
			double distance = Math.hypot(toX - atX, toZ - atZ);

			if (distance < 1.0) {
				break;
			}

			double slack = Math.max(0, needed - i - 1.1 * distance);
			double away = slack <= 0 ? 0 : Math.min(1.9, 1.5 * Math.sqrt(slack / (distance + 5)));
			double wander = distance < 7 && slack <= 0 ? 0 : 0.9 * noise.at(salt, i, 13) + 0.6 * noise.at(i, salt, 5);
			double turn = wrap(Math.atan2(toZ - atZ, toX - atX) + side * away + wander - heading);
			double most = distance < 6 && slack <= 0 ? 0.9 : 0.2;
			heading += Math.clamp(turn, -most, most);
			atX += Math.cos(heading);
			atZ += Math.sin(heading);
		}

		Way way = new Way(points.size());
		int first = 0;
		int last = way.length() - 1;

		for (int i = 0; i < way.length(); i++) {
			way.x[i] = points.get(i)[0];
			way.z[i] = points.get(i)[1];
		}

		// In the rooms it has the same floor as they.
		while (first < last && from != null && from.outside(way.x[first], way.z[first]) < 0.9) {
			way.floor[first] = from.floor(way.x[first], way.z[first]);
			first++;
		}

		while (last > first && to != null && to.outside(way.x[last], way.z[last]) < 0.9) {
			way.floor[last] = to.floor(way.x[last], way.z[last]);
			last--;
		}

		double start = first == 0 ? floor : way.floor[first - 1];
		double end = last == way.length() - 1 ? toFloor : way.floor[last + 1];

		for (int i = 0; i < way.length(); i++) {
			if (i >= first && i <= last) {
				double part = last == first ? 0.5 : (i - first) / (double) (last - first);
				double free = Math.min(1, Math.min(i - first, last - i) / 9.0);
				way.floor[i] = start + (end - start) * part + free * 1.3 * noise.at(salt + 300, i, 15);
			}

			way.wide[i] = Math.clamp(wide * (1 + 0.75 * noise.at(salt + 500, i, 10)), 1.35, 4.2);
			way.high[i] = Math.max(3.0, 2.4 + 0.9 * way.wide[i] + 2.4 * noise.at(salt + 700, i, 12));
		}

		return way;
	}

	private static double wrap(double angle) {
		return angle - 2 * Math.PI * Math.round(angle / (2 * Math.PI));
	}

	/** How often it would cut into the floor of something else, or the other way round. */
	private int clashes(Way way) {
		int clashes = 0;

		for (int i = 0; i < way.length(); i++) {
			if (Math.max(Math.abs(way.x[i] - middleX), Math.abs(way.z[i] - middleZ)) > furthest - 12 || way.floor[i] < 0 || way.floor[i] + way.high[i] > ground(way.x[i], way.z[i]) - COVER + 1 && way.openness == 0) {
				clashes++;
			}

			for (int j = i + 12; j < way.length(); j++) {
				clashes += cuts(way, i, way, j) ? 1 : 0;
			}

			for (Way other : ways) {
				for (int j = 0; j < other.length(); j += 2) {
					clashes += cuts(way, i, other, j) ? 1 : 0;
				}
			}

			for (Room room : rooms) {
				if (room.isAt(way.x[i], way.z[i])) {
					double apart = way.floor[i] - room.floor(way.x[i], way.z[i]);
					clashes += Math.abs(apart) > 1.5 && apart < room.high + 2 && apart > -way.high[i] - 2 ? 1 : 0;
				}
			}
		}

		return clashes;
	}

	private static boolean cuts(Way one, int i, Way other, int j) {
		double apart = Math.abs(one.floor[i] - other.floor[j]);
		return apart > 1.5 && apart < Math.max(one.high[i], other.high[j]) + 2 && isWithin(one.x[i] - other.x[j], one.z[i] - other.z[j], one.wide[i] + other.wide[j] + 0.5);
	}

	/** Whether the distance is less than this. To work it out exactly takes long, and is only needed if it is very near to that. */
	private static boolean isWithin(double x, double z, double distance) {
		double square = x * x + z * z;
		return square < distance * distance * (1 + 1.0E-9) && Math.hypot(x, z) < distance;
	}

	private void joinCaves() {
		int wanted = reach < 17 ? 1 + random.nextInt(2) : reach < 36 ? 2 + random.nextInt(2) : 3 + random.nextInt(3);
		int enough = wanted;
		List<Pocket> pockets = new ArrayList<>(this.pockets);

		for (int i = 0; i < 12 && joined.size() < wanted && !pockets.isEmpty(); i++) {
			Pocket best = null;
			double lowest = Double.MAX_VALUE;
			double[] from = null;
			Room room = null;

			for (Pocket pocket : pockets) {
				double badness = 2 * Math.max(0, WIDE - pocket.size);

				for (Room one : rooms) {
					double cost = badness + Math.hypot(one.x - pocket.x, one.z - pocket.z) - one.size + 1.7 * Math.abs(one.floor(one.x, one.z) - pocket.floor);

					if (cost < lowest) {
						lowest = cost;
						best = pocket;
						room = one;
						from = new double[] {one.x, one.z, one.floor(one.x, one.z)};
					}
				}

				for (Way way : ways) {
					for (int j = way.length() / 4; j < way.length() * 3 / 4; j += 4) {
						double cost = badness + 6 + Math.hypot(way.x[j] - pocket.x, way.z[j] - pocket.z) + 1.7 * Math.abs(way.floor[j] - pocket.floor);

						if (cost < lowest && way.openness == 0) {
							lowest = cost;
							best = pocket;
							room = null;
							from = new double[] {way.x[j], way.z[j], way.floor[j]};
						}
					}
				}
			}

			Pocket pocket = best;
			pockets.remove(pocket);

			if (lowest > (joined.size() < enough ? 105 : 60)) {
				break;
			}

			if (!isDry(pocket)) {
				continue;
			}

			Way way = bestWay(from[0], from[1], from[2], room, pocket.x, pocket.z, pocket.floor, null, between(1.6, 2.5));

			if (way.length() < 250 && clashes(way) < 3) {
				ways.add(way);
				joined.add(pocket);
				// Such a small one is soon at its end, so there is another one besides it.
				wanted += pocket.size < WIDE && wanted < enough + 2 ? 1 : 0;
				pockets.removeIf(other -> Math.hypot(other.x - pocket.x, other.z - pocket.z) < 18 + reach * 0.3);
			}
		}
	}

	/** Tunnels that lead nowhere. */
	private void branch() {
		int count = (int) Math.round(reach / 13 * between(0, 1.6));

		for (int i = 0; i < count && !ways.isEmpty(); i++) {
			Way from = ways.get(random.nextInt(ways.size()));
			int at = from.length() / 4 + random.nextInt(from.length() / 2 + 1);
			double angle = between(0, 2 * Math.PI);
			double far = between(9, 20);
			double floor = from.floor[at];
			double toFloor = Math.max(1, floor + between(-0.45, 0.3) * far);
			double toX = from.x[at] + far * Math.cos(angle);
			double toZ = from.z[at] + far * Math.sin(angle);
			double wide = between(1.5, 2.2);

			if (from.openness > 0 || toFloor + 9 > lowestGround(toX, toZ, 4) - COVER || Math.hypot(toX - middleX, toZ - middleZ) > reach + 10) {
				continue;
			}

			Way way = bestWay(from.x[at], from.z[at], floor, null, toX, toZ, toFloor, null, wide);

			if (clashes(way) == 0) {
				for (int j = way.length() / 2; j < way.length(); j++) {
					way.wide[j] = Math.max(1.2, way.wide[j] * (1.4 - 0.8 * j / way.length()));
				}

				ways.add(way);
			}
		}
	}

	/** A way from the grass down into the first room. Where the ground above it is thin, it is gone. */
	private void open() {
		Room room = rooms.get(0);
		double floor = room.floor(room.x, room.z);
		double openness = random.nextInt(5) < 2 ? between(2.5, 3.5) : between(5, 9);
		Way best = null;
		double least = Double.MAX_VALUE;

		for (int i = 0; i < 48; i++) {
			double angle = between(0, 2 * Math.PI);
			double far = room.size + between(5, 30);
			int x = (int) Math.round(room.x + far * Math.cos(angle));
			int z = (int) Math.round(room.z + far * Math.sin(angle));
			double ground = ground(x, z);
			// It doesn't have to be straight, but not much longer than it is steep.
			double bad = Math.abs((ground - floor) / SLOPE + room.size * 0.8 - far) + between(0, 4);

			if (bad < least && ground - floor > 5 && land.grove(x, z) == grove && isMeadow(x, z)) {
				Way way = bestWay(x, z, ground(land.column(x, z)), null, room.x, room.z, floor, room, between(2.3, 3.2));

				if (way.length() < 100 && isBelowMeadow(way, openness)) {
					least = bad;
					best = way;
					showX = x;
					showZ = z;
				}
			}
		}

		if (best == null) {
			look = CaveLook.HIDDEN;
			return;
		}

		best.openness = openness;

		for (int i = 0; i < best.length(); i++) {
			double near = Math.max(0, 1 - i / 14.0);
			best.wide[i] += 1.1 * near;
			best.high[i] += 1.5 * near;
		}

		ways.add(best);
	}

	/** No water above it where it has no roof. */
	private boolean isBelowMeadow(Way way, double openness) {
		for (int i = 0; i < way.length(); i += 5) {
			if (ground(way.x[i], way.z[i]) - way.floor[i] - way.high[i] > openness + 4) {
				continue;
			}

			for (int side = 0; side < 4; side++) {
				byte[] column = land.column((int) way.x[i] + SIDES[side][0] * 5, (int) way.z[i] + SIDES[side][2] * 5);

				if (column.length == 0 || column[column.length - 1] != CaveLand.ROCK) {
					return false;
				}
			}
		}

		return true;
	}

	/** No water, and no cliff right beside it. */
	private boolean isMeadow(int x, int z) {
		int highest = Integer.MIN_VALUE;
		int lowest = Integer.MAX_VALUE;

		for (int i = 0; i < 9; i++) {
			byte[] column = land.column(x + (i / 3 - 1) * 3, z + (i % 3 - 1) * 3);
			highest = Math.max(highest, column.length);
			lowest = Math.min(lowest, column.length);

			if (highest - lowest > 5 || column.length == 0 || column[column.length - 1] != CaveLand.ROCK) {
				return false;
			}
		}

		return true;
	}

	// Blocks

	private void measure() {
		double lowX = Double.MAX_VALUE;
		double lowY = Double.MAX_VALUE;
		double lowZ = Double.MAX_VALUE;
		double highX = -Double.MAX_VALUE;
		double highY = -Double.MAX_VALUE;
		double highZ = -Double.MAX_VALUE;

		for (Room room : rooms) {
			for (int i = 0; i < room.lobes.size() + room.ledges.size(); i++) {
				Lobe lobe = i < room.lobes.size() ? room.lobes.get(i) : room.ledges.get(i - room.lobes.size());
				double around = Math.max(lobe.wide, lobe.deep) + 4;
				lowX = Math.min(lowX, lobe.x - around);
				lowY = Math.min(lowY, lobe.floor - 11);
				lowZ = Math.min(lowZ, lobe.z - around);
				highX = Math.max(highX, lobe.x + around);
				highY = Math.max(highY, lobe.floor + lobe.high + 9);
				highZ = Math.max(highZ, lobe.z + around);
			}
		}

		for (Way way : ways) {
			for (int i = 0; i < way.length(); i++) {
				double around = way.wide[i] + 3;
				lowX = Math.min(lowX, way.x[i] - around);
				lowY = Math.min(lowY, way.floor[i] - 5);
				lowZ = Math.min(lowZ, way.z[i] - around);
				highX = Math.max(highX, way.x[i] + around);
				highY = Math.max(highY, way.floor[i] + way.high[i] + 4 + way.openness);
				highZ = Math.max(highZ, way.z[i] + around);
			}
		}

		if (look == CaveLook.SPIKE) {
			highY = Math.max(highY, highestGround(rooms.get(0)) + 2);
		}

		minX = Math.max(middleX - furthest, (int) Math.floor(lowX));
		minY = Math.max(CaveLand.BOTTOM + 4, (int) Math.floor(lowY));
		minZ = Math.max(middleZ - furthest, (int) Math.floor(lowZ));
		sizeX = Math.min(middleX + furthest, (int) Math.ceil(highX)) - minX + 1;
		sizeY = (int) Math.ceil(highY) - minY + 1;
		sizeZ = Math.min(middleZ + furthest, (int) Math.ceil(highZ)) - minZ + 1;
		cells = new byte[sizeX * sizeY * sizeZ];
		above = new double[sizeX * sizeZ];
		Arrays.fill(above, Double.NaN);
	}

	private int cell(int x, int y, int z) {
		return ((x - minX) * sizeZ + z - minZ) * sizeY + y - minY;
	}

	private boolean isInside(int x, int y, int z) {
		return x >= minX && y >= minY && z >= minZ && x < minX + sizeX && y < minY + sizeY && z < minZ + sizeZ;
	}

	private byte get(int x, int y, int z) {
		return isInside(x, y, z) ? cells[cell(x, y, z)] : CaveModel.LAND;
	}

	private void set(int x, int y, int z, byte kind) {
		if (isInside(x, y, z)) {
			cells[cell(x, y, z)] = kind;
		}
	}

	private boolean isAir(int x, int y, int z) {
		byte kind = get(x, y, z);
		return kind == CaveModel.AIR || kind == CaveModel.OPEN;
	}

	/** Every floor of the cave goes up and down with it, so nothing has a step where it meets something else. */
	private double bumps(int x, int z) {
		return 1.9 * noise.at(x, z, 12) + 0.7 * noise.at(x, z, 5.3);
	}

	private double roughness(int x, int y, int z) {
		return 2.7 * noise.at(x, y * 1.25, z, 9) + 1.3 * noise.at(x, y, z, 4.1);
	}

	private void carve() {
		for (Room room : rooms) {
			for (Lobe lobe : room.lobes) {
				carve(lobe, room);
			}

			for (Lobe ledge : room.ledges) {
				carve(ledge, null);
			}

			stand(room);
		}

		for (Room room : rooms) {
			if (room.size > 6 && random.nextInt(3) == 0) {
				crack(room, random.nextBoolean());
			}
		}

		for (Way way : ways) {
			for (int from = 0; from < way.length() - 1; from += 12) {
				carve(way, from, Math.min(way.length() - 1, from + 12));
			}
		}

		for (Way way : ways) {
			clear(way);
		}
	}

	/** @param room which has the same floor everywhere, or null if this part has one of its own */
	private void carve(Lobe lobe, Room room) {
		double size = lobe.size();
		double rough = Math.min(1.0, 0.25 + size / 9);
		double around = Math.max(lobe.wide, lobe.deep) + 3.5;
		double middle = lobe.floor + 0.32 * lobe.high;
		double half = 0.68 * lobe.high;

		for (int x = (int) Math.floor(lobe.x - around); x <= lobe.x + around; x++) {
			for (int z = (int) Math.floor(lobe.z - around); z <= lobe.z + around; z++) {
				double outside = lobe.outside(x + 2.4 * noise.at(x, z, 13), z + 2.4 * noise.at(z, x, 11));

				if ((outside - 1) * size > 4) {
					continue;
				}

				double floor = (room == null ? lobe.floor : room.floor(x, z)) + bumps(x, z) + 1.4 * Math.pow(Math.min(1.1, outside), 4);
				double highest = ground(x, z) - COVER;

				for (int y = (int) Math.ceil(floor); y <= Math.min(highest, lobe.floor + lobe.high + 4); y++) {
					double up = (y - middle) / half;
					double away = (Math.sqrt(outside * outside + up * up) - 1) * size;

					if (away < 4 * rough && (away < -4 * rough || away + rough * roughness(x, y, z) < 0)) {
						set(x, y, z, CaveModel.AIR);
					}
				}
			}
		}
	}

	/** Pillars from the floor to the roof, and smaller ones that don't reach it. */
	private void stand(Room room) {
		int count = room.size < 7 ? 0 : random.nextInt(2 + (int) (room.size / 4));

		for (int i = 0; i < count; i++) {
			double angle = between(0, 2 * Math.PI);
			double far = room.size * between(0.35, 0.85);
			double x = room.x + far * Math.cos(angle);
			double z = room.z + far * Math.sin(angle);
			double thick = between(0.9, 1.5 + room.size * 0.07);
			double floor = room.floor(x, z);
			boolean isBroken = random.nextInt(3) == 0;
			double leanX = between(-0.15, 0.15);
			double leanZ = between(-0.15, 0.15);

			for (int y = (int) floor - 3; y < floor + room.high + 4; y++) {
				double part = (y - floor) / room.high;
				double wide = isBroken ? thick * 1.4 * (1 - part / 0.45) : thick * (0.75 + 1.6 * (part - 0.5) * (part - 0.5) * 2);
				double middleX = x + leanX * (y - floor);
				double middleZ = z + leanZ * (y - floor);

				for (int atX = (int) (middleX - 5); atX <= middleX + 5; atX++) {
					for (int atZ = (int) (middleZ - 5); atZ <= middleZ + 5; atZ++) {
						if (Math.hypot(atX - middleX, atZ - middleZ) + 0.8 * noise.at(atX, y, atZ, 3.3) < wide) {
							set(atX, y, atZ, CaveModel.LAND);
						}
					}
				}
			}
		}
	}

	/** A narrow gap, which goes up into the roof or down into the floor. One can walk out of it at one end. */
	private void crack(Room room, boolean isDown) {
		double angle = between(0, 2 * Math.PI);
		double length = room.size * between(1.0, 1.7);
		double startX = room.x + between(-0.3, 0.3) * room.size - Math.cos(angle) * length / 2;
		double startZ = room.z + between(-0.3, 0.3) * room.size - Math.sin(angle) * length / 2;
		double deep = between(4, 8);
		List<double[]> points = new ArrayList<>();

		for (double along = 0; along < length; along += 0.5) {
			double aside = 2.2 * noise.at(startX + along, startZ, 7);
			double x = startX + along * Math.cos(angle) - aside * Math.sin(angle);
			double z = startZ + along * Math.sin(angle) + aside * Math.cos(angle);

			if (isDown && nearestWay(x, room.floor(x, z), z) < 3.5) {
				return;
			}

			points.add(new double[] {x, z, isDown ? Math.min(along * 0.75, deep) : deep * Math.sin(Math.PI * along / length), 0.5 + 0.8 * Math.sin(Math.PI * along / length)});
		}

		for (double[] point : points) {
			for (int x = (int) Math.floor(point[0] - 2); x <= point[0] + 2; x++) {
				for (int z = (int) Math.floor(point[1] - 2); z <= point[1] + 2; z++) {
					if (Math.hypot(x - point[0], z - point[1]) > point[3]) {
						continue;
					}

					double floor = room.floor(x, z) + bumps(x, z);
					double from = isDown ? floor - point[2] : floor + room.high * 0.5;
					double to = isDown ? floor + 2 : Math.min(ground(x, z) - COVER - 1, floor + room.high + point[2]);

					for (int y = (int) Math.ceil(from); y <= to; y++) {
						set(x, y, z, CaveModel.AIR);
					}
				}
			}
		}
	}

	/** One piece of a tunnel, which is short enough not to lie above itself. */
	private void carve(Way way, int from, int to) {
		double lowX = Double.MAX_VALUE;
		double lowZ = Double.MAX_VALUE;
		double highX = -Double.MAX_VALUE;
		double highZ = -Double.MAX_VALUE;

		for (int i = from; i <= to; i++) {
			lowX = Math.min(lowX, way.x[i] - way.wide[i] - 2.5);
			lowZ = Math.min(lowZ, way.z[i] - way.wide[i] - 2.5);
			highX = Math.max(highX, way.x[i] + way.wide[i] + 2.5);
			highZ = Math.max(highZ, way.z[i] + way.wide[i] + 2.5);
		}

		for (int x = (int) Math.floor(lowX); x <= highX; x++) {
			for (int z = (int) Math.floor(lowZ); z <= highZ; z++) {
				double nearest = Double.MAX_VALUE;
				double place = 0;

				for (int i = from; i < to; i++) {
					double stepX = way.x[i + 1] - way.x[i];
					double stepZ = way.z[i + 1] - way.z[i];
					double along = Math.clamp(((x - way.x[i]) * stepX + (z - way.z[i]) * stepZ) / (stepX * stepX + stepZ * stepZ + 1.0E-9), 0, 1);
					double awayX = x - way.x[i] - along * stepX;
					double awayZ = z - way.z[i] - along * stepZ;

					if (isWithin(awayX, awayZ, nearest)) {
						nearest = Math.hypot(awayX, awayZ);
						place = i + along;
					}
				}

				int i = Math.min((int) place, way.length() - 2);
				double part = place - i;
				double wide = way.wide[i] + part * (way.wide[i + 1] - way.wide[i]);

				if (nearest > wide + 2.5) {
					continue;
				}

				double high = way.high[i] + part * (way.high[i + 1] - way.high[i]);
				double base = way.floor[i] + part * (way.floor[i + 1] - way.floor[i]);
				double floor = base + steadyBumps(way, i, x, z) + 0.9 * Math.pow(Math.min(1.2, nearest / wide), 3);
				double ground = ground(x, z);
				double middle = base + 0.38 * high;
				double half = 0.62 * high;
				double rough = Math.min(0.55, 0.16 * wide);
				int top = Integer.MIN_VALUE;

				for (int y = (int) Math.ceil(floor); y <= base + high + 3; y++) {
					double up = (y - middle) / half;
					double away = (Math.sqrt(nearest * nearest / (wide * wide) + up * up) - 1) * wide;

					if ((way.openness > 0 || y <= ground - COVER) && away < 6 * rough && away + rough * roughness(x, y, z) < 0) {
						set(x, y, z, way.openness > 0 ? CaveModel.OPEN : CaveModel.AIR);
						top = y;
					}
				}

				if (way.openness > 0 && top != Integer.MIN_VALUE && ground - top < way.openness + 1.6 * noise.at(x, z, 6)) {
					for (int y = top + 1; y < ground + 3; y++) {
						set(x, y, z, CaveModel.OPEN);
					}
				}
			}
		}
	}

	/** The bumps of the floor, but not where it is steep already or right where somebody comes in from the grass. */
	private double steadyBumps(Way way, int i, int x, int z) {
		int before = Math.max(0, i - 3);
		int after = Math.min(way.length() - 1, i + 3);
		double slope = Math.abs(way.floor[after] - way.floor[before]) / Math.max(1, after - before);
		double start = way.openness > 0 ? Math.min(1, i / 8.0) : 1;
		return bumps(x, z) * start * Math.clamp(1.25 - slope, 0.35, 1);
	}

	/** Makes sure that somebody fits through it from one end to the other, with steps that one can climb. */
	private void clear(Way way) {
		for (int i = 0; i < way.length(); i++) {
			int x = (int) Math.round(way.x[i]);
			int z = (int) Math.round(way.z[i]);
			double floor = way.floor[i] + steadyBumps(way, i, x, z);

			for (int offsetX = -1; offsetX <= 1; offsetX++) {
				for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
					if (Math.hypot(x + offsetX - way.x[i], z + offsetZ - way.z[i]) < 1.15) {
						int lowest = (int) Math.ceil(floor);

						for (int y = lowest; y < lowest + 3; y++) {
							if (!isAir(x + offsetX, y, z + offsetZ)) {
								set(x + offsetX, y, z + offsetZ, way.openness > 0 ? CaveModel.OPEN : CaveModel.AIR);
							}
						}

						// Where the land has a hole there, it goes on over loose rock.
						for (int y = lowest - 2 - (int) (2.5 * Math.abs(noise.at(x + offsetX, z + offsetZ, 3))); y < lowest && way.openness == 0; y++) {
							if (get(x + offsetX, y, z + offsetZ) == CaveModel.LAND) {
								set(x + offsetX, y, z + offsetZ, CaveModel.ROCK);
							}
						}
					}
				}
			}
		}
	}

	/** Takes away rocks that hang in the air and holes that lead nowhere. Says if one can walk to all rooms and out of all tunnels. */
	private boolean clean() {
		CaveRuns runs = new CaveRuns(cells, sizeX, sizeY, sizeZ);

		if (runs.keepBiggestHole() < 250) {
			return false;
		}

		runs.dropLoose();
		return findStart() && isWalkable();
	}

	/** A place to stand near the middle of the first room. */
	private boolean findStart() {
		Room room = rooms.get(0);

		for (int i = 0; i < 81; i++) {
			int spread = i * 50 % 81;
			int x = (int) Math.round(room.x) + spread / 9 - 4;
			int z = (int) Math.round(room.z) + spread % 9 - 4;
			int y = (int) Math.round(room.floor(x, z) + bumps(x, z)) + 1;

			if (isAir(x, y, z) && isAir(x, y + 1, z)) {
				start = new int[] {x, floorBelow(x, y, z), z};
				return true;
			}
		}

		return false;
	}

	private boolean isHollow(int cell) {
		return isHollow(cells[cell]);
	}

	static boolean isHollow(byte kind) {
		return kind == CaveModel.AIR || kind == CaveModel.OPEN;
	}

	private int floorBelow(int x, int y, int z) {
		while (y > minY && isAir(x, y - 1, z)) {
			y--;
		}

		return y;
	}

	private boolean isWalkable() {
		boolean[] reached = new boolean[cells.length];
		ArrayDeque<int[]> open = new ArrayDeque<>();
		open.add(start);
		reached[cell(start[0], start[1], start[2])] = true;

		while (!open.isEmpty()) {
			int[] at = open.poll();

			for (int side = 0; side < 4; side++) {
				int x = at[0] + SIDES[side][0];
				int z = at[2] + SIDES[side][2];

				for (int y = at[1] - 1; y <= at[1] + 1; y++) {
					if (isAir(x, y, z) && isAir(x, y + 1, z) && !isAir(x, y - 1, z) && (y <= at[1] || isAir(at[0], at[1] + 2, at[2])) && (y >= at[1] || isAir(x, y + 2, z)) && !reached[cell(x, y, z)]) {
						reached[cell(x, y, z)] = true;
						open.add(new int[] {x, y, z});
					}
				}
			}
		}

		for (Way way : ways) {
			for (int i : new int[] {0, way.length() - 1}) {
				int x = (int) Math.round(way.x[i]);
				int z = (int) Math.round(way.z[i]);
				int y = (int) Math.ceil(way.floor[i]) + 1;
				boolean isThere = false;

				for (int j = 0; j < 9; j++) {
					for (int offset = -3; offset <= 3; offset++) {
						int atX = x + j / 3 - 1;
						int atZ = z + j % 3 - 1;
						isThere |= isAir(atX, y + offset, atZ) && reached[cell(atX, y + offset, atZ)];
					}
				}

				if (!isThere) {
					return false;
				}
			}
		}

		return true;
	}

	// What lies in it

	private void furnish() {
		int[] hollows = new int[cells.length];
		int count = 0;

		for (int i = 0; i < cells.length; i++) {
			if (isHollow(i)) {
				hollows[count++] = i;
			}
		}

		for (Room room : rooms) {
			if (room.size > 5.5 && random.nextInt(5) < 2) {
				pool(room);
			}
		}

		decay(hollows, count);

		if (look == CaveLook.SPIKE) {
			raiseSpike();
		}

		grow();
		int walls = walls();
		List<int[]> veins = veins(hollows, count, walls);
		vines(hollows, count);
		patches(hollows, count, walls, veins);

		if (look == CaveLook.HIDDEN) {
			showX = start[0];
			showZ = start[2];
		}
	}

	/** How many blocks of rock one sees in the whole cave. */
	private int walls() {
		int walls = 0;
		boolean[] seen = new boolean[cells.length];

		for (int i = 0; i < cells.length; i++) {
			if (!isHollow(i)) {
				continue;
			}

			for (int[] side : SIDES) {
				int x = x(i) + side[0];
				int y = y(i) + side[1];
				int z = z(i) + side[2];

				if (isInside(x, y, z) && !isHollow(cell(x, y, z)) && !seen[cell(x, y, z)]) {
					seen[cell(x, y, z)] = true;
					walls++;
				}
			}
		}

		return walls;
	}

	/** The highest air of the cave in this column, or the lowest height there is. */
	private int roof(int x, int z) {
		int y = minY + sizeY - 1;

		while (y > minY && !isAir(x, y, z)) {
			y--;
		}

		return y;
	}

	private int x(int cell) {
		return minX + cell / sizeY / sizeZ;
	}

	private int y(int cell) {
		return minY + cell % sizeY;
	}

	private int z(int cell) {
		return minZ + cell / sizeY % sizeZ;
	}

	private boolean isSolid(int x, int y, int z) {
		byte kind = get(x, y, z);
		return kind != CaveModel.WATER && !CaveModel.isHollow(kind);
	}

	private double nearestWay(double x, double y, double z) {
		double nearest = Double.MAX_VALUE;

		for (Way way : ways) {
			for (int i = 0; i < way.length(); i++) {
				if (Math.abs(way.floor[i] - y) < 5 && isWithin(way.x[i] - x, way.z[i] - z, nearest)) {
					nearest = Math.hypot(way.x[i] - x, way.z[i] - z);
				}
			}
		}

		return nearest;
	}

	/** Water in a hollow of the floor, with rock all around it that holds it, whatever the land is like there. */
	private void pool(Room room) {
		for (int attempt = 0; attempt < 12; attempt++) {
			double far = between(0, 0.7) * room.size;
			double angle = between(0, 2 * Math.PI);
			int middleX = (int) Math.round(room.x + far * Math.cos(angle));
			int middleZ = (int) Math.round(room.z + far * Math.sin(angle));
			double size = between(1.6, 1.4 + room.size * 0.25);
			int start = (int) Math.ceil(room.floor(middleX, middleZ) + bumps(middleX, middleZ)) + 1;

			if (!isAir(middleX, start, middleZ) || nearestWay(middleX, start, middleZ) < size + 1.5) {
				continue;
			}

			List<int[]> columns = new ArrayList<>();
			int lowest = Integer.MAX_VALUE;
			int highest = Integer.MIN_VALUE;
			boolean isEven = true;

			for (int x = middleX - 6; x <= middleX + 6; x++) {
				for (int z = middleZ - 6; z <= middleZ + 6; z++) {
					double away = Math.hypot(x - middleX, z - middleZ) + 1.5 * noise.at(x, z, 4) - size;

					if (away < 1.3) {
						int floor = isAir(x, start, z) ? floorBelow(x, start, z) : Integer.MAX_VALUE;

						if (away < 0) {
							columns.add(new int[] {x, z, floor, away < -1.4 ? 2 : 1});
							isEven &= floor != Integer.MAX_VALUE;
							highest = Math.max(highest, floor);
						}

						lowest = Math.min(lowest, floor);
					}
				}
			}

			if (columns.size() < 4 || !isEven || highest > lowest + 2 || lowest - 4 < minY || reachesAir(columns, lowest)) {
				continue;
			}

			for (int[] column : columns) {
				for (int y = lowest - column[3]; y < column[2]; y++) {
					set(column[0], y, column[1], y < lowest ? CaveModel.WATER : CaveModel.AIR);
				}
			}

			for (int[] column : columns) {
				for (int y = lowest - column[3]; y < lowest; y++) {
					for (int side = 0; side < 6; side++) {
						if (side != 4 && get(column[0] + SIDES[side][0], y + SIDES[side][1], column[1] + SIDES[side][2]) == CaveModel.LAND) {
							set(column[0] + SIDES[side][0], y + SIDES[side][1], column[1] + SIDES[side][2], CaveModel.ROCK);
						}
					}
				}
			}

			return;
		}
	}

	/** If there is another part of the cave right below or beside it, where the water would run to. */
	private boolean reachesAir(List<int[]> columns, int level) {
		for (int[] column : columns) {
			for (int y = level - 4; y < level; y++) {
				for (int side = 0; side < 4; side++) {
					if (isAir(column[0], y, column[1]) || isAir(column[0] + SIDES[side][0], y, column[1] + SIDES[side][2])) {
						return true;
					}
				}
			}
		}

		return false;
	}

	/** Single rocks on the floors, and some that hang from the roofs. */
	private void decay(int[] hollows, int count) {
		for (int i = 0; i < count / 130; i++) {
			int cell = hollows[random.nextInt(count)];
			int x = x(cell);
			int z = z(cell);
			int floor = floorBelow(x, y(cell), z);
			int top = y(cell);

			while (isAir(x, top + 1, z)) {
				top++;
			}

			if (!isAir(x, y(cell), z) || top - floor < 4 || cells[cell] == CaveModel.OPEN || nearestWay(x, floor, z) < 2.3 || get(x, floor - 1, z) == CaveModel.WATER) {
				continue;
			}

			if (random.nextBoolean()) {
				set(x, floor, z, CaveModel.LAND);
			} else {
				for (int y = top; y > top - 1 - random.nextInt(2); y--) {
					set(x, y, z, CaveModel.LAND);
				}
			}
		}
	}

	/**
	 * Iron ferrite and thermite in the walls, mostly where one can see them.
	 *
	 * @return all of their blocks
	 */
	private List<int[]> veins(int[] hollows, int count, int walls) {
		List<int[]> others = new ArrayList<>();
		double size = Math.clamp((reach - 11) / 47, 0, 1);
		int thermite = Math.clamp(Math.round(0.9 + 3.4 * size + random.nextDouble()), 1, 5);

		for (int i = 0, attempt = 0; i < thermite && attempt < 400; attempt++) {
			i += vein(hollows[random.nextInt(count)], CaveModel.THERMITE, 4 + random.nextInt(6), others, 9) > 3 ? 1 : 0;
		}

		// What was planned says little about how big it has become with all its tunnels.
		double across = Math.clamp((Math.max(sizeX, sizeZ) - 30) / 50.0, 0, 1);
		int iron = (int) Math.round(2.5 + 8 * across + Math.min(13, walls / 450.0) + between(-1, 1.5));

		for (int attempt = 0; iron > 0 && attempt < 900; attempt++) {
			iron -= vein(hollows[random.nextInt(count)], CaveModel.IRON, Math.min(iron, 1 + random.nextInt(3)), others, attempt < 400 ? 6 : 3);
		}

		return others;
	}

	/** @param others the veins that are already there, which are at least this far away */
	private int vein(int from, byte kind, int length, List<int[]> others, int apart) {
		int[] side = SIDES[random.nextInt(6)];
		int[] wall = wall(from, side);
		int x = wall[0];
		int y = wall[1];
		int z = wall[2];

		// A few lie a little deeper in the rock.
		if (kind == CaveModel.IRON && random.nextInt(7) == 0) {
			x += side[0];
			y += side[1];
			z += side[2];
		}

		if (!isInside(x, y, z) || get(x, y, z) != CaveModel.LAND || y > ground(x, z) - COVER - 1 || !isRock(x, y, z) || isNear(others, x, y, z, apart)) {
			return 0;
		}

		List<int[]> vein = new ArrayList<>(List.of(new int[] {x, y, z}));
		set(x, y, z, kind);

		for (int attempt = 0; attempt < 200 && vein.size() < length; attempt++) {
			int[] last = vein.get(random.nextInt(vein.size()));
			side = SIDES[random.nextInt(6)];
			x = last[0] + side[0];
			y = last[1] + side[1];
			z = last[2] + side[2];

			if (isInside(x, y, z) && get(x, y, z) == CaveModel.LAND && y < ground(x, z) - COVER && (attempt > 30 || touchesAir(x, y, z))) {
				set(x, y, z, kind);
				vein.add(new int[] {x, y, z});
			}
		}

		others.addAll(vein);
		return vein.size();
	}

	/** The first rock in a direction from somewhere in the cave. */
	private int[] wall(int from, int[] side) {
		int[] at = {x(from), y(from), z(from)};

		for (int i = 0; i < 20 && !isSolid(at[0], at[1], at[2]); i++) {
			at[0] += side[0];
			at[1] += side[1];
			at[2] += side[2];
		}

		return at;
	}

	private static boolean isNear(List<int[]> others, int x, int y, int z, double apart) {
		return others.stream().anyMatch(other -> Math.hypot(Math.hypot(other[0] - x, other[1] - y), other[2] - z) < apart);
	}

	/** Ordinary ores, each vein in a patch of cobblestone of its own. */
	private void patches(int[] hollows, int count, int walls, List<int[]> veins) {
		// So many that one sees about as many ores as in other caves.
		long wanted = Math.round(Math.clamp(walls / 250.0, 3, 32) + between(-0.7, 0.7));

		for (int attempt = 0; ores.size() < wanted && attempt < 1200; attempt++) {
			int[] wall = wall(hollows[random.nextInt(count)], SIDES[random.nextInt(6)]);

			// Where there isn't much space they lie nearer to each other.
			if (!isNear(veins, wall[0], wall[1], wall[2], attempt < 400 ? 6 : attempt < 800 ? 4.5 : 3) && !isNear(ores, wall[0], wall[1], wall[2], attempt < 400 ? 12 : attempt < 800 ? 9 : 7)
					&& (look != CaveLook.SPIKE || Math.hypot(wall[0] - showX, wall[2] - showZ) > 8)) {
				patch(wall);
			}
		}
	}

	private void patch(int[] first) {
		CaveOre ore = CaveOre.choose(first[1], grove, random);
		int size = ore.size(random);
		List<int[]> vein = new ArrayList<>();

		for (int attempt = 0; attempt < 120 && vein.size() < size; attempt++) {
			int[] last = vein.isEmpty() ? first : vein.get(random.nextInt(vein.size()));
			int[] side = SIDES[random.nextInt(6)];
			int[] next = vein.isEmpty() ? first : new int[] {last[0] + side[0], last[1] + side[1], last[2] + side[2]};

			if (fitsOre(next) && !isNear(vein, next[0], next[1], next[2], 1) && isNear(List.of(first), next[0], next[1], next[2], 3.2) && (attempt > 60 || touchesAir(next[0], next[1], next[2]))) {
				vein.add(next);
			}
		}

		if (vein.stream().filter(pos -> touchesAir(pos[0], pos[1], pos[2])).count() < Math.min(2, size)) {
			return;
		}

		ores.add(new int[] {first[0], first[1], first[2], ore.ordinal()});
		vein.forEach(pos -> set(pos[0], pos[1], pos[2], CaveModel.ORE));
		cobble(vein);
	}

	/** An ore is never right beside ferrite, so it needs some rock around it that isn't taken yet. */
	private boolean fitsOre(int[] pos) {
		for (int[] side : SIDES) {
			int x = pos[0] + side[0];
			int y = pos[1] + side[1];
			int z = pos[2] + side[2];

			if (!isAir(x, y, z) && !fitsCobble(x, y, z)) {
				return false;
			}
		}

		return fitsCobble(pos[0], pos[1], pos[2]);
	}

	private boolean fitsCobble(int x, int y, int z) {
		return isInside(x, y, z) && get(x, y, z) == CaveModel.LAND && y < ground(x, z) - COVER && isRock(x, y, z);
	}

	/** From the vein the patch grows along the wall and into it, here further and there less far. */
	private void cobble(List<int[]> vein) {
		PriorityQueue<Cobble> edge = new PriorityQueue<>(Comparator.comparingDouble(Cobble::far));
		vein.forEach(pos -> spread(vein, pos[0], pos[1], pos[2], edge));
		long size = Math.round(between(10, 30)) - vein.size();

		for (int i = 0; !edge.isEmpty() && (i < size || edge.peek().far < 0);) {
			Cobble next = edge.poll();

			if (get(next.x, next.y, next.z) == CaveModel.LAND) {
				set(next.x, next.y, next.z, isDamp(next) && noise.grain(next.x, next.y, next.z) < 0.55 ? CaveModel.MOSSY_COBBLE : CaveModel.COBBLE);
				spread(vein, next.x, next.y, next.z, edge);
				i++;
			}
		}
	}

	/** @param far from the vein, about, and less than 0 if it has to be there because it is right beside it */
	private record Cobble(int x, int y, int z, double far) {
	}

	private void spread(List<int[]> vein, int fromX, int fromY, int fromZ, PriorityQueue<Cobble> edge) {
		for (int[] side : SIDES) {
			int x = fromX + side[0];
			int y = fromY + side[1];
			int z = fromZ + side[2];

			if (fitsCobble(x, y, z)) {
				double distance = vein.stream().mapToDouble(pos -> Math.hypot(Math.hypot(pos[0] - x, pos[1] - y), pos[2] - z)).min().orElseThrow();
				double far = distance + 1.3 * noise.at(x, y, z, 3) + 2.2 * noise.grain(x, y, z) - (touchesAir(x, y, z) ? 1.2 : 0);
				edge.add(new Cobble(x, y, z, distance == 1 ? -1 : Math.max(0, far)));
			}
		}
	}

	/** Beside water, or where the sky lets moss grow. */
	private boolean isDamp(Cobble pos) {
		for (int i = 0; i < 125; i++) {
			byte kind = get(pos.x + i / 25 - 2, pos.y + i / 5 % 5 - 2, pos.z + i % 5 - 2);

			if (kind == CaveModel.WATER || kind == CaveModel.MOSS) {
				return true;
			}
		}

		return false;
	}

	/** Whether the land has no cave there, about. */
	private boolean isRock(int x, int y, int z) {
		byte[] column = column(Math.round((float) (x - gridX) / GRID), Math.round((float) (z - gridZ) / GRID));
		int height = y - CaveLand.BOTTOM;
		return height < 0 || height >= column.length || column[height] == CaveLand.ROCK;
	}

	private boolean touchesAir(int x, int y, int z) {
		for (int[] side : SIDES) {
			if (isAir(x + side[0], y + side[1], z + side[2])) {
				return true;
			}
		}

		return false;
	}

	/** Glow berries here and there, so that it isn't dark everywhere. */
	private void vines(int[] hollows, int count) {
		List<int[]> others = new ArrayList<>();

		for (int i = 0; i < count / 170 + 3; i++) {
			int cell = hollows[random.nextInt(count)];
			int x = x(cell);
			int z = z(cell);
			int top = y(cell);

			if (!isAir(x, top, z)) {
				continue;
			}

			while (isAir(x, top + 1, z)) {
				top++;
			}

			int high = top - floorBelow(x, top, z) + 1;

			if (high < 4 || get(x, top + 1, z) != CaveModel.LAND || get(x, top, z) == CaveModel.OPEN || isNear(others, x, top, z, 5)) {
				continue;
			}

			for (int y = top; y > top - 1 - random.nextInt(Math.min(5, high - 3) + 1); y--) {
				set(x, y, z, CaveModel.VINE);
			}

			others.add(new int[] {x, top, z});
		}
	}

	/** Moss and petals on the floor where the light of the sky falls in. */
	private void grow() {
		if (look != CaveLook.OPENING) {
			return;
		}

		// Where the sky falls in, and how far away from a place that is.
		boolean[] open = new boolean[sizeX * sizeZ];
		double[] away = new double[169];

		for (int i = 0; i < open.length; i++) {
			open[i] = isBelowSky(minX + i / sizeZ, minZ + i % sizeZ);
		}

		for (int i = 0; i < away.length; i++) {
			away[i] = Math.hypot(i / 13 - 6, i % 13 - 6);
		}

		for (int x = minX; x < minX + sizeX; x++) {
			for (int z = minZ; z < minZ + sizeZ; z++) {
				double nearest = 7;

				for (int i = 0; i < 169; i++) {
					int atX = x + i / 13 - 6 - minX;
					int atZ = z + i % 13 - 6 - minZ;

					if (away[i] < nearest && atX >= 0 && atZ >= 0 && atX < sizeX && atZ < sizeZ && open[atX * sizeZ + atZ]) {
						nearest = away[i];
					}
				}

				int floor = nearest == 7 ? minY : floorBelow(x, roof(x, z), z);

				if (floor > minY && isAir(x, floor + 1, z) && isSolid(x, floor - 1, z) && noise.grain(x, 0, z) * 7 + 2 * noise.at(x, z, 4) > nearest) {
					set(x, floor - 1, z, CaveModel.MOSS);

					if (noise.grain(x, 1, z) < 0.55) {
						set(x, floor, z, CaveModel.PETALS);
						open[(x - minX) * sizeZ + z - minZ] = isBelowSky(x, z);
					}
				}
			}
		}
	}

	private boolean isBelowSky(int x, int z) {
		return get(x, (int) Math.round(ground(x, z)) + 1, z) == CaveModel.OPEN;
	}

	/** A bit of thermite that sticks out of the grass above the first room, and below it a thin vein down to the roof of that room. */
	private void raiseSpike() {
		Room room = rooms.get(0);
		int bestX = 0;
		int bestZ = 0;
		int thinnest = 24;

		for (int attempt = 0; attempt < 16; attempt++) {
			double far = between(0, 0.6) * room.size;
			double angle = between(0, 2 * Math.PI);
			int x = (int) Math.round(room.x + far * Math.cos(angle));
			int z = (int) Math.round(room.z + far * Math.sin(angle));
			int roof = roof(x, z);
			int thick = roof > minY ? ground(land.column(x, z)) - roof : thinnest;

			if (thick < thinnest && land.grove(x, z) == grove && isMeadow(x, z)) {
				thinnest = thick;
				bestX = x;
				bestZ = z;
			}
		}

		if (thinnest == 24) {
			look = CaveLook.HIDDEN;
			return;
		}

		showX = bestX;
		showZ = bestZ;
		int ground = ground(land.column(bestX, bestZ));
		int high = random.nextInt(5) < 3 ? 2 : 3;
		int[] foot = SIDES[random.nextInt(4)];
		List<int[]> parts = new ArrayList<>();

		if (high > 2 && random.nextBoolean() && ground(land.column(bestX + foot[0], bestZ + foot[2])) == ground) {
			// It leans to one side.
			parts.add(new int[] {0, 0, 0, 2, 0});
			parts.add(new int[] {foot[0], foot[2], 1, high - 1, 0});
		} else {
			parts.add(new int[] {0, 0, 0, high, 0});

			if (random.nextInt(3) > 0) {
				parts.add(new int[] {foot[0], foot[2], 0, 1, 0});
			}
		}

		int beside = 1 + random.nextInt(2);

		for (int i = 0; i < beside; i++) {
			int[] side = SIDES[random.nextInt(4)];
			int far = 1 + random.nextInt(2);
			int x = side[0] * far - side[2] * random.nextInt(2);
			int z = side[2] * far + side[0] * random.nextInt(2);

			if (parts.stream().noneMatch(part -> part[0] == x && part[1] == z)) {
				parts.add(new int[] {x, z, -1, 1, 1});
			}
		}

		spike = parts.stream().flatMapToInt(Arrays::stream).toArray();
		int x = bestX;
		int z = bestZ;

		for (int y = ground - 1; y >= minY && !isAir(x, y, z); y--) {
			set(x, y, z, random.nextInt(5) < 3 || y == ground - 1 ? CaveModel.THERMITE : CaveModel.FERRITE);
			int[] side = SIDES[random.nextInt(4)];

			if (y < ground - 2 && random.nextInt(3) == 0 && isSolid(x + side[0], y, z + side[2])) {
				set(x + side[0], y, z + side[2], random.nextBoolean() ? CaveModel.THERMITE : CaveModel.FERRITE);
				int down = roof(x + side[0], z + side[2]);

				if (down > minY && down < y && Math.abs(x + side[0] - bestX) < 3 && Math.abs(z + side[2] - bestZ) < 3) {
					x += side[0];
					z += side[2];
				}
			}
		}
	}
}
