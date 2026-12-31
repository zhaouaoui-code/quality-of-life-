package qualityoflife.shroom;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

/**
 * Decides where on each mushroom island of a world its only hut stands.
 *
 * <p>The game asks for each start chunk by itself, in any order and from many threads. So whoever is asked first looks at the
 * whole island, and always comes to the same result, because everything here follows from the land alone. The results
 * are only remembered to save time.
 */
final class HutSites {
	/** The largest island whose shape is looked at, in chunks. The largest normal ones have about 1000, those of worlds with large biomes 16 times as many. */
	static final int MAX_ISLAND = 30000;
	/** On land without an end there is a hut in each square with sides of this many chunks. */
	static final int VAST_CELL = 64;
	/** On smaller islands, in chunks, the hut would be all there is. */
	private static final int MIN_ISLAND = 6;
	/** How many places are looked at closely. Looking at the height of the land takes the game the most time. */
	private static final int MAX_LOOKS = 48;
	/** What a place in the water costs. More than any hill. */
	private static final int WET = 1000;
	/** How many chunks away from its start chunk a hut may stand. The game allows 8, including half of the hut. */
	private static final int REACH = 3;
	/** How many remembered answers there are at most for a world. */
	private static final int MAX_ANSWERS = 1 << 15;

	/** Where to look at the height of the land: the middle, and all around where the walls end. */
	private static final int[][] FOOT = {{0, 0}, {10, 0}, {-10, 0}, {0, 10}, {0, -10}, {7, 7}, {7, -7}, {-7, 7}, {-7, -7}};

	/** What there is to know about a world. All of it has to follow from its seed and its settings. */
	interface Land {
		/** Whether the middle of this chunk belongs to a mushroom island. */
		boolean isIsland(int chunkX, int chunkZ);

		/** Whether the game asks for a hut in this chunk. */
		boolean isStart(int chunkX, int chunkZ);

		/** How high the topmost solid block is, or would be without any structures. */
		int height(int x, int z);

		/** The height of the first dry block above the water. */
		int dryHeight();

		/** Whether a hut with its floor at this height fits into the world, and has the right biome. */
		boolean fits(int x, int floor, int z);
	}

	/** The middle of the floor. */
	record Site(int x, int floor, int z) {
	}

	private record Answer(@Nullable Site site, boolean isVast) {
	}

	private record Rated(Site site, int score) {
	}

	private static final Answer NONE = new Answer(null, false);
	private static final Answer VAST = new Answer(null, true);

	/** What is known already for start chunks. */
	private final Map<Long, Answer> answers = remember();
	/** For the squares of vast land: the start chunk and the place of the hut. */
	private final Map<Long, Map.Entry<Long, Site>> cells = remember();

	/** Where the hut that starts in this chunk stands, or null if none starts here. */
	synchronized @Nullable Site find(int chunkX, int chunkZ, Supplier<Land> landOfWorld) {
		long start = pack(chunkX, chunkZ);
		Answer answer = answers.get(start);
		Land land = null;

		if (answer == null) {
			land = landOfWorld.get();
			answer = explore(land, chunkX, chunkZ);
		}

		if (!answer.isVast) {
			return answer.site;
		}

		int cellX = Math.floorDiv(chunkX, VAST_CELL);
		int cellZ = Math.floorDiv(chunkZ, VAST_CELL);
		long cell = pack(cellX, cellZ);
		Map.Entry<Long, Site> hut = cells.get(cell);

		if (hut == null) {
			hut = findInCell(land == null ? landOfWorld.get() : land, cellX, cellZ);
			cells.put(cell, hut);
		}

		return hut.getKey() == start ? hut.getValue() : null;
	}

