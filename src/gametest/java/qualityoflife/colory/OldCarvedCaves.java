package qualityoflife.colory;

import java.util.BitSet;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.CarverOutput;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.carver.WorldCarver;

/** What the game cuts out of one chunk for tunnels and ravines. The noise of the land knows nothing about them, so this works it out in the same way as the game does it. */
public final class OldCarvedCaves implements CarverOutput {
	/** So many chunks away a tunnel can begin that comes here. */
	private static final int RANGE = 8;

	private final int minY;
	private final int maxY;
	private final BitSet holes = new BitSet();

	public OldCarvedCaves(ChunkPos chunk, ChunkGenerator generator, BiomeResolver biomes, LevelHeightAccessor height, long seed) {
		minY = height.getMinY();
		maxY = height.getMaxY();
		WorldGenerationContext context = new WorldGenerationContext(generator, height);
		WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));

		for (int x = -RANGE; x <= RANGE; x++) {
			for (int z = -RANGE; z <= RANGE; z++) {
				ChunkPos start = new ChunkPos(chunk.x() + x, chunk.z() + z);
				int number = 0;

				for (Holder<WorldCarver> carver : generator.getBiomeGenerationSettings(biomes.getNoiseBiome(QuartPos.fromBlock(start.getMinBlockX()), 0, QuartPos.fromBlock(start.getMinBlockZ()))).getCarvers()) {
					random.setLargeFeatureSeed(seed + number++, start.x(), start.z());

					if (carver.value().isStartChunk(random)) {
						carver.value().carve(context, random, chunk, start, this);
					}
				}
			}
		}
	}

	private int index(int x, int y, int z) {
		return ((x & 15) << 4 | z & 15) * (maxY - minY + 1) + y - minY;
	}

	public boolean isHole(int x, int y, int z) {
		return y >= minY && y <= maxY && holes.get(index(x, y, z));
	}

	@Override
	public void carve(int x, int y, int z) {
		holes.set(index(x, y, z));
	}

	@Override
	public int minY() {
		return minY;
	}

	@Override
	public int maxY() {
		return maxY;
	}
}
