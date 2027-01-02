package qualityoflife.colory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import qualityoflife.building.BiomeFilter;
import qualityoflife.building.BuildingSearch;
import qualityoflife.ferrite.Ferrite;

/** TEMPORARY: the old and the new search in turns. */
public final class ColoryTimes {
	private final ServerLevel level;
	private final Map<String, List<Double>> times = new TreeMap<>();
	private final Map<String, Integer> counts = new TreeMap<>();
	private final Map<String, List<Integer>> heights = new TreeMap<>();
	private boolean isCounted;

	public ColoryTimes(ServerLevel level) {
		this.level = level;
	}

	private <T> T time(String name, Supplier<T> work) {
		long start = System.nanoTime();
		T result = work.get();

		if (isCounted) {
			times.computeIfAbsent(name, any -> new ArrayList<>()).add((System.nanoTime() - start) / 1e6);
		}

		return result;
	}

	private Structure.GenerationContext context(NoiseBasedChunkGenerator generator, RandomState random, long seed, ChunkPos chunk) {
		return new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random,
				level.getStructureTemplateManager(), seed, chunk, level, level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Colory.KEY).value().biomes()::contains);
	}

	public void run(NoiseBasedChunkGenerator generator, long seed, int places) {
		RandomState random = RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
		ChunkGeneratorStructureState state = generator.createState(level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET), random, seed);
		ColoryCheck.load(random, state);
		RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement) state.getPlacementsForStructure(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Colory.KEY)).getFirst();

		for (int i = -10; i < places; i++) {
			isCounted = i >= 0;
			Clock.isOn = isCounted;
			int number = Math.floorMod(i, places);
			ChunkPos chunk = placement.getPotentialStructureChunk(seed, (number % 10 - 5) * placement.spacing(), (number / 10 - 5) * placement.spacing());

			OldColoryStructure.Place old = null;
			ColoryStructure.Place[] found = new ColoryStructure.Place[VARIANTS.length];

			for (int step = 0; step <= VARIANTS.length; step++) {
				int turn = Math.floorMod(i + step, VARIANTS.length + 1);

				if (turn == VARIANTS.length) {
					old = time("all old", () -> OldColoryStructure.find(context(generator, random, seed, chunk), generator));
				} else {
					choose(turn);
					Clock.isOn = isCounted && turn == CLOCKED;
					found[turn] = time("all new " + turn, () -> ColoryStructure.find(context(generator, random, seed, chunk), generator));
				}
			}

			Clock.isOn = false;

			if (isCounted) {
				if (old != null) {
					heights.computeIfAbsent("old", any -> new ArrayList<>()).add(old.site().y());
					times.computeIfAbsent("score old", any -> new ArrayList<>()).add(old.site().score());
				}

				for (int turn = 0; turn < VARIANTS.length; turn++) {
					ColoryStructure.Place one = found[turn];
					counts.merge(turn + " " + (old != null && one != null ? "both" : old != null ? "only old" : one != null ? "only new" : "none"), 1, Integer::sum);

					if (one != null) {
						heights.computeIfAbsent("new " + turn, any -> new ArrayList<>()).add(one.site().y());
						times.computeIfAbsent("score new " + turn, any -> new ArrayList<>()).add(one.site().score());
						counts.merge(turn + " " + judge(context(generator, random, seed, chunk), generator, one), 1, Integer::sum);
					} else if (old != null) {
						choose(turn);
						counts.merge(turn + " missed: " + explain(context(generator, random, seed, chunk), generator, old.site()), 1, Integer::sum);
					}
				}
			}
		}

		System.out.println("PLAYTHROUGH measured: " + seed + " " + heights.entrySet().stream().map(entry -> entry.getKey() + ": " + entry.getValue().size()).toList());
	}

	/** Distance, edge, shifts, looks. */
	private static final int[][] VARIANTS = {{16, 8, 0, 4}, {16, 8, 2, 4}, {12, 8, 2, 4}, {12, 16, 2, 4}, {8, 16, 2, 4}, {12, 16, 4, 8}};
	private static final int CLOCKED = 3;

	private static void choose(int variant) {
		Clock.distance = VARIANTS[variant][0];
		Clock.edge = VARIANTS[variant][1];
		Clock.shifts = VARIANTS[variant][2];
		Clock.looks = VARIANTS[variant][3];
	}

	/** Why a place that the old search found was not found. */
	private static String explain(Structure.GenerationContext context, NoiseBasedChunkGenerator generator, OldColorySites.Site old) {
		ChunkPos chunk = context.chunkPos();

		try (LandAhead land = new LandAhead(context, generator, new BoundingBox(chunk.getMiddleBlockX() - 48, -50, chunk.getMiddleBlockZ() - 48, chunk.getMiddleBlockX() + 48, 50, chunk.getMiddleBlockZ() + 48))) {
			Rooms rooms = new Rooms(land);
			ColorySites.Site site = new ColorySites.Site(old.x(), old.y(), old.z(), old.turn(), 0.0);
			double best = 0.0;

			for (int i = 0; i < 9 * 9 * 7 * 3; i++) {
				best = Math.max(best, new ColorySites(rooms).lookAt(old.x() + i % 9 - 4, old.y() + i / 81 % 7 - 3, old.z() + i / 9 % 9 - 4, Math.floorMod(old.turn() + i / 567 - 1, 16)));
			}

			List<ColorySites.Site> sites = rooms.findSites(0);
			boolean isNear = sites.stream().anyMatch(other -> Math.abs(other.x() - old.x()) + Math.abs(other.z() - old.z()) < 12 && Math.abs(other.y() - old.y()) < 6);
			return (ColoryStructure.look(land, rooms, site, 0) != null ? "good if looked at" : rooms.isDry(site) ? "bad" : "wet") + (best > 0.0 ? ", seen" : ", not seen") + (isNear ? ", one near" : ", none near") + (sites.size() == 16 ? ", 16 others" : "");
		}
	}

	/** With what the old search says about the same place. */
	private static String judge(Structure.GenerationContext context, NoiseBasedChunkGenerator generator, ColoryStructure.Place found) {
		OldLandAhead land = new OldLandAhead(context, generator);
		ColorySites.Site site = found.site();
		OldColorySites.Site old = new OldColorySites.Site(site.x(), site.y(), site.z(), site.turn(), 0.0);
		ColoryLand exact = land.exactly(OldColoryStructure.surroundings(new BoundingBox(new BlockPos(site.x(), site.y(), site.z())).inflatedBy(2)));
		double score = new OldColorySites(exact, 0).measure(old).score();
		return score <= 0.0 ? "WRONG wall" : Math.abs(score - site.score()) > 1e-6 ? "WRONG score" : !OldColorySites.isDry(exact, old) ? "WRONG wet" : !OldColoryStructure.isGood(land, old) ? "WRONG place" : "good";
	}

	/** How deep buildings and trial chambers reach. */
	public void pieces(NoiseBasedChunkGenerator generator, long seed) {
		RandomState random = RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
		ChunkGeneratorStructureState state = generator.createState(level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET), random, seed);
		Climate.Sampler climate = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);

		for (Holder<StructureSet> set : state.possibleStructureSets()) {
			String name = set.unwrapKey().orElseThrow().identifier().getPath();

			if (!(set.value().placement() instanceof RandomSpreadStructurePlacement spread) || spread.spacing() < 8 || name.equals("colories")) {
				continue;
			}

			List<Integer> lowest = new ArrayList<>();
			List<Integer> highest = new ArrayList<>();
			List<Integer> far = new ArrayList<>();

			for (int i = 0; i < 400; i++) {
				ChunkPos chunk = spread.getPotentialStructureChunk(seed, (i % 20 - 10) * spread.spacing(), (i / 20 - 10) * spread.spacing());

				for (var entry : set.value().structures()) {
					Structure structure = entry.structure().value();
					Structure.GenerationContext context = new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(), climate, random, level.getStructureTemplateManager(), seed, chunk, level, structure.biomes()::contains);
					structure.findValidGenerationPoint(context).ifPresent(stub -> {
						List<BoundingBox> boxes = stub.getPiecesBuilder().build().pieces().stream().map(piece -> piece.getBoundingBox()).toList();

						if (!boxes.isEmpty()) {
							lowest.add(boxes.stream().mapToInt(BoundingBox::minY).min().orElseThrow());
							highest.add(boxes.stream().mapToInt(BoundingBox::maxY).max().orElseThrow());
							far.add(boxes.stream().mapToInt(box -> Math.max(Math.max(stub.position().getX() - box.minX(), box.maxX() - stub.position().getX()), Math.max(stub.position().getZ() - box.minZ(), box.maxZ() - stub.position().getZ()))).max().orElseThrow());
						}
					});

					if (lowest.size() > 60) {
						break;
					}
				}
			}

			lowest.sort(null);
			highest.sort(null);
			far.sort(null);
			System.out.println("PLAYTHROUGH measured: pieces of " + name + " " + lowest.size() + ", lowest " + lowest.stream().limit(6).toList() + ", highest " + highest.reversed().stream().limit(6).toList() + ", far " + far.reversed().stream().limit(6).toList());
		}
	}

	/** Whether the filter ever says no where the biome is right, and how long the command takes. */
	public void biomes(NoiseBasedChunkGenerator generator, long seed) {
		RandomState random = RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
		Climate.Sampler climate = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		BiomeResolver biomes = generator.getBiomeSource().createResolver(climate);

		for (String name : List.of("ferrite_cave", "cafe", "mushroom_hut", "corn_maze")) {
			Structure structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, qualityoflife.QualityOfLife.id(name))).value();
			BiomeFilter filter = new BiomeFilter(level.registryAccess(), generator.getBiomeSource(), climate, structure.biomes());
			Random dice = new Random(5);
			int right = 0;
			int wrong = 0;
			int[][] places = new int[20000][];
			Arrays.setAll(places, i -> new int[] {dice.nextInt(-60000, 60000), dice.nextInt(-60000, 60000)});
			boolean[] exact = new boolean[places.length];
			long start = System.nanoTime();

			for (int i = 0; i < places.length; i++) {
				exact[i] = structure.biomes().contains(biomes.getNoiseBiome(QuartPos.fromBlock(places[i][0]), QuartPos.fromBlock(319), QuartPos.fromBlock(places[i][1])));
			}

			long middle = System.nanoTime();

			for (int i = 0; i < places.length; i++) {
				boolean isThere = filter.isThere(places[i][0], 319, places[i][1]);
				right += exact[i] ? 1 : 0;
				wrong += exact[i] != isThere ? 1 : 0;
			}

			long end = System.nanoTime();
			if (name.equals("ferrite_cave") || name.equals("cafe")) {
				for (int i = 0; i < 400000; i++) {
					int x = dice.nextInt(-200000, 200000);
					int z = dice.nextInt(-200000, 200000);

					if (structure.biomes().contains(biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(319), QuartPos.fromBlock(z))) && !filter.isThere(x, 319, z)) {
						System.out.println("PLAYTHROUGH measured: wrong for " + name + " at " + climate.sample(QuartPos.fromBlock(x), QuartPos.fromBlock(319), QuartPos.fromBlock(z)));
					}
				}
			}

			System.out.println("PLAYTHROUGH measured: biomes of " + name + ": " + right + " of 20000, " + wrong + " wrong, " + filter + " " + (middle - start) / 20000 + " ns each, with the filter " + (end - middle) / 20000);
		}

		ChunkGeneratorStructureState state = generator.createState(level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET), random, seed);

		for (int i = 0; i < 12; i++) {
			BlockPos from = new BlockPos(20000 * (i % 4) - 30000, 70, 20000 * (i / 4) - 20000);
			String[] results = new String[2];

			for (int turn = 0; turn < 2; turn++) {
				// Each as if the world had just been opened.
				RandomState fresh = RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
				ChunkGeneratorStructureState asked = ChunkGeneratorStructureState.createForFlat(fresh, seed, ChunkPos.ZERO, generator.getBiomeSource(), state.possibleStructureSets().stream());
				long start = System.nanoTime();
				StructureStart cave = turn == (i & 1) ? new OldBuildingSearch(Ferrite.CAVE, level.registryAccess(), generator, asked, level.getStructureTemplateManager(), level, new WorldBorder(), chunk -> null).find(from, any -> true).start()
						: new BuildingSearch(Ferrite.CAVE, level.registryAccess(), generator, asked, level.getStructureTemplateManager(), level, new WorldBorder(), chunk -> null).find(from, any -> true).start();
				results[turn == (i & 1) ? 0 : 1] = (System.nanoTime() - start) / 1000000 + " ms for " + (cave == null ? "none" : cave.getChunkPos() + ", " + (int) Math.hypot(cave.getChunkPos().getMiddleBlockX() - from.getX(), cave.getChunkPos().getMiddleBlockZ() - from.getZ()) + " blocks away");
			}

			System.out.println("PLAYTHROUGH measured: the nearest ferrite cave from " + from.toShortString() + ": old " + results[0] + ", new " + results[1]);
		}
	}

	public void print() {
		heights.values().forEach(list -> list.sort(null));
		counts.forEach((name, count) -> System.out.println("PLAYTHROUGH measured: count " + name + " = " + count));
		System.out.println("PLAYTHROUGH measured: counts " + Clock.COUNTS);
		Stream.of(times, Clock.TIMES).flatMap(all -> all.entrySet().stream()).forEach(entry -> {
			double[] sorted = entry.getValue().stream().mapToDouble(Double::doubleValue).sorted().toArray();
			double sum = Arrays.stream(sorted).sum();
			System.out.println("PLAYTHROUGH measured: time of %s: %.2f ms for each place; %d times, %.3f on average, %.3f in the middle, %.3f of 20 more, %.3f at most".formatted(entry.getKey(), sum / times.get("all old").size(), sorted.length, sum / sorted.length,
					sorted[sorted.length / 2], sorted[sorted.length * 19 / 20], sorted[sorted.length - 1]));
		});
	}
}
