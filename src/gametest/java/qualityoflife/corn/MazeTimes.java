package qualityoflife.corn;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/** TEMPORARY: where the time of the search for a maze goes. */
public final class MazeTimes {
	private static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(-64, 384);

	private MazeTimes() {
	}

	static Structure.GenerationContext context(ServerLevel level, NoiseBasedChunkGenerator generator, RandomState random, long seed, ChunkPos chunk, Structure structure) {
		return new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random,
				level.getStructureTemplateManager(), seed, chunk, HEIGHT, structure.biomes()::contains);
	}

	/** @return the chunks with a maze */
	public static List<ChunkPos> phases(ServerLevel level, NoiseBasedChunkGenerator generator, long seed) {
		RandomState random = RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
		Structure maze = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).listElements().filter(one -> one.value() instanceof CornMazeStructure).findFirst().orElseThrow().value();
		OldCornMazeStructure old = new OldCornMazeStructure(new Structure.StructureSettings(maze.biomes()));
		RandomSpreadStructurePlacement villages = (RandomSpreadStructurePlacement) level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(BuiltinStructureSets.VILLAGES).value().placement();
		List<ChunkPos> found = new ArrayList<>();
		List<String> lines = new ArrayList<>();
		long[] sums = new long[12];

		for (int i = 0; i < 100; i++) {
			ChunkPos chunk = villages.getPotentialStructureChunk(seed, (i % 10 - 5) * villages.spacing(), (i / 10 - 5) * villages.spacing());
			OldCornMazeStructure.villageTime = OldCornMazeStructure.heightTime = OldCornMazeStructure.biomeTime = OldCornMazeStructure.neighborTime = OldCornMazeStructure.placesTime = 0;
			OldCornMazeStructure.heightCount = OldCornMazeStructure.placeCount = OldCornMazeStructure.lookCount = OldCornMazeStructure.neighborCount = 0;
			long time = System.nanoTime();
			Optional<CornMazePiece> piece = old.findMaze(context(level, generator, random, seed, chunk, maze));
			time = System.nanoTime() - time;
			int kind = piece.isPresent() ? 0 : OldCornMazeStructure.placeCount > 0 ? 1 : 2;
			sums[kind * 4]++;
			sums[kind * 4 + 1] += time;
			sums[kind * 4 + 2] += OldCornMazeStructure.villageTime;
			sums[kind * 4 + 3] += OldCornMazeStructure.heightTime;

			if (piece.isPresent()) {
				found.add(chunk);
			}

			if (kind < 2 && i % 4 == 0) {
				lines.add((piece.isPresent() ? "maze" : "none") + " all " + ms(time) + " village " + ms(OldCornMazeStructure.villageTime) + " heights " + ms(OldCornMazeStructure.heightTime) + " for " + OldCornMazeStructure.heightCount
						+ ", places " + OldCornMazeStructure.placeCount + " in " + ms(OldCornMazeStructure.placesTime) + ", looks " + OldCornMazeStructure.lookCount + ", biomes " + ms(OldCornMazeStructure.biomeTime) + " neighbours " + ms(OldCornMazeStructure.neighborTime) + " for " + OldCornMazeStructure.neighborCount);
			}
		}

		lines.forEach(line -> System.out.println("PLAYTHROUGH measured: " + seed + " " + line));
		System.out.println("PLAYTHROUGH measured: seed " + seed + ": with a maze " + row(sums, 0) + "; only a village " + row(sums, 4) + "; nothing " + row(sums, 8));
		return found;
	}

	private static String row(long[] sums, int from) {
		long count = Math.max(1, sums[from]);
		return sums[from] + " times, " + ms(sums[from + 1] / count) + " each, village " + ms(sums[from + 2] / count) + ", heights " + ms(sums[from + 3] / count);
	}

	static String ms(long nanos) {
		return "%.2f ms".formatted(nanos / 1e6);
	}
}
