package qualityoflife.ferrite;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;

import qualityoflife.building.LandColumns;
import qualityoflife.colory.CarvedCaves;
import qualityoflife.colory.Carvers;

/** The tunnels and ravines of the land. The game cuts them out of it later, so its own columns don't have them yet, but many groves have no other caves below them. */
final class Tunnels {
	private final Structure.GenerationContext context;
	private final LandColumns land;
	private final Carvers carvers;

	Tunnels(Structure.GenerationContext context, BiomeResolver biomes, LandColumns land) {
		this.context = context;
		this.land = land;
		carvers = new Carvers(context.chunkGenerator(), biomes, context.heightAccessor(), context.seed());
	}

	/** Cuts them out of a column of {@link CaveLand}. Between a tunnel and water there always stays some rock. */
	void cut(int x, int z, byte[] column) {
		if (!(context.chunkGenerator() instanceof NoiseBasedChunkGenerator)) {
			return;
		}

		CarvedCaves holes = carvers.at(x, z);

		for (int i = 0; i < column.length; i++) {
			if (column[i] == CaveLand.ROCK && holes.isHole(x, CaveLand.BOTTOM + i, z)) {
				BlockState state = land.ifOpen(x, CaveLand.BOTTOM + i, z);

				if (state != null) {
					column[i] = state.getFluidState().is(FluidTags.WATER) || state.getFluidState().is(FluidTags.LAVA) ? CaveLand.FLUID : CaveLand.AIR;
				}
			}
		}
	}
}
