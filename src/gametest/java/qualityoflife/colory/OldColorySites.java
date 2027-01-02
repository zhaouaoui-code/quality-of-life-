package qualityoflife.colory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/** Looks for the walls of large caves with a floor on which one can walk up to them. */
final class OldColorySites {
	/** The ways in which a Colory can look, as on a compass. */
	static final int TURNS = 16;
	/** How much of the land around a place it looks at, to each side, downwards and upwards. */
	static final int SURROUNDINGS = 25;
	static final int BELOW = 6;
	static final int ABOVE = 14;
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
	/** How far apart the places are at which it looks first, and how many of the best it looks at closely. */
	private static final int STEP = 2;
	private static final int MAX_LOOKS = 48;
	private static final int MAX_SITES = 12;
	/** So far around it there is no water or lava. */
	private static final int DRY = 11;
	/** So far apart they are. */
	private static final int DISTANCE = 16;

	/** @param turn to which side it looks, see {@link #wayX} */
	record Site(int x, int y, int z, int turn, double score) {
		double wayX() {
			return OldColorySites.wayX(turn);
		}

		double wayZ() {
			return OldColorySites.wayZ(turn);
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
	private final Random random;

	/** @param seed for what is not decided by the land, such as which of two equal caves is better */
	OldColorySites(ColoryLand land, long seed) {
		this.land = land;
		random = new Random(seed);
	}

	static double wayX(int turn) {
		return WAYS_X[turn];
	}

	static double wayZ(int turn) {
		return WAYS_Z[turn];
	}

	/** Good places whose middle is in this box, the best first, and none near a better one. */
	List<Site> find(int fromX, int fromY, int fromZ, int toX, int toY, int toZ) {
		List<Site> rough = new ArrayList<>();

		for (int x = fromX; x <= toX; x += STEP) {
			for (int z = fromZ; z <= toZ; z += STEP) {
				for (int y = fromY; y <= toY; y++) {
					// The middle is where the rock begins.
					if (!land.isRock(x, y + 2, z) || !land.isRock(x, y - 2, z)) {
						continue;
					}

					for (int turn = 0; turn < TURNS; turn += 2) {
						double score = lookAt(x, y, z, turn);

						if (score > 0.0) {
							rough.add(new Site(x, y, z, turn, score + 0.2 * random.nextDouble()));
						}
					}
				}
			}
		}

		rough.sort(Comparator.comparingDouble(site -> -site.score));
		List<Site> sites = new ArrayList<>();
		Set<List<Integer>> known = new HashSet<>();

		for (Site site : rough) {
			if (sites.size() >= MAX_SITES || known.size() >= MAX_LOOKS) {
				break;
			}

			if (sites.stream().noneMatch(site::isNear) && known.add(List.of(site.x / 6, site.y / 6, site.z / 6))) {
				lookAround(site).ifPresent(sites::add);
			}
		}

		sites.sort(Comparator.comparingDouble(site -> -site.score));
		return sites;
	}

	/** The best place right around this one. */
	Optional<Site> again(Site site) {
		return lookAround(site);
	}

	private Optional<Site> lookAround(Site site) {
		List<Site> around = new ArrayList<>();

		for (int i = 0; i < 27; i++) {
			for (int turn = -1; turn <= 1; turn++) {
				around.add(measure(new Site(site.x + i % 3 * 2 - 2, site.y + i / 3 % 3 - 1, site.z + i / 9 * 2 - 2, Math.floorMod(site.turn + turn, TURNS), 0.0)));
			}
		}

		return around.stream().filter(one -> one.score > 0.0).max(Comparator.comparingDouble(Site::score));
	}

	private boolean isRock(int x, int y, int z, int turn, double deep, double aside) {
		return land.isRock((int) Math.round(x + deep * WAYS_X[turn] - aside * WAYS_Z[turn]), y, (int) Math.round(z + deep * WAYS_Z[turn] + aside * WAYS_X[turn]));
	}

	/** Only at a few blocks here and there. Nearly everywhere the first of them already say no. */
	private double lookAt(int x, int y, int z, int turn) {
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
	Site measure(Site site) {
		double room = 1.0 - rock(site, 6, DEEP, ASIDE, 1, HIGH - 1);
		double view = room < MIN_ROOM ? 0.0 : 1.0 - rock(site, 7, 12, 4, 1, 4);
		double front = view < MIN_VIEW ? 0.0 : 1.0 - rock(site, 1, 5, 4, 1, 4);
		double back = front < MIN_FRONT ? 0.0 : rock(site, -6, -1, 5, 0, 5);
		double wall = back < MIN_BACK ? 0.0 : rock(site, -4, 0, 9, 1, 5);
		double ground = wall < MIN_WALL ? 0.0 : rock(site, 0, 5, 5, -3, -2);
		double level = ground < MIN_GROUND ? 0.0 : level(site);
		double score = level < MIN_LEVEL || walk(site) < MIN_WALK ? 0.0 : 2 * room + front + back + wall + level - 2 * rock(site, 6, 21, 11, 2, 12);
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
			if (!land.isRock(x, y + up, z) && !land.isRock(x, y + up + 1, z) && land.isRock(x, y + up - 1, z)) {
				return y + up;
			}
		}

		return y - 100;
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
