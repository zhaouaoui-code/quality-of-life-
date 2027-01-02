package qualityoflife.building;

import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/**
 * Columns of the land as the generator will build it, block by block the same as its own. Somebody who asks for many of them in one
 * area gets them in a third of the time here, because what knows the water of the land is made only once, and nobody looks further down than needed.
 */
public final class LandColumns implements AutoCloseable {
	/** Below this all caves are full of lava. */
	private static final int LAVA = -54;
	/** The game works out corners that are so far above each other and fills in the rest. So each column has to begin at one of them. */
	private static final int CELL = 8;

	private final Structure.GenerationContext context;
	private final BoundingBox area;
	private final @Nullable Noise noise;

	/** @param area where somebody will ask for columns. What is below it doesn't matter to him, and up to the sky he always gets everything. */
	public LandColumns(Structure.GenerationContext context, BoundingBox area) {
		this.context = context;
		this.area = area;
		noise = context.chunkGenerator() instanceof NoiseBasedChunkGenerator generator ? new Noise(generator.generatorSettings().value()) : null;
	}

	@Override
	public void close() {
		if (noise != null) {
			noise.close();
		}
	}

	private LandColumns alone(int x, int z) {
		return new LandColumns(context, new BoundingBox(x, area.minY(), z, x, area.maxY(), z));
	}

	private boolean isInside(int x, int z) {
		return area.isInside(x, area.minY(), z);
	}

	/** Everything in a column. Below the area it may say that there is air. */
	public NoiseColumn column(int x, int z) {
		if (noise == null) {
			return context.chunkGenerator().getBaseColumn(x, z, context.heightAccessor(), context.randomState());
		} else if (!isInside(x, z)) {
			try (LandColumns alone = alone(x, z)) {
				return alone.column(x, z);
			}
		}

		noise.sample(x, z);
		BlockState[] blocks = new BlockState[noise.height];

		for (int i = 0; i < blocks.length; i++) {
			blocks[i] = noise.block(x, noise.bottom + i, z);
		}

		return new NoiseColumn(noise.bottom, blocks);
	}

	/** The highest block that is neither air nor water, also if it lies below the area. Only that takes longer. */
	public int ground(int x, int z) {
		if (noise == null) {
			return groundOfTheGame(x, z);
		} else if (!isInside(x, z)) {
			try (LandColumns alone = alone(x, z)) {
				return alone.ground(x, z);
			}
		}

		noise.sample(x, z);

		for (int y = noise.bottom + noise.height - 1; y >= noise.bottom; y--) {
			if (Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(noise.block(x, y, z))) {
				return y;
			}
		}

		return groundOfTheGame(x, z);
	}

	private int groundOfTheGame(int x, int z) {
		return context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
	}

	/** What there is at a block if something has dug a hole there, or null if the land stays closed. Between two waters there is always some rock. */
	public @Nullable BlockState ifOpen(int x, int y, int z) {
		if (noise == null) {
			return null;
		} else if (!isInside(x, z)) {
			try (LandColumns alone = alone(x, z)) {
				return alone.ifOpen(x, y, z);
			}
		}

		return noise.waters.aquifer().computeSubstance(x, y, z, 0.0);
	}

	private final class Noise {
		private final NoiseGeneratorSettings settings;
		private final int bottom;
		private final int height;
		private final DensitySampler land;
		private final DensityBufferPool buffers;
		/** The column that was asked for last. */
		private final DensityBuffer density;
		private final NoiseChunk waters;

		private Noise(NoiseGeneratorSettings settings) {
			this.settings = settings;
			NoiseSettings noise = settings.noiseSettings().clampToHeightAccessor(context.heightAccessor());
			bottom = Math.clamp(Math.floorDiv(area.minY(), CELL) * CELL, noise.minY(), noise.minY() + noise.height() - 1);
			height = noise.minY() + noise.height() - bottom;
			land = context.randomState().getSampler(settings.noiseRouter().finalDensity());
			buffers = context.randomState().acquireDensityBufferPool();
			density = DensityBuffer.createUnpooled(height);
			int sea = settings.seaLevel();
			Aquifer.FluidStatus lava = new Aquifer.FluidStatus(Math.min(LAVA, sea), Blocks.LAVA.defaultBlockState());
			Aquifer.FluidStatus water = new Aquifer.FluidStatus(sea, settings.defaultFluid());
			waters = new NoiseChunk(context.randomState(), Beardifier.EMPTY, settings, (x, y, z) -> y < lava.fluidLevel() ? lava : water, Blender.empty(),
					new DensityVolume(area.getXSpan(), height, area.getZSpan(), area.minX(), bottom, area.minZ(), 1, 1, 1));
		}

		private void close() {
			waters.close();
			context.randomState().releaseDensityBufferPool(buffers);
		}

		private void sample(int x, int z) {
			// With the caches of the game this takes half of the time.
			land.sampleVolume(SamplerContext.builder().useBufferArena(buffers).enableCaches().build(), density, new DensityVolume(1, height, 1, x, bottom, z, 1, 1, 1));
		}

		private BlockState block(int x, int y, int z) {
			BlockState block = waters.aquifer().computeSubstance(x, y, z, density.get(y - bottom));
			return block == null ? settings.defaultBlock() : block;
		}
	}
}
