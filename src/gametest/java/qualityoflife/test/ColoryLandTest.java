package qualityoflife.test;

import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

import qualityoflife.colory.CarvedCaves;

/** Writes down what the land far below the ground looks like, so that one can look for large caves without the game. */
public class ColoryLandTest extends Playthrough {
	private static final List<String> SEEDS = List.of("42", "colory", "gremlins");
	private static final List<ChunkPos> PLACES = List.of(new ChunkPos(0, 0), new ChunkPos(100, 60), new ChunkPos(-120, 90), new ChunkPos(40, -150));
	private static final int SIDE = 16;
	private static final int BOTTOM = -64;
	private static final int TOP = 64;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"colory".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;

		for (String seed : SEEDS) {
			try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
				settings.setSeed(seed);
				settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			}).create()) {
				this.world = singleplayer;

				for (ChunkPos place : PLACES) {
					step("land of " + seed, () -> server(level -> writeDown(level, seed, place)));
				}
			}
		}

		step("masks", () -> System.out.println("PLAYTHROUGH measured: mask " + new CarvingMask(384, -64).minY() + " " + new CarvingMask(384, -64).maxY()));
		finish();
	}

	private static void writeDown(ServerLevel level, String seed, ChunkPos place) {
		NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
		RandomState random = level.getChunkSource().randomState();
		BiomeResolver biomes = generator.getBiomeSource().createResolver(random.createClimateSampler(SamplerContext.EMPTY_UNCACHED));
		int height = TOP - BOTTOM;
		byte[] codes = new byte[SIDE * SIDE * 256 * height];
		int[][] counts = new int[2][8];
		long[] times = new long[4];
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		DensityFunction density = generator.generatorSettings().value().noiseRouter().finalDensity();

		for (int chunkX = 0; chunkX < SIDE; chunkX++) {
			for (int chunkZ = 0; chunkZ < SIDE; chunkZ++) {
				ChunkPos here = new ChunkPos(place.x() + chunkX, place.z() + chunkZ);
				long start = System.nanoTime();
				ChunkAccess chunk = level.getChunk(here.x(), here.z(), ChunkStatus.TERRAIN);
				times[0] += System.nanoTime() - start;
				start = System.nanoTime();
				CarvedCaves carved = new CarvedCaves(here, generator, biomes, level, level.getSeed());
				times[1] += System.nanoTime() - start;

				for (int i = 0; i < 256; i++) {
					int x = here.getMinBlockX() + i / 16;
					int z = here.getMinBlockZ() + i % 16;
					start = System.nanoTime();
					NoiseColumn column = generator.getBaseColumn(x, z, level, random);
					times[2] += System.nanoTime() - start;

					for (int y = BOTTOM; y < TOP; y++) {
						int noise = kind(column.getBlock(y));
						int real = kind(chunk.getBlockState(pos.set(x, y, z)));
						boolean isHole = carved.isHole(x, y, z);
						counts[0][(noise == 1 ? 4 : 0) + (real == 1 ? 2 : 0) + (isHole ? 1 : 0)]++;
						codes[((chunkX * 16 + i / 16) * SIDE * 16 + chunkZ * 16 + i % 16) * height + y - BOTTOM] = (byte) (noise | real << 2 | (isHole ? 16 : 0));
					}
				}
			}
		}

		for (int step : new int[] {4, 1}) {
			DensityVolume volume = new DensityVolume(SIDE * 16 / step, height / step, SIDE * 16 / step, place.getMinBlockX(), BOTTOM, place.getMinBlockZ(), step, step, step);
			DensityBuffer buffer = DensityBuffer.createUnpooled(volume.size());
			long start = System.nanoTime();
			random.getSampler(density).sampleVolume(SamplerContext.EMPTY_UNCACHED, buffer, volume);
			times[3] = System.nanoTime() - start;
			int wrong = 0;

			for (int x = 0; x < volume.sizeX(); x++) {
				for (int y = 0; y < volume.sizeY(); y++) {
					for (int z = 0; z < volume.sizeZ(); z++) {
						boolean isRock = buffer.get(volume.indexUnchecked(x, y, z)) > 0.0F;
						wrong += isRock == ((codes[(x * step * SIDE * 16 + z * step) * height + y * step] & 3) == 1) ? 0 : 1;
					}
				}
			}

			System.out.println("PLAYTHROUGH measured: density with step " + step + " in " + times[3] / 1000000 + " ms, " + wrong + " of " + volume.size() + " are not as in the columns");
		}

		System.out.println("PLAYTHROUGH measured: LAND " + seed + " " + place + " noise rock/real rock/hole " + java.util.Arrays.toString(counts[0]) + ", land " + times[0] / 1000000 + " ms, holes " + times[1] / 1000000 + " ms, columns " + times[2] / 1000000 + " ms");
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		try (DeflaterOutputStream out = new DeflaterOutputStream(bytes, new Deflater(9))) {
			for (int column = 0; column < codes.length; column += height) {
				for (int y = 0; y < height;) {
					int length = 1;

					while (y + length < height && codes[column + y + length] == codes[column + y]) {
						length++;
					}

					out.write(codes[column + y]);
					out.write(length);
					y += length;
				}
			}
		} catch (java.io.IOException problem) {
			throw new java.io.UncheckedIOException(problem);
		}

		String text = Base64.getEncoder().encodeToString(bytes.toByteArray());

		for (int i = 0; i < text.length(); i += 3000) {
			System.out.println("LAND " + seed + "_" + place.x() + "_" + place.z() + " " + text.substring(i, Math.min(text.length(), i + 3000)));
		}
	}

	private static int kind(BlockState state) {
		return state.getFluidState().is(FluidTags.WATER) ? 2 : state.getFluidState().is(FluidTags.LAVA) ? 3 : state.isAir() ? 0 : 1;
	}
}
