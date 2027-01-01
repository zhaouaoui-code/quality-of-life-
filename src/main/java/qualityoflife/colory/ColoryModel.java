package qualityoflife.colory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** All blocks of one Colory, and who lives in it. The middle of its floor is at 0, 0, 0, which is the lowest air inside. */
final class ColoryModel {
	/** What the land has there. */
	static final byte LAND = 0;
	static final byte AIR = 1;
	static final byte BASALT = 2;
	static final byte ANDESITE = 3;
	static final byte DIORITE = 4;
	static final byte COBBLESTONE = 5;
	static final byte GRAVEL = 6;
	/** What the rock around it is made of. It holds up the front. */
	static final byte ROCK = 7;
	static final byte LICHEN = 8;
	static final byte DIAMOND = 9;
	static final byte EMERALD = 10;
	static final byte COAL = 11;
	static final byte COPPER = 12;
	static final byte IRON = 13;
	static final byte REDSTONE = 14;
	static final byte LAPIS = 15;
	static final byte GOLD = 16;

	/** How far it goes to each side, with its wall. */
	static final int RADIUS = 6;
	static final int SIDE = 2 * RADIUS + 1;
	/** The lowest and the highest block. Above the ground there is never more than its wall. */
	static final int BOTTOM = -5;
	static final int TOP = 6;
	static final int HEIGHT = TOP - BOTTOM + 1;
	private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}};

	private static final byte[] ORES = {COAL, COPPER, IRON, REDSTONE, LAPIS, GOLD, EMERALD};
	private static final int[] WEIGHTS = {22, 18, 20, 13, 11, 12, 2};
	private static final int MIN_ORES = 36;
	private static final int MAX_ORES = 44;
	private static final int MAX_DIAMONDS = 2;
	private static final int MAX_EMERALDS = 2;
	/** The rest of the wall comes in clumps, and so many of them are smooth basalt. */
	private static final int CLUMPS = 80;
	private static final int BASALT_CLUMPS = 58;
	private static final double MIN_BASALT = 0.64;
	/** How bright glow lichen is. */
	private static final int LIGHT = 7;
	private static final int MAX_LICHENS = 5;

	private final byte[] cells;

	ColoryModel(byte[] cells) {
		this.cells = cells;
	}

	/**
	 * @param land what is around it, from its middle
	 * @param towardsX together with the other one, the way from its middle into the cave, of any length
	 * @return null if it would stand on too little there
	 */
	static ColoryModel make(long seed, ColoryLand land, double towardsX, double towardsZ) {
		return new Maker(new Random(seed), land, towardsX, towardsZ).make();
	}

	byte[] cells() {
		return cells;
	}

	static boolean isInside(int x, int y, int z) {
		return Math.abs(x) <= RADIUS && Math.abs(z) <= RADIUS && y >= BOTTOM && y <= TOP;
	}

	private static int index(int x, int y, int z) {
		return ((x + RADIUS) * SIDE + z + RADIUS) * HEIGHT + y - BOTTOM;
	}

	byte at(int x, int y, int z) {
		return isInside(x, y, z) ? cells[index(x, y, z)] : LAND;
	}

	boolean isHollow(int x, int y, int z) {
		return at(x, y, z) == AIR || at(x, y, z) == LICHEN;
	}

	/** The side to which glow lichen clings, as one of {@link #SIDES}, which is always the same for the same place. */
	int[] holdOf(int x, int y, int z) {
		for (int[] side : SIDES) {
			if (side[1] == 0 && !isHollow(x + side[0], y, z + side[2])) {
				return side;
			}
		}

		throw new IllegalStateException();
	}

	private static final class Maker {
		private record Cell(int x, int y, int z) {
		}

		private final Random random;
		private final ColoryLand land;
		private final double towardsX;
		private final double towardsZ;
		private final ColoryModel model = new ColoryModel(new byte[SIDE * SIDE * HEIGHT]);

		private Maker(Random random, ColoryLand land, double towardsX, double towardsZ) {
			this.random = random;
			this.land = land;
			double length = Math.hypot(towardsX, towardsZ);
			this.towardsX = towardsX / length;
			this.towardsZ = towardsZ / length;
		}

		private ColoryModel make() {
			hollow();
			List<Cell> wall = wall();

			if (!floor()) {
				return null;
			}

			ores(wall);
			lichen();
			return model;
		}

		private void set(int x, int y, int z, byte kind) {
			model.cells[index(x, y, z)] = kind;
		}

		/** Half an egg with dents. What is hollow is so down to the floor, so that no part of the wall hangs in the air outside. */
		private void hollow() {
			double middleX = random.nextBoolean() ? 0.5 : random.nextDouble();
			double middleZ = random.nextBoolean() ? 0.5 : random.nextDouble();
			double wideX = 4.5 + 0.5 * random.nextDouble();
			double wideZ = 4.5 + 0.5 * random.nextDouble();
			double high = 4.75 + 0.45 * random.nextDouble();
			double[] dents = random.doubles(4 * 3 * 4, -0.09, 0.09).toArray();

			for (int x = 1 - RADIUS; x < RADIUS; x++) {
				for (int z = 1 - RADIUS; z < RADIUS; z++) {
					for (int y = TOP - 2; y >= 0; y--) {
						double far = Math.hypot(Math.hypot((x + 0.5 - middleX) / wideX, (z + 0.5 - middleZ) / wideZ), (y + 0.1) / high);
						double dent = dents[((x + RADIUS) / 3 % 4 * 3 + y / 2) * 4 + (z + RADIUS) / 3 % 4];

						if (far + dent < 1.0 || model.isHollow(x, y + 1, z)) {
							set(x, y, z, AIR);
						}
					}
				}
			}

			// Single dents and bumps look like mistakes.
			for (int y = TOP - 2; y >= 0; y--) {
				for (int x = 1 - RADIUS; x < RADIUS; x++) {
					for (int z = 1 - RADIUS; z < RADIUS; z++) {
						int beside = (model.isHollow(x + 1, y, z) ? 1 : 0) + (model.isHollow(x - 1, y, z) ? 1 : 0) + (model.isHollow(x, y, z + 1) ? 1 : 0) + (model.isHollow(x, y, z - 1) ? 1 : 0);

						if (beside >= 3) {
							set(x, y, z, AIR);
						} else if (beside <= 1 && !model.isHollow(x, y + 1, z)) {
							set(x, y, z, LAND);
						}
					}
				}
			}
		}

		private List<Cell> wall() {
			List<Cell> wall = new ArrayList<>();

			for (int x = -RADIUS; x <= RADIUS; x++) {
				for (int z = -RADIUS; z <= RADIUS; z++) {
					for (int y = 0; y < TOP; y++) {
						int cellX = x;
						int cellY = y;
						int cellZ = z;

						if (!model.isHollow(x, y, z) && Arrays.stream(SIDES).anyMatch(side -> model.isHollow(cellX + side[0], cellY + side[1], cellZ + side[2]))) {
							wall.add(new Cell(x, y, z));
						}
					}
				}
			}

			// Each clump grows around a place of its own.
			List<Cell> middles = new ArrayList<>();
			List<Byte> kinds = new ArrayList<>();

			for (int i = 0; i < CLUMPS; i++) {
				middles.add(new Cell(random.nextInt(SIDE) - RADIUS, random.nextInt(TOP), random.nextInt(SIDE) - RADIUS));
				kinds.add(i < BASALT_CLUMPS ? BASALT : new byte[] {ANDESITE, DIORITE, COBBLESTONE}[random.nextInt(3)]);
			}

			int[] clumps = new int[wall.size()];

			for (int at = 0; at < clumps.length; at++) {
				Cell cell = wall.get(at);
				double nearest = Double.MAX_VALUE;

				for (int i = 0; i < CLUMPS; i++) {
					double distance = (square(cell.x - middles.get(i).x) + square(cell.y - middles.get(i).y) + square(cell.z - middles.get(i).z)) * (0.75 + 0.55 * random.nextDouble());

					if (distance < nearest) {
						nearest = distance;
						clumps[at] = i;
					}
				}
			}

			for (int i = BASALT_CLUMPS; Arrays.stream(clumps).filter(clump -> kinds.get(clump) == BASALT).count() < MIN_BASALT * clumps.length; i++) {
				kinds.set(i, BASALT);
			}

			for (int at = 0; at < clumps.length; at++) {
				set(wall.get(at).x, wall.get(at).y, wall.get(at).z, kinds.get(clumps[at]));
			}

			return wall;
		}

		private static double square(double number) {
			return number * number;
		}

		/** And what is below it, down to the rock. */
		private boolean floor() {
			for (int x = -RADIUS; x <= RADIUS; x++) {
				for (int z = -RADIUS; z <= RADIUS; z++) {
					if (model.at(x, 0, z) == LAND) {
						continue;
					}

					for (int y = -1; y >= BOTTOM && (y == -1 && model.isHollow(x, 0, z) || !land.isRock(x, y, z)); y--) {
						if (y == BOTTOM) {
							return false;
						}

						set(x, y, z, y < -1 || !model.isHollow(x, 0, z) ? ROCK : new byte[] {COBBLESTONE, COBBLESTONE, ANDESITE, GRAVEL, BASALT}[random.nextInt(5)]);
					}
				}
			}

			return true;
		}

		private boolean isFront(Cell cell) {
			return cell.x * towardsX + cell.z * towardsZ > 0.5;
		}

		/** Where somebody sees it who stands in front of it: most of all low down and in the middle, with air before it. */
		private double show(Cell cell) {
			double front = (cell.x * towardsX + cell.z * towardsZ) / Math.max(1.0, Math.hypot(cell.x, cell.z));
			int open = 0;

			for (int i = 1; i <= 4; i++) {
				int x = (int) Math.round(cell.x + i * towardsX);
				int z = (int) Math.round(cell.z + i * towardsZ);
				open += model.at(x, cell.y, z) == LAND && !land.isRock(x, cell.y, z) ? 1 : 0;
			}

			return front + open - 0.35 * Math.abs(cell.y - 1.5);
		}

		private void ores(List<Cell> wall) {
			List<Cell> front = new ArrayList<>(wall.stream().filter(this::isFront).toList());
			List<Cell> back = new ArrayList<>(wall.stream().filter(cell -> !isFront(cell)).toList());
			Collections.shuffle(front, random);
			Collections.shuffle(back, random);
			List<Cell> shown = front.stream().sorted(Comparator.comparingDouble(cell -> -show(cell))).limit(7).toList();
			Cell first = shown.get(random.nextInt(shown.size()));
			front.remove(first);
			int count = random.nextInt(MIN_ORES, MAX_ORES + 1);
			int diamonds = random.nextInt(1, MAX_DIAMONDS + 1);
			int emeralds = 0;
			set(first.x, first.y, first.z, DIAMOND);

			for (int i = 1; i < count; i++) {
				// As many on one side as on the other.
				List<Cell> side = (i % 2 == 0 ? front : back).isEmpty() ? i % 2 == 0 ? back : front : i % 2 == 0 ? front : back;
				Cell cell = side.removeLast();
				byte ore = i < diamonds ? DIAMOND : pick();

				while (ore == EMERALD && ++emeralds > MAX_EMERALDS) {
					ore = pick();
				}

				set(cell.x, cell.y, cell.z, ore);
			}
		}

		private byte pick() {
			int number = random.nextInt(Arrays.stream(WEIGHTS).sum());
			int which = 0;

			while (number >= WEIGHTS[which]) {
				number -= WEIGHTS[which++];
			}

			return ORES[which];
		}

		/** A few on the walls inside, so that no place on the floor is quite dark. */
		private void lichen() {
			List<Cell> places = new ArrayList<>();
			List<Cell> dark = new ArrayList<>();

			for (int x = -RADIUS; x <= RADIUS; x++) {
				for (int z = -RADIUS; z <= RADIUS; z++) {
					for (int y = 0; y < 3; y++) {
						int cellX = x;
						int cellY = y;
						int cellZ = z;

						if (!model.isHollow(x, y, z)) {
							continue;
						}

						if (y == 0) {
							dark.add(new Cell(x, y, z));
						} else if (Arrays.stream(SIDES).anyMatch(side -> side[1] == 0 && !model.isHollow(cellX + side[0], cellY, cellZ + side[2]))) {
							places.add(new Cell(x, y, z));
						}
					}
				}
			}

			Collections.shuffle(places, random);

			for (int i = 0; i < MAX_LICHENS && !dark.isEmpty(); i++) {
				Cell best = places.stream().max(Comparator.comparingLong(place -> dark.stream().filter(cell -> isLit(cell, place)).count())).orElseThrow();
				set(best.x, best.y, best.z, LICHEN);
				dark.removeIf(cell -> isLit(cell, best));
			}
		}

		private static boolean isLit(Cell cell, Cell lichen) {
			return Math.abs(cell.x - lichen.x) + Math.abs(cell.y - lichen.y) + Math.abs(cell.z - lichen.z) < LIGHT;
		}
	}
}
