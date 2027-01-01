package qualityoflife.ferrite;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

/**
 * Decides which cherry groves of a world have a ferrite cave, and in which chunk it starts.
 *
 * <p>The game asks for each start chunk by itself, in any order and from many threads. So whoever is asked first looks at the
 * whole grove, and always comes to the same result, because everything here follows from the land alone. The results are only
 * remembered to save time.
 */
final class CaveSites {
	/** At least this many chunks are between the middles of two caves. */
	static final int DISTANCE = 10;
	/** In smaller groves, in chunks, the cave would mostly lie below something else. */
	static final int MIN_GROVE = 4;
	/** The largest grove whose shape is looked at. In larger ones there can be a cave in each square with sides of so many chunks. */
	static final int MAX_GROVE = 3000;
	private static final int VAST_CELL = 24;
	/** How many of the groves have one, as far as there is a good place for it. */
	private static final double SHARE = 0.62;
	/** How many places are looked at closely. */
	private static final int MAX_LOOKS = 6;
	/** In the middle of large groves one place is as good as another, this many chunks away from the edge. */
	private static final int INLAND = 4;
	private static final int MAX_ANSWERS = 1 << 15;

	/** What there is to know about a world. All of it has to follow from its seed and its settings. */
	interface Land {
		long seed();

		/** Whether the middle of this chunk belongs to a cherry grove. */
		boolean isGrove(int chunkX, int chunkZ);

		/** Whether the game asks for a cave in this chunk. */
		boolean isStart(int chunkX, int chunkZ);

		/** Whether the ground there is dry and high enough, and nothing else is near. */
		boolean fits(int chunkX, int chunkZ);
	}

	/** @param inland how many chunks it is away from the edge of the grove, at least 1 */
	record Site(int chunkX, int chunkZ, int inland) {
	}

	/** @param rank of two that are too near to each other, the one with the lower number goes */
	private record Grove(@Nullable Site site, long rank, boolean isVast) {
	}

	private static final Grove VAST = new Grove(null, 0, true);

	/** What is known already for start chunks. */
	private final Map<Long, Grove> groves = remember();
	/** For the squares of vast land. */
	private final Map<Long, Grove> cells = remember();

	/** The cave that starts in this chunk, or null if none starts here. */
	synchronized @Nullable Site find(int chunkX, int chunkZ, Supplier<Land> landOfWorld) {
		Grove grove = groves.get(pack(chunkX, chunkZ));

		// Almost always the search ends here.
		if (grove != null && !grove.isVast && (grove.site == null || grove.site.chunkX != chunkX || grove.site.chunkZ != chunkZ)) {
			return null;
		}

		Land land = landOfWorld.get();
		grove = grove(land, chunkX, chunkZ);
		Site site = grove.site;

		if (site == null || site.chunkX != chunkX || site.chunkZ != chunkZ) {
			return null;
		}

		for (int x = chunkX - DISTANCE; x <= chunkX + DISTANCE; x++) {
			for (int z = chunkZ - DISTANCE; z <= chunkZ + DISTANCE; z++) {
				if (Math.hypot(x - chunkX, z - chunkZ) < DISTANCE && land.isStart(x, z) && land.isGrove(x, z)) {
					Grove other = grove(land, x, z);

					if (other.site != null && other.site.chunkX == x && other.site.chunkZ == z && other.rank > grove.rank) {
						return null;
					}
				}
			}
		}

		return site;
	}

	private Grove grove(Land land, int startX, int startZ) {
		Grove grove = groves.get(pack(startX, startZ));

		if (grove == null) {
			grove = explore(land, startX, startZ);
		}

		return grove.isVast ? cells.computeIfAbsent(pack(Math.floorDiv(startX, VAST_CELL), Math.floorDiv(startZ, VAST_CELL)), cell -> chooseInCell(land, unpackX(cell), unpackZ(cell))) : grove;
	}

