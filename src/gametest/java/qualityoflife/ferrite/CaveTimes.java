package qualityoflife.ferrite;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import qualityoflife.building.LandColumns;

/** TEMPORARY: whether the caves and the columns of the land are still the same ones, and how long they take. */
public final class CaveTimes {
	private static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(-64, 384);

	private CaveTimes() {
	}

	private static RandomState random(ServerLevel level, NoiseBasedChunkGenerator generator, long seed) {
		return RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
	}

	private static Structure.GenerationContext context(ServerLevel level, NoiseBasedChunkGenerator generator, RandomState random, long seed, ChunkPos chunk, Structure structure) {
		return new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random,
				level.getStructureTemplateManager(), seed, chunk, HEIGHT, structure.biomes()::contains);
	}

	private static StructureStart ask(ServerLevel level, NoiseBasedChunkGenerator generator, RandomState random, long seed, ChunkPos chunk, Holder<Structure> holder, Structure structure) {
		return structure.generate(holder, Level.OVERWORLD, level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random, level.getStructureTemplateManager(), seed, chunk, 0, HEIGHT, structure.biomes()::contains);
	}

	private static String tag(ServerLevel level, StructureStart start) {
		return start.isValid() ? start.getPieces().size() + " " + start.getPieces().getFirst().createTag(StructurePieceSerializationContext.fromLevel(level)) : "none";
	}

	/** All squares near groves up to so many chunks away, old and new in turns. */
	public static void compare(ServerLevel level, NoiseBasedChunkGenerator generator, long seed, int radius, int most) {
		Holder<Structure> holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Ferrite.CAVE);
		FerriteCaveStructure structure = (FerriteCaveStructure) holder.value();
		OldFerriteCaveStructure old = new OldFerriteCaveStructure(new Structure.StructureSettings.Builder(structure.biomes()).generationStep(structure.step()).terrainAdapation(structure.terrainAdaptation()).build());
		RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement) level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements()
				.filter(set -> set.value().structures().stream().anyMatch(entry -> entry.structure().value() == structure)).findFirst().orElseThrow().value().placement();
		RandomState oldRandom = random(level, generator, seed);
		RandomState newRandom = random(level, generator, seed);
		BiomeResolver biomes = generator.getBiomeSource().createUncachedResolver(newRandom);
		List<String> wrong = new ArrayList<>();
		List<double[]> caves = new ArrayList<>();
		List<double[]> others = new ArrayList<>();
		int asked = 0;

		for (int x = -radius; x < radius && caves.size() < most; x += placement.spacing()) {
			for (int z = -radius; z < radius && caves.size() < most; z += placement.spacing()) {
				ChunkPos chunk = placement.getPotentialStructureChunk(seed, x, z);

				if (!structure.isPossible(chunk, placement.spacing(), near -> structure.biomes().contains(biomes.getNoiseBiome(QuartPos.fromBlock(near.getMiddleBlockX()), QuartPos.fromBlock(HEIGHT.getMaxY()), QuartPos.fromBlock(near.getMiddleBlockZ()))))) {
					continue;
				}

				String[] tags = new String[2];
				double[] times = new double[2];

				for (int turn = 0; turn < 2; turn++) {
					int way = (turn + asked) % 2;
					long time = System.nanoTime();
					StructureStart start = ask(level, generator, way == 0 ? oldRandom : newRandom, seed, chunk, holder, way == 0 ? old : structure);
					times[way] = (System.nanoTime() - time) / 1e6;
					tags[way] = tag(level, start);
				}

				asked++;
				(tags[0].equals("none") ? others : caves).add(times);

				if (!tags[0].equals(tags[1])) {
					wrong.add(chunk + " " + tags[0].substring(0, Math.min(200, tags[0].length())) + " but " + tags[1].substring(0, Math.min(200, tags[1].length())));
				}
			}
		}

		System.out.println("PLAYTHROUGH measured: " + (wrong.isEmpty() ? "THE SAME" : "NOT THE SAME") + " caves in seed " + seed + ": " + asked + " squares with a grove asked, " + caves.size() + " with a cave, " + wrong.size() + " wrong " + wrong.stream().limit(5).toList());
		System.out.println("PLAYTHROUGH measured: ms for a cave in seed " + seed + ": " + row("old", caves, 0) + ", " + row("new", caves, 1) + "; where none begins " + row("old", others, 0) + ", " + row("new", others, 1));
	}

	private static String row(String name, List<double[]> times, int way) {
		double[] sorted = times.stream().mapToDouble(time -> time[way]).sorted().toArray();
		return sorted.length == 0 ? name + " never" : "%s %.2f (half of them below %.2f, the slowest %.1f)".formatted(name, Arrays.stream(sorted).average().orElse(0), sorted[sorted.length / 2], sorted[sorted.length - 1]);
	}

	/** Whether the columns are those of the game, and the land with its tunnels as it was. */
	public static void columns(ServerLevel level, NoiseBasedChunkGenerator generator, long seed, int count, String name) {
		FerriteCaveStructure structure = (FerriteCaveStructure) level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Ferrite.CAVE).value();
		OldFerriteCaveStructure old = new OldFerriteCaveStructure(new Structure.StructureSettings(structure.biomes()));
		RandomState random = random(level, generator, seed);
		Random dice = new Random(seed * 31 + 7);
		int sea = generator.getSeaLevel();
		int columns = 0;
		int wrongHeight = 0;
		int low = 0;
		int wrongColumn = 0;
		int wrongTunnels = 0;
		int highest = 0;
		long[][] both = new long[2][7];
		int[] counts = new int[2];
		List<String> examples = new ArrayList<>();

		for (int i = 0; i < count; i++) {
			int x0 = dice.nextInt(-200000, 200000);
			int z0 = dice.nextInt(-200000, 200000);
			int size = i % 3 == 0 ? 60 : 176;
			Structure.GenerationContext context = context(level, generator, random, seed, new ChunkPos(x0 >> 4, z0 >> 4), structure);
			BoundingBox area = new BoundingBox(x0, CaveLand.BOTTOM, z0, x0 + size, CaveLand.BOTTOM, z0 + size);
			BoundingBox above = new BoundingBox(x0, sea, z0, x0 + size, sea, z0 + size);

			long[] times = both[i % 2];
			counts[i % 2] += 40;
			long making = System.nanoTime();
			new LandColumns(context, area).close();
			times[6] += 40 * (System.nanoTime() - making);

			try (LandColumns land = new LandColumns(context, area); LandColumns upper = new LandColumns(context, above); FerriteCaveStructure.Ground ground = structure.new Ground(structure.new Land(context, null), area)) {
				OldFerriteCaveStructure.Land before = old.new Land(context, null);

				for (int j = 0; j < 40; j++) {
					// On the corners of the cells, anywhere, and now and then outside.
					int x = x0 + (i % 2 == 0 ? dice.nextInt(size / 4) * 4 : dice.nextInt(-3, size + 3));
					int z = z0 + (i % 2 == 0 ? dice.nextInt(size / 4) * 4 : dice.nextInt(-3, size + 3));
					columns++;
					long time = System.nanoTime();
					int real = generator.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, HEIGHT, random);
					times[0] += System.nanoTime() - time;
					time = System.nanoTime();
					int mine = upper.ground(x, z);
					times[1] += System.nanoTime() - time;
					time = System.nanoTime();
					NoiseColumn blocks = generator.getBaseColumn(x, z, HEIGHT, random);
					times[2] += System.nanoTime() - time;
					time = System.nanoTime();
					NoiseColumn mines = land.column(x, z);
					times[3] += System.nanoTime() - time;
					boolean isHeightWrong = mine != real;
					boolean isColumnWrong = false;
					highest = Math.max(highest, real);
					low += mine < sea ? 1 : 0;

					for (int y = CaveLand.BOTTOM; y < 320; y++) {
						isColumnWrong |= blocks.getBlock(y) != mines.getBlock(y) && !(blocks.getBlock(y).isAir() && mines.getBlock(y).isAir());
					}

					time = System.nanoTime();
					byte[] carved = before.column(x, z);
					times[4] += System.nanoTime() - time;
					time = System.nanoTime();
					byte[] mineCarved = ground.column(x, z);
					times[5] += System.nanoTime() - time;
					boolean isTunnelWrong = !Arrays.equals(carved, mineCarved);
					wrongHeight += isHeightWrong ? 1 : 0;
					wrongColumn += isColumnWrong ? 1 : 0;
					wrongTunnels += isTunnelWrong ? 1 : 0;

					if ((isHeightWrong || isColumnWrong || isTunnelWrong) && examples.size() < 8) {
						examples.add("[" + x + " " + z + " height " + real + " not " + mine + ", column " + isColumnWrong + " tunnels " + isTunnelWrong + "]");
					}
				}
			}
		}

		System.out.println("PLAYTHROUGH measured: " + (wrongHeight + wrongColumn + wrongTunnels == 0 ? "THE SAME" : "NOT THE SAME") + " land in " + name + " " + seed + ": " + columns + " columns, wrong heights " + wrongHeight + ", columns " + wrongColumn + ", with tunnels " + wrongTunnels + ", below the sea " + low
				+ ", the highest " + highest + " " + examples);
		for (int i = 0; i < 2; i++) {
			long[] times = both[i];
			int all = counts[i] * 1000;
			System.out.println("PLAYTHROUGH measured: microseconds for each column " + (i == 0 ? "on a corner" : "anywhere") + " in " + name + " " + seed + ": height " + times[0] / all + " now " + times[1] / all + ", column " + times[2] / all + " now " + times[3] / all + ", with tunnels " + times[4] / all + " now " + times[5] / all
					+ ", to get ready " + times[6] / all);
		}
	}
}
