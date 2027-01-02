package qualityoflife.colory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Looks for the walls of large caves with a floor on which one can walk up to them. */
final class ColorySites {
	/** The ways in which a Colory can look, as on a compass. */
	static final int TURNS = 16;
	/** How much of the land around a place it looks at, to each side, downwards and upwards. */
	private static final int SURROUNDINGS = 25;
	private static final int BELOW = 6;
	private static final int ABOVE = 14;
	/** The furthest block in front of it that counts. */
	private static final int FURTHEST = 21;
	/** So far beside its real place there may be one that was only seen from afar, and so much higher or lower. */
	private static final int BLUR = 4;
	private static final int BLUR_Y = 3;
	/** And so much does it look to another side. */
	private static final int BLUR_TURN = 1;
	/** To look twice at what is right around it can move it a little further. */
	private static final int MOVED = BLUR + 4;
	private static final int MOVED_Y = BLUR_Y + 2;
	static final int NO_FLOOR = Integer.MIN_VALUE;
	/** The room in front of the dome, in blocks: at least so wide to each side, so high, and so deep from its middle. */
	private static final int ASIDE = 7;
	private static final int HIGH = 8;
	static final int DEEP = 19;
	/** So far ahead one walks up to it. */
	private static final int AHEAD = 14;
	/** How much of it has to be open, and of the place where the front of the dome comes. */
	private static final double MIN_ROOM = 0.88;
	/** And right in front of the dome, or a pillar hides it. */
	private static final double MIN_VIEW = 0.97;
	private static final double MIN_FRONT = 0.75;
	/** How much of the land behind the wall has to be rock, of the wall to both sides, and of what the front stands on. */
	private static final double MIN_BACK = 0.85;
	private static final double MIN_WALL = 0.7;
	private static final double MIN_GROUND = 0.9;
	/** How much of the floor in front is as high as the one inside, give or take a block, and two further away. */
	private static final double MIN_LEVEL = 0.75;
	/** From so many places on that floor one can walk up to it. */
	private static final int MIN_WALK = 110;
	private static final int STEP = 2;
	/** How many of the places that it has looked at it measures, and how many it gives back at most. */
	private static final int MAX_LOOKS = 8;
	private static final int MAX_SITES = 16;
	/** So far around it there is no water or lava. */
	static final int DRY = 11;
	/** So far apart they are. */
	private static final int DISTANCE = 8;

	/** @param turn to which side it looks, see {@link #wayX} */
	record Site(int x, int y, int z, int turn, double score) {
		double wayX() {
			return ColorySites.wayX(turn);
		}

		double wayZ() {
			return ColorySites.wayZ(turn);
		}

		/** Where in the world something is that lies so far in front of it, and so far to the side. */
		int x(double deep, double aside) {
			return (int) Math.round(x + deep * wayX() - aside * wayZ());
		}

		int z(double deep, double aside) {
			return (int) Math.round(z + deep * wayZ() + aside * wayX());
		}

		private boolean isNear(Site other) {
			return Math.abs(x - other.x) < DISTANCE && Math.abs(y - other.y) < DISTANCE && Math.abs(z - other.z) < DISTANCE;
		}
	}

	private static final double[] WAYS_X = new double[TURNS];
	private static final double[] WAYS_Z = new double[TURNS];

	static {
		for (int turn = 0; turn < TURNS; turn++) {
			WAYS_X[turn] = Math.cos(turn * 2 * Math.PI / TURNS);
			WAYS_Z[turn] = Math.sin(turn * 2 * Math.PI / TURNS);
		}
	}

	private final ColoryLand land;

	ColorySites(ColoryLand land) {
		this.land = land;
	}

	static double wayX(int turn) {
		return WAYS_X[turn];
	}

	static double wayZ(int turn) {
		return WAYS_Z[turn];
	}

	/** What one has to know about the land to judge all places in this box, also if they were only seen from afar. */
	static BoundingBox around(BoundingBox middles) {
		return new BoundingBox(middles.minX() - SURROUNDINGS, middles.minY() - BELOW, middles.minZ() - SURROUNDINGS, middles.maxX() + SURROUNDINGS, middles.maxY() + ABOVE, middles.maxZ() + SURROUNDINGS).inflatedBy(MOVED, MOVED_Y + BLUR_Y, MOVED);
	}

	/** What one has to know to find the real place of one that was only seen from afar. */
	static BoundingBox around(Site far) {
		BoundingBox around = new BoundingBox(far.x, far.y - BELOW, far.z, far.x, far.y + ABOVE, far.z);

		for (int turn = far.turn - 2 * BLUR_TURN; turn <= far.turn + 2 * BLUR_TURN; turn++) {
			Site site = new Site(far.x, far.y, far.z, Math.floorMod(turn, TURNS), 0.0);

			for (int aside = -DRY; aside <= DRY; aside += 2 * DRY) {
				around = around.encapsulate(new BlockPos(site.x(-DRY, aside), far.y, site.z(-DRY, aside))).encapsulate(new BlockPos(site.x(FURTHEST, aside), far.y, site.z(FURTHEST, aside)));
			}
		}

		return around.inflatedBy(MOVED, MOVED_Y, MOVED);
	}

