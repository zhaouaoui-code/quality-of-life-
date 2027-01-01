package qualityoflife.ferrite;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.structure.Structure;

import qualityoflife.colory.CarvedCaves;

/** The tunnels and ravines of the land. The game cuts them out of it later, so its own columns don't have them yet, but many groves have no other caves below them. */
final class Tunnels {
	/** Below this all caves are full of lava. */
	private static final int LAVA = -54;

	private final Structure.GenerationContext context;
	private final BiomeResolver biomes;
	private final Map<ChunkPos, CarvedCaves> carved = new HashMap<>();
	/** The biome in which the tunnels of a chunk begin, because each of them is asked for again and again. */
	private final Map<ChunkPos, Holder<Biome>> starts = new HashMap<>();

	Tunnels(Structure.GenerationContext context, BiomeResolver biomes) {
		this.context = context;
		this.biomes = (x, y, z) -> starts.computeIfAbsent(new ChunkPos(x >> 2, z >> 2), chunk -> biomes.getNoiseBiome(x, y, z));
	}

	/** Cuts them out of a column of {@link CaveLand}. Between a tunnel and water there always stays some rock. */
	void cut(int x, int z, byte[] column) {
		if (!(context.chunkGenerator() instanceof NoiseBasedChunkGenerator generator)) {
			return;
		}

		CarvedCaves holes = carved.computeIfAbsent(new ChunkPos(x >> 4, z >> 4), chunk -> new CarvedCaves(chunk, generator, biomes, context.heightAccessor(), context.seed()));
		int lowest = 0;
		int highest = column.length - 1;

		while (lowest <= highest && !holes.isHole(x, CaveLand.BOTTOM + lowest, z)) {
			lowest++;
		}

		while (highest >= lowest && !holes.isHole(x, CaveLand.BOTTOM + highest, z)) {
			highest--;
		}

		if (lowest > highest) {
			return;
		}

		NoiseGeneratorSettings settings = generator.generatorSettings().value();
		Aquifer.FluidStatus lava = new Aquifer.FluidStatus(Math.min(LAVA, settings.seaLevel()), Blocks.LAVA.defaultBlockState());
		Aquifer.FluidStatus water = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());

		try (NoiseChunk noise = new NoiseChunk(context.randomState(), Beardifier.EMPTY, settings, (atX, atY, atZ) -> atY < lava.fluidLevel() ? lava : water, Blender.empty(),
				new DensityVolume(1, highest - lowest + 1, 1, x, CaveLand.BOTTOM + lowest, z, 1, 1, 1))) {
			for (int i = lowest; i <= highest; i++) {
				if (column[i] == CaveLand.ROCK && holes.isHole(x, CaveLand.BOTTOM + i, z)) {
					BlockState state = noise.aquifer().computeSubstance(x, CaveLand.BOTTOM + i, z, 0.0);

					if (state != null) {
						column[i] = state.getFluidState().is(FluidTags.WATER) || state.getFluidState().is(FluidTags.LAVA) ? CaveLand.FLUID : CaveLand.AIR;
					}
				}
			}
		}
	}
}
