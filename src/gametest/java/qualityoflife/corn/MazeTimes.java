package qualityoflife.corn;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/** TEMPORARY: whether the mazes are still the same ones, and how long it takes to find them. */
public final class MazeTimes {
	private static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(-64, 384);

	private MazeTimes() {
	}

	private record World(ServerLevel level, NoiseBasedChunkGenerator generator, long seed) {
		RandomState random() {
			return RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
		}

		Holder<Structure> maze() {
			return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).listElements().filter(one -> one.value() instanceof CornMazeStructure).findFirst().orElseThrow();
		}

		Structure.GenerationContext context(RandomState random, ChunkPos chunk) {
			return new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random,
					level.getStructureTemplateManager(), seed, chunk, HEIGHT, maze().value().biomes()::contains);
		}

		ChunkGeneratorStructureState state(RandomState random, boolean hasMazes) {
			return ChunkGeneratorStructureState.createForFlat(random, seed, ChunkPos.ZERO, generator.getBiomeSource(), level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements()
					.filter(set -> !set.is(BuiltinStructureSets.STRONGHOLDS) && (hasMazes || set.value().structures().stream().noneMatch(entry -> entry.structure().value() instanceof CornMazeStructure))).map(set -> (Holder<StructureSet>) set));
		}

		ProtoChunk starts(ChunkGeneratorStructureState state, ChunkPos pos) {
			ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, HEIGHT, PalettedContainerFactory.create(level.registryAccess()), null);
			generator.createStructures(level.registryAccess(), state, level.structureManager(), chunk, level.getStructureTemplateManager(), Level.OVERWORLD);
			return chunk;
		}

		String tag(Optional<CornMazePiece> piece) {
			return piece.map(one -> one.createTag(StructurePieceSerializationContext.fromLevel(level)).toString()).orElse("none");
		}

		String tag(StructureStart start) {
			return tag(start == null || !start.isValid() ? Optional.empty() : Optional.of(CornMazePiece.of(start)));
		}

		StructureStart ask(RandomState random, ChunkPos chunk) {
			Holder<Structure> maze = maze();
			return maze.value().generate(maze, Level.OVERWORLD, level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random, level.getStructureTemplateManager(), seed, chunk, 0, HEIGHT, maze.value().biomes()::contains);
		}
	}

	public static void order(ServerLevel level, NoiseBasedChunkGenerator generator) {
		World world = new World(level, generator, 1L);
		System.out.println("PLAYTHROUGH measured: the game asks in this order " + world.state(world.random(), true).possibleStructureSets().stream().map(set -> set.unwrapKey().orElseThrow().identifier().toString()).toList());
		System.out.println("PLAYTHROUGH measured: and in a new world " + ChunkGeneratorStructureState.createForNormal(world.random(), 1L, ChunkPos.ZERO, generator.getBiomeSource(), level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET)).possibleStructureSets().stream().map(set -> set.unwrapKey().orElseThrow().identifier().toString()).toList());
	}

	/** Asks for all villages in a square with sides of so many, old and new, in different ways and in turns. */
	public static void compare(ServerLevel level, NoiseBasedChunkGenerator generator, long seed, int side, boolean isPicture) {
		World world = new World(level, generator, seed);
		RandomSpreadStructurePlacement villages = (RandomSpreadStructurePlacement) level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(BuiltinStructureSets.VILLAGES).value().placement();
		OldCornMazeStructure old = new OldCornMazeStructure(new Structure.StructureSettings(world.maze().value().biomes()));
		RandomState oldRandom = world.random();
		RandomState newRandom = world.random();
		RandomState chunkRandom = world.random();
		RandomState bareRandom = world.random();
		ChunkGeneratorStructureState all = world.state(chunkRandom, true);
		ChunkGeneratorStructureState bare = world.state(bareRandom, false);
		List<ChunkPos> chunks = new ArrayList<>();
		List<String> right = new ArrayList<>();
		List<String> wrong = new ArrayList<>();
		// Old, new asked from somewhere else, the whole chunk, and the chunk without mazes.
		List<double[]> times = new ArrayList<>();
		int mazes = 0;
		int places = 0;

		for (int i = 0; i < side * side; i++) {
			ChunkPos chunk = villages.getPotentialStructureChunk(seed, (i % side - side / 2) * villages.spacing(), (i / side - side / 2) * villages.spacing());
			String[] tags = new String[3];
			double[] time = new double[4];
			OldCornMazeStructure.lastPlaces = List.of();

			for (int turn = 0; turn < 4; turn++) {
				int way = (turn + i) % 4;
				long start = System.nanoTime();

				switch (way) {
					case 0 -> tags[0] = world.tag(old.findMaze(world.context(oldRandom, chunk)));
					case 1 -> tags[1] = world.tag(world.ask(newRandom, chunk));
					case 2 -> tags[2] = world.tag(world.starts(all, chunk).getStartForStructure(world.maze().value()));
					default -> world.starts(bare, chunk);
				}

				time[way] = (System.nanoTime() - start) / 1e6;
			}

			chunks.add(chunk);
			right.add(tags[0]);
			mazes += tags[0].equals("none") ? 0 : 1;

			if (!tags[0].equals(tags[1]) || !tags[0].equals(tags[2])) {
				wrong.add(chunk + ": " + tags[0] + " but " + tags[1] + " and " + tags[2]);
			}

			if (!OldCornMazeStructure.lastPlaces.isEmpty()) {
				places++;
				times.add(time);

				if (isPicture) {
					OldCornMazeStructure.isPicture = true;
					old.findMaze(world.context(oldRandom, chunk));
					OldCornMazeStructure.isPicture = false;
					picture(world, oldRandom, chunk, OldCornMazeStructure.lastPlaces, tags[0]);
				}
			}
		}

		System.out.println("PLAYTHROUGH measured: " + (wrong.isEmpty() ? "THE SAME" : "NOT THE SAME") + " mazes in seed " + seed + ": " + chunks.size() + " chunks asked, " + places + " with a village, " + mazes + " with a maze, " + wrong.size() + " wrong" + (wrong.isEmpty() ? "" : " " + String.join("; ", wrong).substring(0, Math.min(1500, String.join("; ", wrong).length()))));
		System.out.println("PLAYTHROUGH measured: ms for the chunk of a village in seed " + seed + ": " + row("the old search", times, 0) + row(", the new one from elsewhere", times, 1) + row(", the whole chunk now", times, 2) + row(", without mazes", times, 3)
				+ ", the maze itself in the chunk " + "%.1f".formatted(times.stream().mapToDouble(time -> time[2] - time[3]).average().orElse(0)));
		System.out.println("PLAYTHROUGH measured: from many threads in seed " + seed + ": " + threads(world, chunks, right) + " wrong");
	}

	private static String row(String name, List<double[]> times, int way) {
		double[] sorted = times.stream().mapToDouble(time -> time[way]).sorted().toArray();
		return sorted.length == 0 ? name + " never" : "%s %.1f (half of them below %.1f, the slowest %.1f)".formatted(name, Arrays.stream(sorted).average().orElse(0), sorted[sorted.length / 2], sorted[sorted.length - 1]);
	}

	/** All of them at once, each three times, in any order, half of them as the game does it. */
	private static int threads(World world, List<ChunkPos> chunks, List<String> right) {
		RandomState random = world.random();
		ChunkGeneratorStructureState state = world.state(random, true);
		List<Integer> work = new ArrayList<>();

		for (int i = 0; i < 3 * chunks.size(); i++) {
			work.add(i);
		}

		Collections.shuffle(work, new Random(world.seed));
		ConcurrentHashMap<Integer, String> answers = new ConcurrentHashMap<>();
		ExecutorService threads = Executors.newFixedThreadPool(8);

		try {
			List<Future<?>> waiting = new ArrayList<>();
			work.forEach(i -> waiting.add(threads.submit(() -> answers.put(i, i % 2 == 0 ? world.tag(world.ask(random, chunks.get(i % chunks.size()))) : world.tag(world.starts(state, chunks.get(i % chunks.size())).getStartForStructure(world.maze().value()))))));

			for (Future<?> one : waiting) {
				one.get();
			}
		} catch (Exception problem) {
			throw new IllegalStateException(problem);
		} finally {
			threads.shutdown();
		}

		return (int) work.stream().filter(i -> !answers.get(i).equals(right.get(i % chunks.size()))).count();
	}

	/** The land and the places beside a village, to try out on them in which order it is best to look. */
	private static void picture(World world, RandomState random, ChunkPos chunk, List<int[]> places, String maze) {
		int minX = places.stream().mapToInt(place -> place[0]).min().orElseThrow() - 20;
		int minZ = places.stream().mapToInt(place -> place[1]).min().orElseThrow() - 20;
		int sizeX = (places.stream().mapToInt(place -> place[0]).max().orElseThrow() + 20 - minX) / 4 + 1;
		int sizeZ = (places.stream().mapToInt(place -> place[1]).max().orElseThrow() + 20 - minZ) / 4 + 1;
		byte[] heights = new byte[sizeX * sizeZ];

		for (int i = 0; i < heights.length; i++) {
			int height = world.generator.getFirstOccupiedHeight(minX + i / sizeZ * 4, minZ + i % sizeZ * 4, Heightmap.Types.OCEAN_FLOOR_WG, HEIGHT, random);
			heights[i] = (byte) Math.clamp(height - 62, 0, 255);
		}

		byte[] list = new byte[places.size() * 4];

		for (int i = 0; i < places.size(); i++) {
			int[] place = places.get(i);
			list[4 * i] = (byte) ((place[0] - minX) / 4);
			list[4 * i + 1] = (byte) ((place[1] - minZ) / 4);
			list[4 * i + 2] = (byte) place[2];
			list[4 * i + 3] = (byte) (place[3] + 2 * place[4]);
		}

		String middle = maze.equals("none") ? "none" : maze.replaceAll(".*Middle:\\[I;(-?\\d+),-?\\d+,(-?\\d+)].*", "$1 $2");
		System.out.println("PLAYTHROUGH picture " + world.seed + " " + chunk.x() + " " + chunk.z() + " " + minX + " " + minZ + " " + sizeX + " " + sizeZ + " " + Base64.getEncoder().encodeToString(heights) + " " + Base64.getEncoder().encodeToString(list) + " " + middle);
	}
}