	/** The best of them first, and none near a better one. */
	static List<Site> best(List<Site> sites) {
		List<Site> best = new ArrayList<>();
		sites.stream().sorted(Comparator.comparingDouble(site -> -site.score)).filter(site -> best.stream().noneMatch(site::isNear)).limit(MAX_SITES).forEach(best::add);
		return best;
	}

	/** The real place of one that was only seen from afar. */
	Optional<Site> find(Site far) {
		List<Site> around = new ArrayList<>();

		for (int x = far.x - BLUR; x <= far.x + BLUR; x += STEP) {
			for (int z = far.z - BLUR; z <= far.z + BLUR; z += STEP) {
				for (int turn = far.turn - BLUR_TURN; turn <= far.turn + BLUR_TURN; turn++) {
					int way = Math.floorMod(turn, TURNS);
					int y = floor(x, far.y, z, way, AHEAD / 2);
					double score = y == NO_FLOOR ? 0.0 : lookAt(x, y, z, way);

					if (score > 0.0) {
						around.add(new Site(x, y, z, way, score));
					}
				}
			}
		}

		return around.stream().sorted(Comparator.comparingDouble(site -> -site.score)).limit(MAX_LOOKS).map(site -> lookAround(site, 0)).flatMap(Optional::stream).findFirst();
	}

	/** The best place right around this one. */
	Optional<Site> again(Site site) {
		return lookAround(site, BLUR_TURN);
	}

	private Optional<Site> lookAround(Site site, int turns) {
		List<Site> around = new ArrayList<>();

		for (int i = 0; i < 27; i++) {
			for (int turn = -turns; turn <= turns; turn++) {
				around.add(measure(new Site(site.x + i % 3 * 2 - 2, site.y + i / 3 % 3 - 1, site.z + i / 9 * 2 - 2, Math.floorMod(site.turn + turn, TURNS), 0.0)));
			}
		}

		return around.stream().filter(one -> one.score > 0.0).max(Comparator.comparingDouble(Site::score));
	}

	private boolean isRock(int x, int y, int z, int turn, double deep, double aside) {
		return land.isRock((int) Math.round(x + deep * WAYS_X[turn] - aside * WAYS_Z[turn]), y, (int) Math.round(z + deep * WAYS_Z[turn] + aside * WAYS_X[turn]));
	}

	/** Only at a few blocks here and there. Nearly everywhere the first of them already say no. */
	double lookAt(int x, int y, int z, int turn) {
		int closed = 0;

		for (int deep = 7; deep <= 13; deep += 3) {
			for (int aside = -6; aside <= 6; aside += 4) {
				for (int up = 2; up <= 7; up += 2) {
					if (isRock(x, y + up, z, turn, deep, aside) && ++closed > 5) {
						return 0.0;
					}
				}
			}
		}

		int level = 0;

		for (int deep = 3; deep <= 12; deep += 3) {
			for (int aside = -4; aside <= 4; aside += 4) {
				level += isRock(x, y - 2, z, turn, deep, aside) && !isRock(x, y + 1, z, turn, deep, aside) ? 1 : 0;
			}
		}

		if (level < 9) {
			return 0.0;
		}

		int back = 0;

		for (int deep = -5; deep <= -1; deep += 2) {
			for (int aside = -4; aside <= 4; aside += 4) {
				for (int up = 0; up <= 4; up += 2) {
					back += isRock(x, y + up, z, turn, deep, aside) ? 1 : 0;
				}
			}
		}

		if (back < 22) {
			return 0.0;
		}

		int large = 0;

		for (int deep = 10; deep <= 22; deep += 4) {
			for (int aside = -12; aside <= 12; aside += 6) {
				for (int up = 2; up <= 12; up += 5) {
					large += isRock(x, y + up, z, turn, deep, aside) ? 0 : 1;
				}
			}
		}

		return -closed / 36.0 + level / 12.0 + back / 27.0 + large / 60.0;
	}

	/** How much of a box in front of a place, or behind it, is rock. */
	private double rock(Site site, int fromDeep, int toDeep, int aside, int fromUp, int toUp) {
		int count = 0;
		int rock = 0;

		for (int deep = fromDeep; deep <= toDeep; deep++) {
			for (int side = -aside; side <= aside; side++) {
				int x = site.x(deep, side);
				int z = site.z(deep, side);

				for (int up = fromUp; up <= toUp; up++) {
					count++;
					rock += land.isRock(x, site.y + up, z) ? 1 : 0;
				}
			}
		}

		return (double) rock / count;
	}

