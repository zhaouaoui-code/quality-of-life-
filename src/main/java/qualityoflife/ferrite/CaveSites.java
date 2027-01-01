package qualityoflife.ferrite;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.jspecify.annotations.Nullable;

/**
 * Decides which cherry groves and pale gardens of a world have a ferrite cave, and in which chunk its middle is.
 *
 * <p>The game only asks in one chunk of each square of chunks. Small groves often have none of them, so the cave may also be
 * somewhere else in that square. Each time somebody has to look at the whole grove, in any order and from many threads, and
 * always comes to the same result, because everything here follows from the land alone. The results are only remembered to save
 * time.
 */
final class CaveSites {
	/** At least this many chunks are between the middles of two caves. */
	static final int DISTANCE = 10;
	/** In smaller groves, in chunks, the cave would mostly lie below something else. */
	static final int MIN_GROVE = 2;
	/** The largest grove whose shape is looked at. In larger ones there can be a cave in each square with sides of so many chunks. */
	static final int MAX_GROVE = 3000;
	private static final int VAST_CELL = 24;
	/** How many places are looked at closely. */
	private static final int MAX_LOOKS = 6;
	/** In the middle of large groves one place is as good as another, this many chunks away from the edge. */
	private static final int INLAND = 4;
	private static final int MAX_ANSWERS = 1 << 16;

	/** What there is to know about a world. All of it has to follow from its seed and its settings. */
	interface Land {
		long seed();

		/** The one to which the middle of this chunk belongs, or null if it is in none. */
		@Nullable CaveGrove groveAt(int chunkX, int chunkZ);

		/** The sides of the squares in which the game asks once for a cave, in chunks. */
		int square();

		/** The chunk in which the game asks for the whole square with this one. */
		long start(int chunkX, int chunkZ);

		/** Whether the ground there is dry and high enough, and nothing else is near. */
		boolean fits(int chunkX, int chunkZ);
	}

	/**
	 * @param start the chunk in which the game asks for it, which is not far away
	 * @param inland how many chunks it is away from the edge of the grove, at least 1
	 */
	record Site(int chunkX, int chunkZ, long start, int inland) {
		/** In chunks. */
		int distanceToStart() {
			return Math.max(Math.abs(chunkX - unpackX(start)), Math.abs(chunkZ - unpackZ(start)));
		}
	}

	/** @param rank of two that are too near to each other, the one with the lower number goes */
	private record Grove(@Nullable Site site, long rank, boolean isVast) {
	}

	private static final Grove VAST = new Grove(null, 0, true);

	/** What is known already about chunks in groves. */
	private final Map<Long, Grove> groves = remember();
	/** For the squares of vast land. */
	private final Map<Long, Grove> cells = remember();

	/** The cave for which the game asks in this chunk, or null if there is none. */
	synchronized @Nullable Site find(int startX, int startZ, Land land) {
		int cornerX = Math.floorDiv(startX, land.square()) * land.square();
		int cornerZ = Math.floorDiv(startZ, land.square()) * land.square();

		for (int i = 0; i < land.square() * land.square(); i++) {
			int chunkX = cornerX + i / land.square();
			int chunkZ = cornerZ + i % land.square();

			// Almost always the search ends here.
			if (land.groveAt(chunkX, chunkZ) != null) {
				Grove grove = grove(land, chunkX, chunkZ);

				if (grove.site != null && grove.site.chunkX == chunkX && grove.site.chunkZ == chunkZ && !isTooNear(land, grove)) {
					return grove.site;
				}
			}
		}

		return null;
	}

	/** Whether another one is too near to it that goes first. */
	private boolean isTooNear(Land land, Grove grove) {
		for (int x = grove.site.chunkX - DISTANCE; x <= grove.site.chunkX + DISTANCE; x++) {
			for (int z = grove.site.chunkZ - DISTANCE; z <= grove.site.chunkZ + DISTANCE; z++) {
				if (Math.hypot(x - grove.site.chunkX, z - grove.site.chunkZ) < DISTANCE && land.groveAt(x, z) != null) {
					Grove other = grove(land, x, z);

					if (other.site != null && other.site.chunkX == x && other.site.chunkZ == z && other.rank > grove.rank) {
						return true;
					}
				}
			}
		}

		return false;
	}