	/** Looks at the whole island, and remembers the answer for all of its start chunks. */
	private Answer explore(Land land, int startX, int startZ) {
		Map<Long, Integer> chunks = new HashMap<>();
		ArrayDeque<Long> waiting = new ArrayDeque<>();
		Set<Long> coast = new HashSet<>();
		chunks.put(pack(startX, startZ), -1);
		waiting.add(pack(startX, startZ));

		while (!waiting.isEmpty() && chunks.size() <= MAX_ISLAND) {
			long chunk = waiting.poll();

			for (int side = 0; side < 9; side++) {
				int x = unpackX(chunk) + side % 3 - 1;
				int z = unpackZ(chunk) + side / 3 - 1;
				long next = pack(x, z);

				if (chunks.containsKey(next)) {
					continue;
				}

				if (coast.contains(next) || !land.isIsland(x, z)) {
					coast.add(next);
				} else {
					chunks.put(next, -1);
					waiting.add(next);
				}
			}
		}

		boolean isVast = chunks.size() > MAX_ISLAND;
		List<Long> starts = chunks.keySet().stream().filter(chunk -> land.isStart(unpackX(chunk), unpackZ(chunk))).toList();
		starts.forEach(start -> answers.put(start, isVast ? VAST : NONE));

		if (isVast) {
			return VAST;
		}

		long own = pack(startX, startZ);
		Map.Entry<Long, Site> hut = chunks.size() < MIN_ISLAND ? null : findOnIsland(land, chunks, coast, starts);

		if (hut == null) {
			return NONE;
		}

		Answer answer = new Answer(hut.getValue(), false);
		answers.put(hut.getKey(), answer);
		return hut.getKey() == own ? answer : NONE;
	}

	/** The best place of an island, and the start chunk that it belongs to. */
	private static Map.@Nullable Entry<Long, Site> findOnIsland(Land land, Map<Long, Integer> chunks, Set<Long> coast, List<Long> starts) {
		int deepest = measureInland(chunks, coast);
		long middleX = Math.round(chunks.keySet().stream().mapToInt(HutSites::unpackX).average().orElse(0.0));
		long middleZ = Math.round(chunks.keySet().stream().mapToInt(HutSites::unpackZ).average().orElse(0.0));
		// Far from the coast first, and near the middle if there are several. The rest only settles draws.
		Comparator<Long> order = Comparator.<Long>comparingInt(chunk -> -chunks.get(chunk))
				.thenComparingLong(chunk -> square(unpackX(chunk) - middleX) + square(unpackZ(chunk) - middleZ))
				.thenComparingLong(chunk -> chunk);
		Map.Entry<Long, Rated> best = findBest(land, starts.stream().sorted(order).toList(), chunks, deepest, null);
		Map<Long, Long> startOf = new HashMap<>();

		if (best == null || best.getValue().score >= WET) {
			// None of the start chunks is a good place. One of them builds the hut a little further away.
			Set<Long> isStart = new HashSet<>(starts);
			List<Long> others = new ArrayList<>();

			for (long chunk : chunks.keySet()) {
				Long nearest = isStart.contains(chunk) ? null : findNearestStart(chunk, isStart);

				if (nearest != null) {
					others.add(chunk);
					startOf.put(chunk, nearest);
				}
			}

			others.sort(order);
			best = findBest(land, others, chunks, deepest, best);
		}

		return best == null ? null : Map.entry(startOf.getOrDefault(best.getKey(), best.getKey()), best.getValue().site);
	}

	/** Fills in how many chunks away from the coast each chunk is, and returns the largest distance. */
	private static int measureInland(Map<Long, Integer> chunks, Set<Long> coast) {
		List<Long> ring = List.copyOf(coast);
		int inland = 0;

		while (true) {
			List<Long> next = new ArrayList<>();
			inland++;

			for (long chunk : ring) {
				for (int side = 0; side < 9; side++) {
					long neighbor = pack(unpackX(chunk) + side % 3 - 1, unpackZ(chunk) + side / 3 - 1);
					Integer known = chunks.get(neighbor);

					if (known != null && known < 0) {
						chunks.put(neighbor, inland);
						next.add(neighbor);
					}
				}
			}

			if (next.isEmpty()) {
				return inland - 1;
			}

			ring = next;
		}
	}