	/** The same place with a score, which is 0 if it is not good enough. */
	private Site measure(Site site) {
		// What is quickly counted and often wrong comes first.
		double view = 1.0 - rock(site, 7, 12, 4, 1, 4);
		double ground = view < MIN_VIEW ? 0.0 : rock(site, 0, 5, 5, -3, -2);
		double front = ground < MIN_GROUND ? 0.0 : 1.0 - rock(site, 1, 5, 4, 1, 4);
		double back = front < MIN_FRONT ? 0.0 : rock(site, -6, -1, 5, 0, 5);
		double wall = back < MIN_BACK ? 0.0 : rock(site, -4, 0, 9, 1, 5);
		double level = wall < MIN_WALL ? 0.0 : level(site);
		double room = level < MIN_LEVEL ? 0.0 : 1.0 - rock(site, 6, DEEP, ASIDE, 1, HIGH - 1);
		double score = room < MIN_ROOM || walk(site) < MIN_WALK ? 0.0 : 2 * room + front + back + wall + level - 2 * rock(site, 6, FURTHEST, 11, 2, 12);
		return new Site(site.x, site.y, site.z, site.turn, score);
	}

	/** Whether neither water nor lava is near it, nor in the room in front of it. For that the land has to know both. */
	static boolean isDry(ColoryLand land, Site site) {
		for (int deep = -DRY; deep <= AHEAD + 3; deep++) {
			for (int aside = -DRY; aside <= DRY; aside++) {
				for (int up = -4; up <= ABOVE; up++) {
					if (land.at(site.x(deep, aside), site.y + up, site.z(deep, aside)) == ColoryLand.FLUID) {
						return false;
					}
				}
			}
		}

		return true;
	}

	private double level(Site site) {
		int level = 0;

		for (int deep = 5; deep <= AHEAD; deep++) {
			for (int aside = -5; aside <= 5; aside++) {
				level += Math.abs(floor(site.x(deep, aside), site.y, site.z(deep, aside)) - site.y) <= (deep < 9 ? 1 : 2) ? 1 : 0;
			}
		}

		return level / (11.0 * (AHEAD - 4));
	}

	/** The lowest air above the floor there, or something far away if there is no floor near this height. */
	private int floor(int x, int y, int z) {
		for (int up = 3; up >= -3; up--) {
			if (isFloor(x, y + up, z)) {
				return y + up;
			}
		}

		return y - 100;
	}

	private boolean isFloor(int x, int y, int z) {
		return !land.isRock(x, y, z) && !land.isRock(x, y + 1, z) && land.isRock(x, y - 1, z);
	}

	/** The floor in front of a place, the nearest one to this height. */
	int floor(int x, int y, int z, int turn, double deep) {
		int frontX = (int) Math.round(x + deep * WAYS_X[turn]);
		int frontZ = (int) Math.round(z + deep * WAYS_Z[turn]);

		for (int i = 0; i <= 2 * BLUR_Y; i++) {
			int floor = y + (i % 2 == 0 ? i / 2 : -i / 2 - 1);

			if (isFloor(frontX, floor, frontZ)) {
				return floor;
			}
		}

		return NO_FLOOR;
	}

	/** On how many blocks of the floor one can stand from which there is a way up to it. */
	private int walk(Site site) {
		int startX = site.x(7.0, 0.0);
		int startZ = site.z(7.0, 0.0);
		int start = floor(startX, site.y, startZ);

		if (Math.abs(start - site.y) > 2) {
			return 0;
		}

		Map<Long, Integer> heights = new HashMap<>();
		ArrayDeque<int[]> waiting = new ArrayDeque<>();
		heights.put(pack(startX, startZ), start);
		waiting.add(new int[] {startX, startZ});

		while (!waiting.isEmpty()) {
			int[] at = waiting.poll();
			int y = heights.get(pack(at[0], at[1]));

			for (int side = 0; side < 4; side++) {
				int x = at[0] + (side - 1) % 2;
				int z = at[1] + (side - 2) % 2;
				double deep = (x - site.x) * site.wayX() + (z - site.z) * site.wayZ();
				double aside = (z - site.z) * site.wayX() - (x - site.x) * site.wayZ();

				if (deep < 4.0 || deep > 18.0 || Math.abs(aside) > 10.0 || heights.containsKey(pack(x, z))) {
					continue;
				}

				int floor = floor(x, y, z);

				if (Math.abs(floor - y) <= 1) {
					heights.put(pack(x, z), floor);
					waiting.add(new int[] {x, z});
				}
			}
		}

		return heights.size();
	}

	private static long pack(int x, int z) {
		return x & 0xFFFFFFFFL | (long) z << 32;
	}
}