	private Grove grove(Land land, int chunkX, int chunkZ) {
		Grove grove = groves.get(pack(chunkX, chunkZ));

		if (grove == null) {
			grove = explore(land, chunkX, chunkZ);
		}

		return grove.isVast ? cells.computeIfAbsent(pack(Math.floorDiv(chunkX, VAST_CELL), Math.floorDiv(chunkZ, VAST_CELL)), cell -> chooseInCell(land, unpackX(cell), unpackZ(cell))) : grove;
	}

	/** Looks at the whole grove, and remembers the answer for all of its chunks. */
	private Grove explore(Land land, int firstX, int firstZ) {
		CaveGrove kind = land.groveAt(firstX, firstZ);
		Map<Long, Integer> chunks = new HashMap<>();
		ArrayDeque<Long> waiting = new ArrayDeque<>();
		List<Long> edge = new ArrayList<>();
		chunks.put(pack(firstX, firstZ), 0);
		waiting.add(pack(firstX, firstZ));

		while (!waiting.isEmpty() && chunks.size() <= MAX_GROVE) {
			long chunk = waiting.poll();
			boolean isEdge = false;

			for (int side = 0; side < 9; side++) {
				int x = unpackX(chunk) + side % 3 - 1;
				int z = unpackZ(chunk) + side / 3 - 1;

				if (chunks.containsKey(pack(x, z))) {
					continue;
				}

				if (land.groveAt(x, z) == kind) {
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

		Grove grove = chunks.size() > MAX_GROVE ? VAST : choose(land, kind, chunks, edge);
		chunks.keySet().forEach(chunk -> groves.put(chunk, grove));
		return grove;
	}

	private static Grove choose(Land land, CaveGrove kind, Map<Long, Integer> chunks, List<Long> edge) {
		// Whichever chunk was asked first, this one is always the same.
		Random random = new Random(land.seed() ^ chunks.keySet().stream().min(Comparator.naturalOrder()).orElseThrow() * 0x9E3779B97F4A7C15L);
		long rank = random.nextLong();

		if (chunks.size() < MIN_GROVE || random.nextDouble() >= kind.share) {
			return new Grove(null, rank, false);
		}

		measureInland(chunks, edge);
		long salt = random.nextLong();
		// Large ones reach so far that they have to be where the game asks for them.
		List<Long> order = chunks.keySet().stream().sorted(Comparator.<Long>comparingInt(chunk -> -Math.min(INLAND, chunks.get(chunk)))
				.thenComparingInt(chunk -> land.start(unpackX(chunk), unpackZ(chunk)) == chunk ? 0 : 1).thenComparingLong(chunk -> new Random(chunk ^ salt).nextLong()).thenComparingLong(chunk -> chunk)).limit(MAX_LOOKS).toList();

		for (long chunk : order) {
			if (land.fits(unpackX(chunk), unpackZ(chunk))) {
				return new Grove(new Site(unpackX(chunk), unpackZ(chunk), land.start(unpackX(chunk), unpackZ(chunk)), chunks.get(chunk)), rank, false);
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

		double dice = random.nextDouble();

		for (int attempt = 0; attempt < 8 * MAX_LOOKS; attempt++) {
			// Not near the edge of the square, because the next one may have one as well.
			int x = cellX * VAST_CELL + DISTANCE / 2 + random.nextInt(VAST_CELL - DISTANCE);
			int z = cellZ * VAST_CELL + DISTANCE / 2 + random.nextInt(VAST_CELL - DISTANCE);
			CaveGrove kind = land.start(x, z) == pack(x, z) ? land.groveAt(x, z) : null;

			if (kind != null && dice < kind.share && land.fits(x, z)) {
				return new Grove(new Site(x, z, pack(x, z), INLAND), rank, false);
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

	static long pack(int x, int z) {
		return x & 0xFFFFFFFFL | (long) z << 32;
	}

	private static int unpackX(long chunk) {
		return (int) chunk;
	}

	private static int unpackZ(long chunk) {
		return (int) (chunk >> 32);
	}
}