	private static @Nullable Long findNearestStart(long chunk, Set<Long> starts) {
		Long nearest = null;
		long least = Long.MAX_VALUE;

		// Always in the same order, so that a draw ends the same way each time.
		for (int x = -REACH; x <= REACH; x++) {
			for (int z = -REACH; z <= REACH; z++) {
				long start = pack(unpackX(chunk) + x, unpackZ(chunk) + z);

				if (square(x) + square(z) < least && starts.contains(start)) {
					nearest = start;
					least = square(x) + square(z);
				}
			}
		}

		return nearest;
	}

	/** Looks at the places in this order, which has the most inland first, until nothing better can come. */
	private static Map.@Nullable Entry<Long, Rated> findBest(Land land, List<Long> places, Map<Long, Integer> inland, int deepest,
			Map.@Nullable Entry<Long, Rated> best) {
		for (long chunk : places.subList(0, Math.min(MAX_LOOKS, places.size()))) {
			int coastal = deepest - inland.get(chunk);

			if (best != null && best.getValue().score <= coastal) {
				break;
			}

			Rated rated = rate(land, chunk, coastal);

			if (rated != null && (best == null || rated.score < best.getValue().score)) {
				best = Map.entry(chunk, rated);
			}
		}

		return best;
	}

	/** A hut in the middle of a square of vast land, if there is a good place. */
	private static Map.Entry<Long, Site> findInCell(Land land, int cellX, int cellZ) {
		int middleX = cellX * VAST_CELL + VAST_CELL / 2;
		int middleZ = cellZ * VAST_CELL + VAST_CELL / 2;
		List<Long> starts = new ArrayList<>();

		for (int x = middleX - VAST_CELL / 4; x < middleX + VAST_CELL / 4; x++) {
			for (int z = middleZ - VAST_CELL / 4; z < middleZ + VAST_CELL / 4; z++) {
				if (land.isStart(x, z) && land.isIsland(x, z)) {
					starts.add(pack(x, z));
				}
			}
		}

		starts.sort(Comparator.<Long>comparingLong(chunk -> square(unpackX(chunk) - middleX) + square(unpackZ(chunk) - middleZ)).thenComparingLong(chunk -> chunk));
		Map<Long, Integer> inland = new HashMap<>();
		starts.forEach(chunk -> inland.put(chunk, 0));
		Map.Entry<Long, Rated> best = findBest(land, starts, inland, 0, null);
		return best == null ? Map.entry(Long.MIN_VALUE, new Site(0, 0, 0)) : Map.entry(best.getKey(), best.getValue().site);
	}

	/** Rates a hut in the middle of a chunk, 0 is best. Null if there can't be one. */
	private static @Nullable Rated rate(Land land, long chunk, int coastal) {
		int x = unpackX(chunk) * 16 + 8;
		int z = unpackZ(chunk) * 16 + 8;
		int dry = land.dryHeight();
		int[] heights = new int[FOOT.length];
		int wet = 0;

		for (int i = 0; i < FOOT.length; i++) {
			heights[i] = land.height(x + FOOT[i][0], z + FOOT[i][1]);

			if (heights[i] < dry - 1) {
				if (i == 0) {
					return null;
				}

				wet++;
			}
		}

		Arrays.sort(heights);
		int floor = Math.max(heights[FOOT.length / 2], dry);

		// In the sea it would stand on stilts.
		if (wet > 5 || !land.fits(x, floor, z)) {
			return null;
		}

		int slope = Math.max(0, heights[FOOT.length - 1] - heights[0] - 2);
		return new Rated(new Site(x, floor, z), coastal + 3 * Math.min(slope, 100) + WET * wet);
	}

	private static <T> Map<Long, T> remember() {
		return new LinkedHashMap<>(16, 0.75F, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<Long, T> eldest) {
				return size() > MAX_ANSWERS;
			}
		};
	}

	private static long square(long number) {
		return number * number;
	}

	static long pack(int x, int z) {
		return x & 0xFFFFFFFFL | (long) z << 32;
	}

	static int unpackX(long chunk) {
		return (int) chunk;
	}

	static int unpackZ(long chunk) {
		return (int) (chunk >> 32);
	}
}
