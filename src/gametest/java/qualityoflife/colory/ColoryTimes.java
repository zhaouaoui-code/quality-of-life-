package qualityoflife.colory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.op.InterpolatedFunction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/** Where the time goes while a place for a Colory is looked for. */
public final class ColoryTimes {
	private static final int REACH = 48;
	private static final int LOWEST = -50;
	private static final int HIGHEST = 50;

	private final Map<String, List<Double>> times = new TreeMap<>();
	private final Map<String, Integer> counts = new TreeMap<>();
	private final ServerLevel level;
	private boolean isCounted;
	private DensitySampler bare;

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

	private void count(String name) {
		if (isCounted) {
			counts.merge(name, 1, Integer::sum);
		}
	}

	public void run(NoiseBasedChunkGenerator generator, long seed, int places) {
		NoiseGeneratorSettings settings = generator.generatorSettings().value();
		RandomState random = RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, settings);
		ChunkGeneratorStructureState state = generator.createState(level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET), random, seed);
		ColoryCheck.load(random, state);
		RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement) state.getPlacementsForStructure(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Colory.KEY)).getFirst();

		long start = System.nanoTime();

		try {
			bare = CompletableFuture.supplyAsync(() -> random.getSampler(corners(settings.noiseRouter().finalDensity()))).get(60, TimeUnit.SECONDS);
		} catch (InterruptedException | ExecutionException | TimeoutException problem) {
			System.out.println("PLAYTHROUGH wrong: no bare sampler, " + problem);
			bare = random.getSampler(settings.noiseRouter().finalDensity());
		}

		System.out.println("PLAYTHROUGH measured: the bare sampler took " + (System.nanoTime() - start) / 1000000 + " ms");

		for (int i = -6; i < places; i++) {
			isCounted = i >= 0;
			int number = Math.floorMod(i, places);
			ChunkPos chunk = placement.getPotentialStructureChunk(seed, (number % 10 - 5) * placement.spacing(), (number / 10 - 5) * placement.spacing());
			Structure.GenerationContext context = new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random,
					level.getStructureTemplateManager(), seed, chunk, level, level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Colory.KEY).value().biomes()::contains);
			old(context, generator);
			parts(context, generator, state);
		}
	}

	private static BoundingBox surroundings(BoundingBox middles) {
		return new BoundingBox(middles.minX() - ColorySites.SURROUNDINGS, middles.minY() - ColorySites.BELOW, middles.minZ() - ColorySites.SURROUNDINGS,
				middles.maxX() + ColorySites.SURROUNDINGS, middles.maxY() + ColorySites.ABOVE, middles.maxZ() + ColorySites.SURROUNDINGS);
	}

	/** The same as in {@link ColoryStructure}, with a clock. */
	private void old(Structure.GenerationContext context, NoiseBasedChunkGenerator generator) {
		long start = System.nanoTime();
		long seed = context.random().nextLong();
		ChunkPos chunk = context.chunkPos();
		LandAhead land = time("old 1 ferrite caves", () -> new LandAhead(context, generator));
		BoundingBox low = new BoundingBox(chunk.getMiddleBlockX() - REACH, LOWEST, chunk.getMiddleBlockZ() - REACH, chunk.getMiddleBlockX() + REACH, HIGHEST, chunk.getMiddleBlockZ() + REACH);
		BoundingBox middles = low.encapsulate(new BlockPos(low.minX(), land.highestFerriteCave(low, HIGHEST), low.minZ()));
		ColoryLand around = time("old 2 roughly", () -> land.roughly(surroundings(middles)));
		List<ColorySites.Site> sites = time("old 3 sites", () -> new ColorySites(around, seed).find(middles.minX(), middles.minY(), middles.minZ(), middles.maxX(), middles.maxY(), middles.maxZ()));
		boolean isFound = false;
		int asked = 0;
		count("places");

		for (ColorySites.Site rough : sites) {
			asked++;
			count("asked " + asked);
			ColoryLand exact = time("old 4 exactly", () -> land.exactly(surroundings(new BoundingBox(new BlockPos(rough.x(), rough.y(), rough.z())).inflatedBy(2))));

			if (!time("old 5 dry", () -> ColorySites.isDry(exact, rough))) {
				count("no: wet");
				continue;
			}

			ColorySites.Site site = time("old 6 again", () -> new ColorySites(exact, seed).again(rough).orElse(null));

			if (site == null) {
				count("no: changed by tunnels");
				continue;
			}

			if (!ColorySites.isDry(exact, site)) {
				count("no: wet again");
				continue;
			}

			boolean isGood = time("old 7 ground and biome", () -> {
				for (int deep = 0; deep <= ColorySites.DEEP; deep += ColorySites.DEEP / 2) {
					if (land.ground(site.x(deep, 0), site.z(deep, 0)) < site.y() + 12) {
						count("no: no roof");
						return false;
					}

					if (land.biome(site.x(deep, 0), site.y(), site.z(deep, 0)).is(Biomes.DEEP_DARK)) {
						count("no: deep dark");
						return false;
					}
				}

				return true;
			});

			if (!isGood) {
				continue;
			}

			BlockPos front = new BlockPos(site.x(ColorySites.DEEP, 0), site.y(), site.z(ColorySites.DEEP, 0));
			BoundingBox dome = new BoundingBox(site.x(), site.y(), site.z(), site.x(), site.y(), site.z()).inflatedBy(ColoryModel.RADIUS);

			if (time("old 8 structures", () -> land.hasStructure(dome.encapsulate(new BoundingBox(front).inflatedBy(3))))) {
				count("no: structures");
				continue;
			}

			if (time("old 9 model", () -> ColoryModel.make(seed, (x, y, z) -> exact.at(site.x() + x, site.y() + y, site.z() + z), site.wayX(), site.wayZ())) == null) {
				count("no: model");
				continue;
			}

			isFound = true;
			break;
		}

		count(isFound ? "found" : sites.isEmpty() ? "none: no large cave" : "none: no good site");

		if (isCounted) {
			times.computeIfAbsent("old 0 all", any -> new ArrayList<>()).add((System.nanoTime() - start) / 1e6);
		}
	}

	/** Without the interpolation, which only is right at the corners of its cells. */
	private static DensityFunction corners(DensityFunction function) {
		DfRewriteRule rule = new DfRewriteRule() {
			@Override
			public DensityFunction rewrite(DensityFunction one) {
				return one instanceof InterpolatedFunction interpolated ? rewrite(interpolated.input()) : one instanceof DensityFunctions.HolderHolder holder ? rewrite(holder.function().value()) : one.rewriteChildren(this);
			}
		};
		return rule.rewrite(function);
	}

	private static DensityVolume volume(BoundingBox box, int stepXz, int stepY) {
		int minX = Math.floorDiv(box.minX(), stepXz) * stepXz;
		int minY = Math.floorDiv(box.minY(), stepY) * stepY;
		int minZ = Math.floorDiv(box.minZ(), stepXz) * stepXz;
		return new DensityVolume(Math.ceilDiv(box.maxX() - minX, stepXz) + 1, Math.ceilDiv(box.maxY() - minY, stepY) + 1, Math.ceilDiv(box.maxZ() - minZ, stepXz) + 1, minX, minY, minZ, stepXz, stepY, stepXz);
	}

	private static DensityBuffer sample(DensitySampler sampler, DensityVolume volume) {
		return sample(SamplerContext.EMPTY_UNCACHED, sampler, volume);
	}

	private static DensityBuffer sample(SamplerContext context, DensitySampler sampler, DensityVolume volume) {
		DensityBuffer density = DensityBuffer.createUnpooled(volume.size());
		sampler.sampleVolume(context, density, volume);
		return density;
	}

	/** As the game does it for a chunk. */
	private static DensityBuffer cached(RandomState random, DensitySampler sampler, DensityVolume volume) {
		DensityBufferPool pool = random.acquireDensityBufferPool();

		try {
			return sample(SamplerContext.builder().useBufferArena(pool).enableCaches().build(), sampler, volume);
		} finally {
			random.releaseDensityBufferPool(pool);
		}
	}

	private static double between(DensityVolume volume, DensityBuffer density, int x, int y, int z) {
		int cellX = (x - volume.minBlockX()) / volume.stepBlockX();
		int cellY = (y - volume.minBlockY()) / volume.stepBlockY();
		int cellZ = (z - volume.minBlockZ()) / volume.stepBlockZ();
		double partX = (double) (x - volume.minBlockX() - cellX * volume.stepBlockX()) / volume.stepBlockX();
		double partY = (double) (y - volume.minBlockY() - cellY * volume.stepBlockY()) / volume.stepBlockY();
		double partZ = (double) (z - volume.minBlockZ() - cellZ * volume.stepBlockZ()) / volume.stepBlockZ();
		double sum = 0.0;

		for (int i = 0; i < 8; i++) {
			double weight = ((i & 1) == 0 ? 1.0 - partX : partX) * ((i & 2) == 0 ? 1.0 - partY : partY) * ((i & 4) == 0 ? 1.0 - partZ : partZ);

			if (weight > 0.0) {
				sum += weight * density.get(volume.indexUnchecked(cellX + (i & 1), cellY + (i >> 1 & 1), cellZ + (i >> 2)));
			}
		}

		return sum;
	}

	private void parts(Structure.GenerationContext context, NoiseBasedChunkGenerator generator, ChunkGeneratorStructureState state) {
		ChunkPos chunk = context.chunkPos();
		NoiseGeneratorSettings settings = generator.generatorSettings().value();
		RandomState random = context.randomState();
		BoundingBox box = surroundings(new BoundingBox(chunk.getMiddleBlockX() - REACH, LOWEST, chunk.getMiddleBlockZ() - REACH, chunk.getMiddleBlockX() + REACH, HIGHEST, chunk.getMiddleBlockZ() + REACH));
		BoundingBox small = surroundings(new BoundingBox(new BlockPos(chunk.getMiddleBlockX(), -20, chunk.getMiddleBlockZ())).inflatedBy(2));
		DensitySampler sampler = time("land 0 sampler", () -> random.getSampler(settings.noiseRouter().finalDensity()));
		DensityVolume all = volume(box, 1, 1);
		DensityBuffer exact = time("land 1 every block", () -> sample(sampler, all));
		DensityVolume fours = volume(box, 4, 4);
		DensityBuffer coarse = time("land 2 steps of 4 4 4", () -> sample(sampler, fours));
		DensityVolume cells = volume(box, 4, 8);
		DensityBuffer corners = time("land 3 steps of 4 8 4", () -> sample(sampler, cells));
		time("land 4 steps of 8 8 8", () -> sample(sampler, volume(box, 8, 8)));
		time("land 4 steps of 8 4 8", () -> sample(sampler, volume(box, 8, 4)));
		time("land 4 steps of 16 8 16", () -> sample(sampler, volume(box, 16, 8)));
		DensityBuffer bareCorners = time("land 5 bare 4 8 4", () -> sample(bare, cells));
		time("land 5 bare 8 8 8", () -> sample(bare, volume(box, 8, 8)));
		time("land 6 small, every block", () -> sample(sampler, volume(small, 1, 1)));
		time("land 6 small, 4 8 4", () -> sample(sampler, volume(small, 4, 8)));
		time("land 8 cached every block", () -> cached(random, sampler, all));
		time("land 8 cached 4 4 4", () -> cached(random, sampler, fours));
		time("land 8 cached 4 8 4", () -> cached(random, sampler, cells));
		time("land 8 cached 8 8 8", () -> cached(random, sampler, volume(box, 8, 8)));
		time("land 8 cached 16 8 16", () -> cached(random, sampler, volume(box, 16, 8)));
		time("land 8 cached bare 4 8 4", () -> cached(random, bare, cells));
		time("land 8 cached bare 8 8 8", () -> cached(random, bare, volume(box, 8, 8)));
		time("land 8 cached small, every block", () -> cached(random, sampler, volume(small, 1, 1)));
		time("land 8 cached small, 4 8 4", () -> cached(random, sampler, volume(small, 4, 8)));
		DensityVolume chunkVolume = new DensityVolume(16, 24, 16, chunk.getMinBlockX(), -32, chunk.getMinBlockZ(), 1, 1, 1);
		time("land 9 cached 16 24 16 blocks", () -> cached(random, sampler, chunkVolume));
		time("land 9 cached 16 384 16 blocks", () -> cached(random, sampler, new DensityVolume(16, 384, 16, chunk.getMinBlockX(), -64, chunk.getMinBlockZ(), 1, 1, 1)));
		time("land 9 cached 4 2 4 corners", () -> cached(random, sampler, new DensityVolume(4, 2, 4, chunk.getMinBlockX(), -32, chunk.getMinBlockZ(), 4, 8, 4)));
		time("land 9 cached 8 4 8 corners", () -> cached(random, sampler, new DensityVolume(8, 4, 8, chunk.getMinBlockX(), -32, chunk.getMinBlockZ(), 4, 8, 4)));
		time("land 7 1000 single ones", () -> {
			float sum = 0.0F;

			for (int i = 0; i < 1000; i++) {
				sum += sampler.sampleValue(SamplerContext.EMPTY_UNCACHED, box.minX() + i % 10 * 12, box.minY() + i / 10 % 10 * 8, box.minZ() + i / 100 * 12);
			}

			return sum;
		});
		int[] different = new int[4];

		for (int i = 0; i < 40000; i++) {
			int x = box.minX() + i * 31 % box.getXSpan();
			int y = box.minY() + i * 17 % box.getYSpan();
			int z = box.minZ() + i * 13 % box.getZSpan();
			boolean isRock = exact.get(all.indexOfBlock(x, y, z)) > 0.0F;
			different[0] += isRock != between(fours, coarse, x, y, z) > 0.0 ? 1 : 0;
			different[1] += isRock != between(cells, corners, x, y, z) > 0.0 ? 1 : 0;
			different[2] += isRock != between(cells, bareCorners, x, y, z) > 0.0 ? 1 : 0;
			different[3] += isRock ? 0 : 1;
		}

		if (isCounted) {
			counts.merge("blocks of 100000 that differ with 4 4 4", different[0], Integer::sum);
			counts.merge("blocks of 100000 that differ with 4 8 4", different[1], Integer::sum);
			counts.merge("blocks of 100000 that differ with bare 4 8 4", different[2], Integer::sum);
			counts.merge("blocks of 100000 that are air", different[3], Integer::sum);
		}

		Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
		Aquifer.FluidStatus water = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());

		for (boolean isSmall : new boolean[] {false, true}) {
			String name = isSmall ? "water small" : "water large";
			DensityVolume volume = volume(isSmall ? small : box, 1, 1);

			try (NoiseChunk noise = time(name + " 1 noise chunk", () -> new NoiseChunk(random, Beardifier.EMPTY, settings, (x, y, z) -> y < lava.fluidLevel() ? lava : water, Blender.empty(), volume))) {
				for (int round = 0; round < 2; round++) {
					time(name + " 2 asked at 300 blocks of air, round " + round, () -> {
						int fluid = 0;
						int asked = 0;

						for (int i = 0; i < 400000 && asked < 300; i++) {
							int x = volume.minBlockX() + i * 31 % volume.sizeX();
							int y = volume.minBlockY() + i * 17 % volume.sizeY();
							int z = volume.minBlockZ() + i * 13 % volume.sizeZ();
							double density = exact.get(all.indexOfBlock(x, y, z));

							if (density <= 0.0) {
								asked++;
								BlockState block = noise.aquifer().computeSubstance(x, y, z, density);
								fluid += block != null && !block.getFluidState().isEmpty() ? 1 : 0;
							}
						}

						return fluid;
					});
				}

				if (isSmall) {
					time(name + " 3 asked everywhere", () -> {
						int fluid = 0;

						for (int x = volume.minBlockX(); x <= volume.maxBlockX(); x++) {
							for (int z = volume.minBlockZ(); z <= volume.maxBlockZ(); z++) {
								for (int y = volume.minBlockY(); y <= volume.maxBlockY(); y++) {
									BlockState block = noise.aquifer().computeSubstance(x, y, z, exact.get(all.indexOfBlock(x, y, z)));
									fluid += block != null && !block.getFluidState().isEmpty() ? 1 : 0;
								}
							}
						}

						return fluid;
					});
				}
			}
		}

		Climate.Sampler climate = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		BiomeResolver biomes = context.biomeSource().createResolver(climate);
		Map<ChunkPos, Holder<Biome>> starts = new HashMap<>();
		BiomeResolver remembered = (x, y, z) -> starts.computeIfAbsent(new ChunkPos(x >> 2, z >> 2), pos -> biomes.getNoiseBiome(x, y, z));
		time("biomes 1 of 400 chunks, height 0", () -> ChunkPos.rangeClosed(chunk, 10).limit(400).map(pos -> biomes.getNoiseBiome(QuartPos.fromBlock(pos.getMinBlockX()), 0, QuartPos.fromBlock(pos.getMinBlockZ()))).distinct().count());
		time("biomes 1 of 400 chunks, height 319", () -> ChunkPos.rangeClosed(chunk, 10).limit(400).map(pos -> biomes.getNoiseBiome(QuartPos.fromBlock(pos.getMinBlockX()), 79, QuartPos.fromBlock(pos.getMinBlockZ()))).distinct().count());
		time("biomes 2 temperature of 400 chunks", () -> ChunkPos.rangeClosed(chunk, 10).limit(400).mapToDouble(pos -> climate.temperature().sampleValue(pos.getMinBlockX(), 319, pos.getMinBlockZ())).sum());
		time("biomes 2 humidity of 400 chunks", () -> ChunkPos.rangeClosed(chunk, 10).limit(400).mapToDouble(pos -> climate.humidity().sampleValue(pos.getMinBlockX(), 319, pos.getMinBlockZ())).sum());
		time("biomes 2 continentalness of 400 chunks", () -> ChunkPos.rangeClosed(chunk, 10).limit(400).mapToDouble(pos -> climate.continentalness().sampleValue(pos.getMinBlockX(), 319, pos.getMinBlockZ())).sum());
		time("biomes 2 erosion of 400 chunks", () -> ChunkPos.rangeClosed(chunk, 10).limit(400).mapToDouble(pos -> climate.erosion().sampleValue(pos.getMinBlockX(), 319, pos.getMinBlockZ())).sum());
		time("biomes 2 weirdness of 400 chunks", () -> ChunkPos.rangeClosed(chunk, 10).limit(400).mapToDouble(pos -> climate.weirdness().sampleValue(pos.getMinBlockX(), 319, pos.getMinBlockZ())).sum());
		time("biomes 2 depth of 400 chunks", () -> ChunkPos.rangeClosed(chunk, 10).limit(400).mapToDouble(pos -> climate.depth().sampleValue(pos.getMinBlockX(), 319, pos.getMinBlockZ())).sum());
		time("tunnels 1 of one chunk", () -> new CarvedCaves(chunk, generator, biomes, context.heightAccessor(), context.seed()));
		time("tunnels 2 of 16 chunks with remembered biomes", () -> ChunkPos.rangeClosed(chunk, 2).limit(16).map(pos -> new CarvedCaves(pos, generator, remembered, context.heightAccessor(), context.seed())).toList());
		time("tunnels 3 of 16 chunks with known biomes", () -> ChunkPos.rangeClosed(chunk, 2).limit(16).map(pos -> new CarvedCaves(pos, generator, remembered, context.heightAccessor(), context.seed())).toList());
		time("ground of one column", () -> generator.getBaseHeight(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(), net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), random));

		level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements().filter(set -> set.value().structures().stream().anyMatch(entry -> LandAhead.isOther(entry.structure().value()))).forEach(set -> {
			String name = "others " + set.key().identifier().getPath();
			List<ChunkPos> asked = time(name + " 1 chunks", () -> ChunkPos.rangeClosed(chunk, LandAhead.RANGE).filter(pos -> set.value().placement().isStructureChunk(state, pos.x(), pos.z())).toList());
			time(name + " 2 structures", () -> {
				int pieces = 0;

				for (ChunkPos pos : asked) {
					for (var entry : set.value().structures()) {
						Structure other = entry.structure().value();
						StructureStart start = other.generate(entry.structure(), Level.OVERWORLD, context.registryAccess(), generator, context.biomeSource(), climate, random, context.structureTemplateManager(), context.seed(), pos, 0, context.heightAccessor(), other.biomes()::contains);
						pieces += start.isValid() ? start.getPieces().size() : 0;
					}
				}

				return pieces;
			});
		});
	}

	public void print() {
		System.out.println("PLAYTHROUGH measured: counts " + counts);
		times.forEach((name, list) -> {
			double[] sorted = list.stream().mapToDouble(Double::doubleValue).sorted().toArray();
			double sum = Arrays.stream(sorted).sum();
			System.out.println("PLAYTHROUGH measured: time of %s: %.2f ms for each place; %d times, %.3f on average, %.3f in the middle, %.3f at most".formatted(name, sum / counts.getOrDefault("places", 1), sorted.length, sum / sorted.length,
					sorted[sorted.length / 2], sorted[sorted.length - 1]));
		});
	}
}
