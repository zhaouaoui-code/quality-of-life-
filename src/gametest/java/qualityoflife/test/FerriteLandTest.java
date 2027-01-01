package qualityoflife.test;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.DeflaterOutputStream;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/** Writes down what the land below real cherry groves looks like, so that caves for it can be drawn without the game. */
public class FerriteLandTest extends Playthrough {
	private static final List<String> SEEDS = List.of("cherry", "ferrite", "mushrooms", "42");
	private static final int RADIUS = 320;
	private static final int GROVES = 7;
	private static final int SIDE = 12;
	private static final int BOTTOM = -32;
	private static final int TOP = 256;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"ferrite".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;

		for (String seed : SEEDS) {
			try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
				settings.setSeed(seed);
				settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			}).create()) {
				this.world = singleplayer;
				step("land of " + seed, () -> server(level -> writeDown(level, seed)));
			}
		}

		finish();
	}

	private static void writeDown(ServerLevel level, String seed) {
		if (seed.equals(SEEDS.getFirst())) {
			var steps = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.CHERRY_GROVE).value().getGenerationSettings().features();

			for (int i = 0; i < steps.size(); i++) {
				System.out.println("PLAYTHROUGH note: step " + i + ": " + steps.get(i).stream().map(feature -> feature.unwrapKey().map(key -> key.identifier().getPath()).orElse("?")).toList());
			}
		}

		BiomeResolver biomes = level.getChunkSource().getGenerator().getBiomeSource().createResolver(level.getChunkSource().randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED));
		long time = System.nanoTime();
		Set<ChunkPos> cherry = new HashSet<>();

		for (int x = -RADIUS; x < RADIUS; x++) {
			for (int z = -RADIUS; z < RADIUS; z++) {
				ChunkPos chunk = new ChunkPos(x, z);

				if (biomes.getNoiseBiome(QuartPos.fromBlock(chunk.getMiddleBlockX()), QuartPos.fromBlock(level.getMaxY()), QuartPos.fromBlock(chunk.getMiddleBlockZ())).is(Biomes.CHERRY_GROVE)) {
					cherry.add(chunk);
				}
			}
		}

		System.out.println("PLAYTHROUGH measured: " + cherry.size() + " chunks of cherry groves in " + seed + " after " + (System.nanoTime() - time) / 1000000 + " ms");
		List<Set<ChunkPos>> groves = new ArrayList<>();
		Set<ChunkPos> left = new HashSet<>(cherry);

		for (ChunkPos first : cherry.stream().sorted(Comparator.comparingInt(ChunkPos::x).thenComparingInt(ChunkPos::z)).toList()) {
			if (!left.remove(first)) {
				continue;
			}

			Set<ChunkPos> grove = new HashSet<>(Set.of(first));
			ArrayDeque<ChunkPos> waiting = new ArrayDeque<>(grove);

			while (!waiting.isEmpty()) {
				ChunkPos.rangeClosed(waiting.poll(), 1).filter(left::remove).toList().forEach(chunk -> {
					grove.add(chunk);
					waiting.add(chunk);
				});
			}

			groves.add(grove);
		}

		StringBuilder sizes = new StringBuilder();
		Map<ChunkPos, Integer> middles = new HashMap<>();

		for (Set<ChunkPos> grove : groves) {
			ChunkPos middle = grove.stream().max(Comparator.<ChunkPos>comparingInt(chunk -> inland(chunk, cherry)).thenComparingInt(ChunkPos::x).thenComparingInt(ChunkPos::z)).orElseThrow();
			middles.put(middle, grove.size());
			sizes.append(' ').append(grove.size()).append('/').append(inland(middle, cherry)).append('@').append(middle.x()).append(',').append(middle.z());
		}

		System.out.println("PLAYTHROUGH measured: GROVES " + seed + " " + groves.size() + ":");
		System.out.println("GROVELIST " + seed + sizes);
		List<ChunkPos> chosen = middles.keySet().stream().filter(middle -> middles.get(middle) >= 6).sorted(Comparator.comparingInt(ChunkPos::hashCode)).limit(GROVES).toList();

		for (ChunkPos middle : chosen) {
			time = System.nanoTime();
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();

			try (DeflaterOutputStream out = new DeflaterOutputStream(bytes)) {
				for (int chunkX = 0; chunkX < SIDE; chunkX++) {
					for (int chunkZ = 0; chunkZ < SIDE; chunkZ++) {
						ChunkAccess chunk = level.getChunk(middle.x() - SIDE / 2 + chunkX, middle.z() - SIDE / 2 + chunkZ, ChunkStatus.TERRAIN);
						BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

						for (int i = 0; i < 16; i++) {
							out.write(biomes.getNoiseBiome(QuartPos.fromBlock(chunk.getPos().getMinBlockX()) + i % 4, QuartPos.fromBlock(level.getMaxY()),
									QuartPos.fromBlock(chunk.getPos().getMinBlockZ()) + i / 4).is(Biomes.CHERRY_GROVE) ? 1 : 0);
						}

						for (int i = 0; i < 256; i++) {
							int last = -1;
							int count = 0;

							for (int y = BOTTOM; y < TOP; y++) {
								int kind = kind(chunk.getBlockState(pos.set(chunk.getPos().getMinBlockX() + i % 16, y, chunk.getPos().getMinBlockZ() + i / 16)));

								if (kind == last && count < 31) {
									count++;
								} else {
									if (last >= 0) {
										out.write(last << 5 | count);
									}

									last = kind;
									count = 0;
								}
							}

							out.write(last << 5 | count);
						}
					}
				}
			} catch (java.io.IOException problem) {
				throw new java.io.UncheckedIOException(problem);
			}

			long built = System.nanoTime();

			for (int i = 0; i < 64; i++) {
				level.getChunkSource().getGenerator().getBaseColumn(middle.getMinBlockX() + 8 * (i % 8), middle.getMinBlockZ() + 8 * (i / 8), level, level.getChunkSource().randomState());
			}

			System.out.println("PLAYTHROUGH measured: grove " + seed + " " + middle + " with " + middles.get(middle) + " chunks, written after " + (built - time) / 1000000 + " ms, " + bytes.size() + " bytes, 64 columns in "
					+ (System.nanoTime() - built) / 1000 + " us");
			String text = Base64.getEncoder().encodeToString(bytes.toByteArray());

			for (int i = 0; i < text.length(); i += 3000) {
				System.out.println("LAND " + seed + "_" + middle.x() + "_" + middle.z() + " " + text.substring(i, Math.min(text.length(), i + 3000)));
			}
		}
	}

	private static int inland(ChunkPos chunk, Set<ChunkPos> cherry) {
		int distance = 0;

		while (ChunkPos.rangeClosed(chunk, distance + 1).allMatch(cherry::contains)) {
			distance++;
		}

		return distance;
	}

	private static int kind(BlockState state) {
		if (state.isAir()) {
			return 0;
		}

		if (state.getFluidState().is(FluidTags.WATER)) {
			return 2;
		}

		if (state.getFluidState().is(FluidTags.LAVA)) {
			return 3;
		}

		return state.is(BlockTags.DIRT) || state.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) ? 4 : state.is(BlockTags.BASE_STONE_OVERWORLD) ? 1 : 5;
	}
}