	/** Looks at the whole grove, and remembers the answer for all of its start chunks. */
	private Grove explore(Land land, int startX, int startZ) {
		Map<Long, Integer> chunks = new HashMap<>();
		ArrayDeque<Long> waiting = new ArrayDeque<>();
		List<Long> edge = new ArrayList<>();
		chunks.put(pack(startX, startZ), 0);
		waiting.add(pack(startX, startZ));

		while (!waiting.isEmpty() && chunks.size() <= MAX_GROVE) {
			long chunk = waiting.poll();
			boolean isEdge = false;

			for (int side = 0; side < 9; side++) {
				int x = unpackX(chunk) + side % 3 - 1;
				int z = unpackZ(chunk) + side / 3 - 1;

				if (chunks.containsKey(pack(x, z))) {
					continue;
				}

				if (land.isGrove(x, z)) {
					chunks.put(pack(x, z), 0);
					waiting.add(pack(x, z));
				} else {
					isEdge = true;
				}
			}

			if (isEdge) {
				edge.add(chunk);
			}
		}

		List<Long> starts = chunks.keySet().stream().filter(chunk -> land.isStart(unpackX(chunk), unpackZ(chunk))).toList();
		Grove grove = chunks.size() > MAX_GROVE ? VAST : choose(land, chunks, edge, starts);
		starts.forEach(start -> groves.put(start, grove));
		return grove;
	}

	private static Grove choose(Land land, Map<Long, Integer> chunks, List<Long> edge, List<Long> starts) {
		// Whichever chunk was asked first, this one is always the same.
		Random random = new Random(land.seed() ^ chunks.keySet().stream().min(Comparator.naturalOrder()).orElseThrow() * 0x9E3779B97F4A7C15L);
		long rank = random.nextLong();

		if (chunks.size() < MIN_GROVE || random.nextDouble() >= SHARE) {
			return new Grove(null, rank, false);
		}

		measureInland(chunks, edge);
		long salt = random.nextLong();
		List<Long> order = starts.stream().sorted(Comparator.<Long>comparingInt(chunk -> -Math.min(INLAND, chunks.get(chunk)))
				.thenComparingLong(chunk -> new Random(chunk ^ salt).nextLong()).thenComparingLong(chunk -> chunk)).limit(MAX_LOOKS).toList();

		for (long chunk : order) {
			if (land.fits(unpackX(chunk), unpackZ(chunk))) {
				return new Grove(new Site(unpackX(chunk), unpackZ(chunk), chunks.get(chunk)), rank, false);
			}
		}

		return new Grove(null, rank, false);
	}

	/** Fills in how far each chunk is away from the edge. */
	private static void measureInland(Map<Long, Integer> chunks, List<Long> edge) {
		ArrayDeque<Long> waiting = new ArrayDeque<>(edge);
		edge.forEach(chunk -> chunks.put(chunk, 1));

		while (!waiting.isEmpty()) {
			long chunk = waiting.poll();

			for (int side = 0; side < 9; side++) {
				long next = pack(unpackX(chunk) + side % 3 - 1, unpackZ(chunk) + side / 3 - 1);

				if (chunks.getOrDefault(next, -1) == 0) {
					chunks.put(next, chunks.get(chunk) + 1);
					waiting.add(next);
				}
			}
		}
	}

	private static Grove chooseInCell(Land land, int cellX, int cellZ) {
		Random random = new Random(land.seed() ^ pack(cellX, cellZ) * 0x9E3779B97F4A7C15L);
		long rank = random.nextLong();

		if (random.nextDouble() < SHARE) {
			for (int attempt = 0; attempt < 8 * MAX_LOOKS; attempt++) {
				// Not near the edge of the square, because the next one may have one as well.
				int x = cellX * VAST_CELL + DISTANCE / 2 + random.nextInt(VAST_CELL - DISTANCE);
				int z = cellZ * VAST_CELL + DISTANCE / 2 + random.nextInt(VAST_CELL - DISTANCE);

				if (land.isStart(x, z) && land.isGrove(x, z) && land.fits(x, z)) {
					return new Grove(new Site(x, z, INLAND), rank, false);
				}
			}
		}

		return new Grove(null, rank, false);
	}

	private static <T> Map<Long, T> remember() {
		return new LinkedHashMap<>(16, 0.75F, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<Long, T> eldest) {
				return size() > MAX_ANSWERS;
			}
		};
	}

	private static long pack(int x, int z) {
		return x & 0xFFFFFFFFL | (long) z << 32;
	}

	private static int unpackX(long chunk) {
		return (int) chunk;
	}

	private static int unpackZ(long chunk) {
		return (int) (chunk >> 32);
	}
}
