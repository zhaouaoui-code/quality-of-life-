package qualityoflife.test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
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

	/** Nearly everywhere one or two numbers of the climate are enough, in all normal worlds. */
	@GameTest
	public void seldomLooksUpTheBiome(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();

		for (ResourceKey<NoiseGeneratorSettings> key : List.of(NoiseGeneratorSettings.OVERWORLD, NoiseGeneratorSettings.LARGE_BIOMES, NoiseGeneratorSettings.AMPLIFIED)) {
			for (long seed = 1L; seed <= 4L; seed++) {
				AtomicInteger lookedUp = new AtomicInteger();
				BiomeSource source = Structures.World.overworld(level, seed).generator().getBiomeSource();
				BiomeMod.change(source, List.of(), (x, y, z, biome) -> {
					lookedUp.incrementAndGet();
					return biome;
				});
				Climate.Sampler climate = Structures.World.of(level, key, source, seed).random().createClimateSampler(SamplerContext.EMPTY_UNCACHED);
				long time = System.nanoTime();
				BiomeFilter filter = new BiomeFilter(level.registryAccess(), source, climate, Structures.get(level, "ferrite_cave").value().biomes());
				System.out.println("PLAYTHROUGH measured: for a new world of the kind " + key.identifier().getPath() + " the filter took " + (System.nanoTime() - time) / 1000 + " microseconds");
				lookedUp.set(0);
				Random random = new Random(seed);
				IntStream.range(0, PLACES).forEach(i -> filter.isThere(random.nextInt(-100000, 100000), HEIGHT, random.nextInt(-100000, 100000)));
				helper.assertTrue(lookedUp.get() < PLACES / 10, "In the world " + seed + " of the kind " + key.identifier() + " it looked up " + lookedUp + " of " + PLACES + " biomes");
			}
		}

		helper.succeed();
	}

	/** They add biomes that the list of the game doesn't know, or put one of the game somewhere else. */
	@GameTest
	public void believesOtherMods(GameTestHelper helper) {
		HolderLookup<Biome> biomes = helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
		Holder<Biome> savanna = biomes.getOrThrow(Biomes.SAVANNA);
		Holder<Biome> plains = biomes.getOrThrow(Biomes.PLAINS);
		Holder<Biome> added = biomes.getOrThrow(Biomes.BASALT_DELTAS);
		asksTheWorld(helper, "a new savanna", HolderSet.direct(savanna, added), List.of(added), biome -> biome == plains ? added : biome);
		asksTheWorld(helper, "only a new biome", HolderSet.direct(added), List.of(added), biome -> biome == plains ? added : biome);
		asksTheWorld(helper, "savannas instead of plains", HolderSet.direct(savanna), List.of(), biome -> biome == plains ? savanna : biome);
		helper.succeed();
	}

	/** @param change what such a mod makes of a biome, in one of four regions */
	private static void asksTheWorld(GameTestHelper helper, String what, HolderSet<Biome> right, List<Holder<Biome>> added, UnaryOperator<Holder<Biome>> change) {
		Structures.World world = Structures.World.overworld(helper.getLevel(), 1L);
		BiomeSource source = world.generator().getBiomeSource();
		BiomeMod.change(source, added, (x, y, z, biome) -> Math.floorMod((x >> 8) + 2 * (z >> 8), 4) == 0 ? change.apply(biome) : biome);
		Climate.Sampler climate = world.random().createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		BiomeResolver biomes = source.createResolver(climate);
		BiomeFilter filter = new BiomeFilter(helper.getLevel().registryAccess(), source, climate, right);
		Random random = new Random(1L);
		int found = 0;

		for (int i = 0; i < PLACES; i++) {
			int x = random.nextInt(-100000, 100000);
			int z = random.nextInt(-100000, 100000);
			boolean isRight = right.contains(biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(HEIGHT), QuartPos.fromBlock(z)));
			helper.assertTrue(filter.isThere(x, HEIGHT, z) == isRight, "With a mod that makes " + what + " it should be " + isRight + " at " + x + ", " + z);
			found += isRight ? 1 : 0;
		}

		helper.assertTrue(found > 50, "With a mod that makes " + what + " it is only in " + found + " places");
	}
}
