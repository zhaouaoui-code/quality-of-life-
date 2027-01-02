package qualityoflife.test;

import java.util.List;
import java.util.Random;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

import qualityoflife.building.LandColumns;

/** Corn mazes and ferrite caves ask for the land in a quicker way than the game does. They have to get the same land. */
public class LandColumnsTest {
	@GameTest(maxTicks = 400)
	public void isTheLandOfTheGame(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Random random = new Random(26);
		int low = 0;
		int tall = 0;
		long own = 0;
		long quick = 0;

		for (ResourceKey<NoiseGeneratorSettings> kind : List.of(NoiseGeneratorSettings.OVERWORLD, NoiseGeneratorSettings.AMPLIFIED, NoiseGeneratorSettings.LARGE_BIOMES)) {
			for (long seed : new long[] {1L, 20261231L}) {
				Structures.World world = Structures.World.of(level, kind, MultiNoiseBiomeSource.createFromPreset(level.registryAccess().lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)), seed);

				for (int i = 0; i < 12; i++) {
					int fromX = random.nextInt(-100000, 100000);
					int fromZ = random.nextInt(-100000, 100000);
					int bottom = random.nextInt(-64, 64);
					int size = random.nextInt(1, 200);

					try (LandColumns land = new LandColumns(context(world, new ChunkPos(fromX >> 4, fromZ >> 4)), new BoundingBox(fromX, bottom, fromZ, fromX + size, bottom, fromZ + size))) {
						for (int j = 0; j < 12; j++) {
							// Some are a little outside.
							int x = fromX + random.nextInt(-4, size + 4);
							int z = fromZ + random.nextInt(-4, size + 4);
							long time = System.nanoTime();
							NoiseColumn right = world.generator().getBaseColumn(x, z, world.height(), world.random());
							own += System.nanoTime() - time;
							time = System.nanoTime();
							NoiseColumn column = land.column(x, z);
							quick += System.nanoTime() - time;
							String where = " at " + x + ", " + z + " in the world " + seed + " of the kind " + kind.identifier().getPath();

							for (int y = bottom; y <= world.height().getMaxY(); y++) {
								helper.assertTrue(column.getBlock(y) == right.getBlock(y), "There is " + column.getBlock(y) + " instead of " + right.getBlock(y) + " in the height of " + y + where);
							}

							int ground = world.ground(x, z);
							helper.assertTrue(land.ground(x, z) == ground, "The ground is " + land.ground(x, z) + " high and not " + ground + where);
							low += ground < bottom ? 1 : 0;
							tall += ground > 130 ? 1 : 0;
						}
					}
				}
			}
		}

		System.out.println("LAND 864 columns are those of the game, " + low + " with the ground below the area and " + tall + " of high mountains. That took " + quick / 1000000 + " ms, the game itself needs " + own / 1000000 + " ms");
		helper.assertTrue(low > 20 && tall > 20, "Only " + low + " are low and " + tall + " high");
		helper.succeed();
	}

	private static Structure.GenerationContext context(Structures.World world, ChunkPos chunk) {
		return new Structure.GenerationContext(world.level().registryAccess(), world.generator(), world.generator().getBiomeSource(), world.random().createClimateSampler(SamplerContext.EMPTY_UNCACHED), world.random(),
				world.level().getStructureTemplateManager(), world.seed(), chunk, world.height(), biome -> true);
	}
}
