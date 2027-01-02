package qualityoflife.ferrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/** TEMPORARY: where the time of a ferrite cave goes, and how long single columns take in different ways. */
public final class CaveTimes {
	private static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(-64, 384);

	private CaveTimes() {
	}

	private static RandomState random(ServerLevel level, NoiseBasedChunkGenerator generator, long seed) {
		return RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
	}

	static Structure.GenerationContext context(ServerLevel level, NoiseBasedChunkGenerator generator, RandomState random, long seed, ChunkPos chunk, Structure structure) {
		return new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random,
				level.getStructureTemplateManager(), seed, chunk, HEIGHT, structure.biomes()::contains);
	}

	// Caves

	/** @return the middles of caves */
	public static List<ChunkPos> phases(ServerLevel level, NoiseBasedChunkGenerator generator, long seed) {
		RandomState random = random(level, generator, seed);
		FerriteCaveStructure structure = (FerriteCaveStructure) level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Ferrite.CAVE).value();
		RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement) level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements()
				.filter(set -> set.value().structures().stream().anyMatch(entry -> entry.structure().value() == structure)).findFirst().orElseThrow().value().placement();
		CaveSites sites = new CaveSites();
		List<ChunkPos> middles = new ArrayList<>();
		long[] slowest = new long[6];
		long all = 0;
		int asked = 0;
		int fits = 0;
		long high = 0;
		long neighbors = 0;

		for (int x = -90; x < 90; x += placement.spacing()) {
			for (int z = -90; z < 90; z += placement.spacing()) {
				ChunkPos chunk = placement.getPotentialStructureChunk(seed, x, z);
				OldLand land = new OldLand(structure, context(level, generator, random, seed, chunk, structure), placement);
				OldLand.biomeTime = OldLand.neighborTime = OldLand.highTime = 0;
				OldLand.biomeCount = OldLand.fitCount = 0;
				long time = System.nanoTime();
				CaveSites.Site site = sites.find(chunk.x(), chunk.z(), land);
				time = System.nanoTime() - time;
				all += time;
				asked++;
				fits += OldLand.fitCount;
				high += OldLand.highTime;
				neighbors += OldLand.neighborTime;

				if (time > slowest[0]) {
					slowest = new long[] {time, OldLand.biomeTime, OldLand.biomeCount, OldLand.neighborTime, OldLand.highTime, OldLand.fitCount};
				}

				if (site != null && middles.size() < 12) {
					middles.add(new ChunkPos(site.chunkX(), site.chunkZ()));
					dig(land, site, chunk, seed);
				}
			}
		}

		System.out.println("PLAYTHROUGH measured: sites in " + seed + ": " + asked + " asked, " + ms(all / asked) + " each; " + fits + " looked at, high " + ms(high) + ", neighbours " + ms(neighbors) + "; the slowest " + ms(slowest[0]) + " with biomes " + ms(slowest[1]) + " for " + slowest[2]
				+ ", neighbours " + ms(slowest[3]) + ", high " + ms(slowest[4]) + " for " + slowest[5]);
		return middles;
	}

	private static void dig(OldLand land, CaveSites.Site site, ChunkPos chunk, long seed) {
		for (int turn = 0; turn < 2; turn++) {
			OldLand.columnTime = OldLand.cutTime = OldTunnels.carveTime = OldTunnels.fluidTime = 0;
			OldLand.columnCount = OldTunnels.fluidCount = 0;
			double reach = 11.0 + (Math.min(58.0, 10 + 13 * site.inland()) - 11.0) * 0.4;
			long time = System.nanoTime();
			CavePlan plan = CavePlan.make(land, seed + chunk.pack(), site.chunkX() * 16 + 8, site.chunkZ() * 16 + 8, reach, 112 - 16 * site.distanceToStart(), CaveLook.values()[Math.floorMod(chunk.x(), 3)]);
			time = System.nanoTime() - time;

			if (turn == 1) {
				System.out.println("PLAYTHROUGH measured: cave " + (plan == null ? "none" : "") + " reach " + (int) reach + " all " + ms(time) + ", " + OldLand.columnCount + " columns " + ms(OldLand.columnTime) + ", cut " + ms(OldLand.cutTime) + " of which carve " + ms(OldTunnels.carveTime) + " fluids " + ms(OldTunnels.fluidTime) + " for " + OldTunnels.fluidCount
						+ ", the rest " + ms(time - OldLand.columnTime - OldLand.cutTime));
			}
		}
	}

	// Columns

	private static DensityBuffer sample(RandomState random, DensityBufferPool pool, DensitySampler sampler, DensityVolume volume) {
		DensityBuffer density = DensityBuffer.createUnpooled(volume.size());
		SamplerContext.Builder builder = SamplerContext.builder();
		sampler.sampleVolume((pool == null ? builder : builder.useBufferArena(pool).enableCaches()).build(), density, volume);
		return density;
	}

	private static NoiseChunk noise(RandomState random, NoiseGeneratorSettings settings, DensityVolume volume) {
		Aquifer.FluidStatus lava = new Aquifer.FluidStatus(Math.min(-54, settings.seaLevel()), Blocks.LAVA.defaultBlockState());
		Aquifer.FluidStatus water = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());
		return new NoiseChunk(random, Beardifier.EMPTY, settings, (x, y, z) -> y < lava.fluidLevel() ? lava : water, Blender.empty(), volume);
	}

	private record Way(String name, int step, int columns, int bottom, int height, int stepY) {
		private DensityVolume volume(int x, int z) {
			return new DensityVolume(columns, height / stepY, columns, x, bottom, z, step, stepY, step);
		}
	}

	/** @param places where to measure, in blocks */
	public static void columns(ServerLevel level, NoiseBasedChunkGenerator generator, long seed, List<int[]> places) {
		RandomState random = random(level, generator, seed);
		NoiseGeneratorSettings settings = generator.generatorSettings().value();
		DensitySampler land = random.getSampler(settings.noiseRouter().finalDensity());
		List<Way> ways = List.of(new Way("one column", 1, 1, -64, 384, 1), new Way("one column from 0", 1, 1, 0, 320, 1), new Way("one column from 63", 1, 1, 63, 257, 1), new Way("one column 63 to 127", 1, 1, 63, 64, 1),
				new Way("8x8 by 4", 4, 8, -64, 384, 1), new Way("8x8 by 4 from 63", 4, 8, 63, 257, 1), new Way("8x8 by 4 63 to 127", 4, 8, 63, 64, 1), new Way("4x4 by 4 from 63", 4, 4, 63, 257, 1), new Way("16x16 by 4 from 63", 4, 16, 63, 257, 1), new Way("8x8 by 8 from 63", 8, 8, 63, 257, 1),
				new Way("5x5 by 8 from 63", 8, 5, 63, 257, 1), new Way("17x17 by 8 from -12", 8, 17, -12, 332, 1), new Way("8x8 by 8 from -12", 8, 8, -12, 332, 1), new Way("32x32 by 1 from 63", 1, 32, 63, 257, 1), new Way("8x8 by 4, every 8th of 384", 4, 8, -64, 384, 8));

		for (int round = 0; round < 2; round++) {
			for (Way way : ways) {
				for (int cached = 0; cached < 2; cached++) {
					DensityBufferPool pool = random.acquireDensityBufferPool();
					long time = System.nanoTime();

					for (int[] place : places) {
						sample(random, cached == 1 ? pool : null, land, way.volume(place[0], place[1]));
					}

					time = System.nanoTime() - time;
					random.releaseDensityBufferPool(pool);

					if (round == 1) {
						System.out.println("PLAYTHROUGH measured: density of " + way.name + (cached == 1 ? " with caches " : " ") + ms(time / places.size()) + ", for each column " + time / places.size() / (way.columns * way.columns) + " ns");
					}
				}
			}

			for (int off = 0; off < 4; off += 3) {
				long heights = System.nanoTime();

				for (int[] place : places) {
					generator.getFirstOccupiedHeight(place[0] + off, place[1] + off, Heightmap.Types.OCEAN_FLOOR_WG, HEIGHT, random);
				}

				long surfaces = System.nanoTime();

				for (int[] place : places) {
					generator.getFirstOccupiedHeight(place[0] + off, place[1] + off, Heightmap.Types.WORLD_SURFACE_WG, HEIGHT, random);
				}

				long columns = System.nanoTime();

				for (int[] place : places) {
					generator.getBaseColumn(place[0] + off, place[1] + off, HEIGHT, random);
				}

				long end = System.nanoTime();

				if (round == 1) {
					System.out.println("PLAYTHROUGH measured: the game beside the corner by " + off + ": height " + ms((surfaces - heights) / places.size()) + ", surface " + ms((columns - surfaces) / places.size()) + ", column " + ms((end - columns) / places.size()));
				}
			}

			for (int[] size : new int[][] {{1, 384, -64}, {1, 257, 63}, {1, 60, 0}, {29, 257, 63}, {61, 257, 63}, {129, 332, -12}, {240, 257, 63}}) {
				long time = System.nanoTime();

				for (int[] place : places) {
					noise(random, settings, new DensityVolume(size[0], size[1], size[0], place[0], size[2], place[1], 1, 1, 1)).close();
				}

				time = System.nanoTime() - time;
				long asked = System.nanoTime();
				int blocks = 0;

				for (int[] place : places) {
					try (NoiseChunk noise = noise(random, settings, new DensityVolume(size[0], size[1], size[0], place[0], size[2], place[1], 1, 1, 1))) {
						for (int y = size[2] + size[1] - 1; y >= 63; y--) {
							blocks += noise.aquifer().computeSubstance(place[0], y, place[1], -0.01) == null ? 1 : 0;
						}
					}
				}

				asked = System.nanoTime() - asked;

				if (round == 1) {
					System.out.println("PLAYTHROUGH measured: a noise chunk with sides of " + size[0] + " from " + size[2] + " " + ms(time / places.size()) + ", and with the fluids of a column down to 63 " + ms(asked / places.size()) + ", rock " + blocks);
				}
			}
		}
	}

	/** Whether the quick ways say the same as the game. */
	public static void compare(ServerLevel level, NoiseBasedChunkGenerator generator, long seed, int count) {
		RandomState random = random(level, generator, seed);
		NoiseGeneratorSettings settings = generator.generatorSettings().value();
		DensitySampler land = random.getSampler(settings.noiseRouter().finalDensity());
		Random dice = new Random(seed * 31 + 7);
		int columns = 0;
		int otherDensity = 0;
		double largest = 0.0;
		int otherSlab = 0;
		int wrongDensityHeight = 0;
		int wrongHeight = 0;
		int barrier = 0;
		int wrongKind = 0;
		int wrongKindAlone = 0;
		int wrongTop = 0;
		double nearest = 1.0;
		int wet = 0;
		DensityBufferPool pool = random.acquireDensityBufferPool();
		StringBuilder examples = new StringBuilder();

		for (int i = 0; i < count; i++) {
			int x0 = dice.nextInt(-8000, 8000) * 4;
			int z0 = dice.nextInt(-8000, 8000) * 4;
			int step = i % 2 == 0 ? 4 : 8;
			DensityVolume volume = new DensityVolume(8, 384, 8, x0, -64, z0, step, 1, step);
			DensityVolume slab = new DensityVolume(8, 257, 8, x0, 63, z0, step, 1, step);
			DensityBuffer density = sample(random, pool, land, volume);
			DensityBuffer upper = sample(random, pool, land, slab);

			try (NoiseChunk noise = noise(random, settings, new DensityVolume(7 * step + 1, 384, 7 * step + 1, x0, -64, z0, 1, 1, 1))) {
				for (int j = 0; j < 64; j++) {
					int x = x0 + j / 8 * step;
					int z = z0 + j % 8 * step;
					columns++;
					NoiseColumn real = generator.getBaseColumn(x, z, HEIGHT, random);
					int height = generator.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, HEIGHT, random);
					DensityBuffer alone = j % 8 == 0 ? sample(random, null, land, new DensityVolume(1, 384, 1, x, -64, z, 1, 1, 1)) : null;
					int solid = -65;
					int dense = -65;
					boolean isWrong = false;
					boolean isWrongTop = false;
					NoiseChunk own = j % 8 == 0 ? noise(random, settings, new DensityVolume(1, 384, 1, x, -64, z, 1, 1, 1)) : null;

					for (int y = 319; y >= -64; y--) {
						float here = density.get(volume.indexUnchecked(j / 8, y + 64, j % 8));

						if (alone != null && alone.get(y + 64) != here) {
							otherDensity++;
							largest = Math.max(largest, Math.abs(alone.get(y + 64) - here));
						}

						if (y >= 63 && upper.get(slab.indexUnchecked(j / 8, y - 63, j % 8)) != here) {
							otherSlab++;
						}

						if (dense == -65 && here > 0.0F) {
							dense = y;
							nearest = Math.min(nearest, here);
						}

						BlockState state = noise.aquifer().computeSubstance(x, y, z, here);
						BlockState block = state == null ? settings.defaultBlock() : state;

						if (solid == -65 && state == null) {
							solid = y;
							barrier += here <= 0.0F ? 1 : 0;
						}

						BlockState expected = real.getBlock(y);
						wet += expected.getFluidState().isEmpty() ? 0 : 1;

						if (block != expected && !(block.isAir() && expected.isAir())) {
							isWrong = true;
							isWrongTop |= y >= 50;

							if (examples.length() < 1500) {
								examples.append(" [").append(x).append(' ').append(y).append(' ').append(z).append(": ").append(block.getBlock().getName().getString()).append(" and not ").append(expected.getBlock().getName().getString()).append(", density ").append(here).append(", ground ").append(height).append(']');
							}
						}

						if (own != null) {
							BlockState second = own.aquifer().computeSubstance(x, y, z, here);
							second = second == null ? settings.defaultBlock() : second;
							wrongKindAlone += second != expected && !(second.isAir() && expected.isAir()) ? 1 : 0;
						}
					}

					if (own != null) {
						own.close();
					}

					wrongKind += isWrong ? 1 : 0;
					wrongTop += isWrongTop ? 1 : 0;
					wrongDensityHeight += dense != height ? 1 : 0;
					wrongHeight += solid != height ? 1 : 0;
				}
			}
		}

		random.releaseDensityBufferPool(pool);
		System.out.println("PLAYTHROUGH measured: compared " + columns + " columns in " + seed + ": density other than alone at " + otherDensity + " blocks by up to " + largest + ", other than from 63 up at " + otherSlab + "; the height is wrong " + wrongDensityHeight + " times by density and "
				+ wrongHeight + " times with fluids, " + barrier + " times a wall between two waters is highest; columns with a wrong block " + wrongKind + ", above 50 " + wrongTop + ", with a noise chunk of their own blocks " + wrongKindAlone + "; the smallest density of the highest block " + nearest + ", wet blocks " + wet + examples);
	}

	static String ms(long nanos) {
		return "%.3f ms".formatted(nanos / 1e6);
	}
}
