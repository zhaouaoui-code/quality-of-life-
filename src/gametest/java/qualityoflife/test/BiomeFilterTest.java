package qualityoflife.test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.Structure;

import qualityoflife.building.BiomeFilter;

/** The commands and the Colories ask for the climate before they ask for the biome. What they hear must never be different from what the game says. */
public class BiomeFilterTest {
	private static final List<String> BUILDINGS = List.of("ferrite_cave", "cafe", "mushroom_hut", "corn_maze");
	private static final int PLACES = 8000;
	private static final int HEIGHT = 319;

	@GameTest
	public void saysTheSameAsTheGame(GameTestHelper helper) {
		Map<String, Integer> right = new HashMap<>();

		for (long seed : new long[] {1L, 42L}) {
			Structures.World world = Structures.World.overworld(helper.getLevel(), seed);
			BiomeSource source = world.generator().getBiomeSource();
			Climate.Sampler climate = world.random().createClimateSampler(SamplerContext.EMPTY_UNCACHED);
			BiomeResolver biomes = source.createResolver(climate);
			Map<String, BiomeFilter> filters = new HashMap<>();
			Map<String, HolderSet<Biome>> wanted = new HashMap<>();

			for (String building : BUILDINGS) {
				Holder<Structure> structure = Structures.get(helper.getLevel(), building);
				wanted.put(building, structure.value().biomes());
				filters.put(building, new BiomeFilter(helper.getLevel().registryAccess(), source, climate, structure.value().biomes()));
			}

			Random random = new Random(seed);

			for (int i = 0; i < PLACES; i++) {
				int x = random.nextInt(-100000, 100000);
				int z = random.nextInt(-100000, 100000);
				Holder<Biome> biome = biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(HEIGHT), QuartPos.fromBlock(z));

				for (String building : BUILDINGS) {
					boolean isRight = wanted.get(building).contains(biome);
					helper.assertTrue(filters.get(building).isThere(x, HEIGHT, z) == isRight, "For a " + building + " at " + x + ", " + z + " in the world " + seed + " it should be " + isRight);
					right.merge(building, isRight ? 1 : 0, Integer::sum);
				}
			}
		}

		System.out.println("PLAYTHROUGH measured: of " + 2 * PLACES + " places these have the right biome: " + right);
		helper.assertTrue(right.values().stream().allMatch(number -> number > 0), "Some biomes are nowhere: " + right);
		helper.succeed();
	}
}
