package qualityoflife.building;

import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;

/**
 * Tells whether one of some rare biomes is somewhere. The biome of a place follows from six numbers of its climate. To work out
 * one of them takes a tenth of the time that the biome takes, and nearly everywhere the first or the second already says no.
 */
public final class BiomeFilter {
	/** How far beyond the edge of the right biomes the biome is looked up as well, in the numbers of {@link Climate}. */
	private static final long MARGIN = 500L;
	/**
	 * One number of the climate.
	 *
	 * @param lowest for each climate with a right biome how low it can be
	 * @param yes how often it says yes, compared with the others
	 */
	private record Question(DensitySampler.Bound sampler, long[] lowest, long[] highest, double yes) {
	}

	private final HolderSet<Biome> right;
	private final BiomeResolver biomes;
	/** Those that say no most often come first. None if the biomes of this world are not those of a list that the game knows. */
	private final List<Question> questions;
	private final int climates;

	public BiomeFilter(RegistryAccess registries, BiomeSource source, Climate.Sampler climate, HolderSet<Biome> right) {
		this.right = right;
		biomes = source.createResolver(climate);
		List<Pair<Climate.ParameterPoint, Holder<Biome>>> all = source instanceof MultiNoiseBiomeSource noise ? registries.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).listElements()
				.filter(list -> noise.stable(list.key())).findFirst().map(list -> list.value().parameters().values()).orElse(List.of()) : List.of();
		// Without the depth, because caves have biomes of their own.
		questions = all.isEmpty() ? List.of() : Stream.of(question(all, climate.temperature(), Climate.ParameterPoint::temperature), question(all, climate.humidity(), Climate.ParameterPoint::humidity),
				question(all, climate.continentalness(), Climate.ParameterPoint::continentalness), question(all, climate.erosion(), Climate.ParameterPoint::erosion), question(all, climate.weirdness(), Climate.ParameterPoint::weirdness))
				.sorted(Comparator.comparingDouble(Question::yes)).toList();
		climates = all.isEmpty() ? 0 : questions.getFirst().lowest.length;
	}

	private Question question(List<Pair<Climate.ParameterPoint, Holder<Biome>>> all, DensitySampler.Bound sampler, Function<Climate.ParameterPoint, Climate.Parameter> number) {
		List<Climate.Parameter> ranges = all.stream().filter(climate -> right.contains(climate.getSecond())).map(climate -> number.apply(climate.getFirst())).toList();
		// Beyond the ends of the list its outermost biomes go on.
		long first = all.stream().mapToLong(climate -> number.apply(climate.getFirst()).min()).min().orElseThrow();
		long last = all.stream().mapToLong(climate -> number.apply(climate.getFirst()).max()).max().orElseThrow();
		long[] lowest = ranges.stream().mapToLong(range -> range.min() == first ? Long.MIN_VALUE : range.min() - MARGIN).toArray();
		long[] highest = ranges.stream().mapToLong(range -> range.max() == last ? Long.MAX_VALUE : range.max() + MARGIN).toArray();
		double yes = all.stream().map(climate -> number.apply(climate.getFirst())).filter(other -> ranges.stream().anyMatch(range -> range.min() < other.max() && other.min() < range.max())).count();
		return new Question(sampler, lowest, highest, yes / all.size());
	}

	/** Whether one of them is at this block. */
	public boolean isThere(int x, int y, int z) {
		int quartX = QuartPos.fromBlock(x);
		int quartY = QuartPos.fromBlock(y);
		int quartZ = QuartPos.fromBlock(z);
		return isPossible(QuartPos.toBlock(quartX), QuartPos.toBlock(quartY), QuartPos.toBlock(quartZ)) && right.contains(biomes.getNoiseBiome(quartX, quartY, quartZ));
	}

	private boolean isPossible(int x, int y, int z) {
		boolean[] isOut = new boolean[climates];

		for (Question question : questions) {
			long number = Climate.quantizeCoord(question.sampler.sampleValue(x, y, z));
			boolean isAnyIn = false;

			for (int i = 0; i < climates; i++) {
				isOut[i] |= number < question.lowest[i] || number > question.highest[i];
				isAnyIn |= !isOut[i];
			}

			if (!isAnyIn) {
				return false;
			}
		}

		return true;
	}
}
