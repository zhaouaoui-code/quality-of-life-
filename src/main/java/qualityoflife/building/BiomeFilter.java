package qualityoflife.building;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.google.common.collect.MapMaker;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;

/**
 * Tells whether one of some rare biomes is somewhere. The biome of a place follows from six numbers of its climate. To work out
 * one of them takes far less time than to look for the biome, and nearly everywhere the first or the second already says no.
 */
public final class BiomeFilter {
	/** How far beyond the edge of the right biomes the biome is looked up as well, in the numbers of {@link Climate}. */
	private static final long MARGIN = 500L;
	/** A number that says yes more often than this is not worth asking for. */
	private static final double MAX_YES = 0.8;
	/** At so many places, up to so many blocks away to each side, it is tried out once whether a world has the biomes of its list. */
	private static final int PLACES = 400;
	private static final int FAR = 30000;
	/** High in the air, because caves have biomes of their own. */
	private static final int HEIGHT = 319;

	/**
	 * One number of the climate.
	 *
	 * @param lowest for each climate with a right biome how low it can be
	 * @param yes how often it says yes, compared with the others
	 */
	private record Question(Function<Climate.Sampler, DensitySampler.Bound> number, long[] lowest, long[] highest, double yes) {
	}

	/**
	 * What is known about a world.
	 *
	 * @param list the climates of all its biomes, or nothing if they don't follow from a list that the game knows
	 * @param questions those for each group of right biomes. To find them takes longer than thousands of answers.
	 */
	private record World(List<Pair<Climate.ParameterPoint, Holder<Biome>>> list, Map<List<Holder<Biome>>, List<Question>> questions) {
	}

	/** The keys are weak, so that closed worlds are forgotten. */
	private static final Map<BiomeSource, World> KNOWN = new MapMaker().weakKeys().makeMap();

	private final HolderSet<Biome> right;
	private final BiomeResolver biomes;
	/** Those that say no most often come first. None if the biomes of this world don't follow from a list that the game knows, or if the right ones are everywhere. */
	private final List<Question> questions;
	private final List<DensitySampler.Bound> numbers;

	public BiomeFilter(RegistryAccess registries, BiomeSource source, Climate.Sampler climate, HolderSet<Biome> right) {
		this.right = right;
		biomes = source.createResolver(climate);
		World world = KNOWN.computeIfAbsent(source, any -> new World(findList(registries, source, climate), new ConcurrentHashMap<>()));
		questions = world.questions.computeIfAbsent(right.stream().toList(), any -> findQuestions(world.list, right));
		numbers = questions.stream().map(question -> question.number.apply(climate)).toList();
	}

	private static List<Pair<Climate.ParameterPoint, Holder<Biome>>> findList(RegistryAccess registries, BiomeSource source, Climate.Sampler climate) {
		return source instanceof MultiNoiseBiomeSource noise ? registries.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).listElements().filter(list -> noise.stable(list.key())).findFirst()
				.map(list -> list.value().parameters().values()).filter(list -> isTrue(list, source, climate)).orElse(List.of()) : List.of();
	}

	/** Whether the world has the biomes of its list where the list says. Other mods add some without writing them there, or put them somewhere else. */
	private static boolean isTrue(List<Pair<Climate.ParameterPoint, Holder<Biome>>> list, BiomeSource source, Climate.Sampler climate) {
		Map<Holder<Biome>, List<Climate.ParameterPoint>> climates = list.stream().collect(Collectors.groupingBy(Pair::getSecond, Collectors.mapping(Pair::getFirst, Collectors.toList())));

		if (!climates.keySet().equals(source.possibleBiomes())) {
			return false;
		}

		Climate.Parameter depths = list.stream().map(one -> one.getFirst().depth()).reduce((one, other) -> one.span(other)).orElseThrow();
		BiomeResolver biomes = source.createResolver(climate);
		Random random = new Random(0L);
		return IntStream.range(0, PLACES).allMatch(i -> {
			int x = QuartPos.fromBlock(random.nextInt(-FAR, FAR));
			int y = QuartPos.fromBlock(HEIGHT);
			int z = QuartPos.fromBlock(random.nextInt(-FAR, FAR));
			Climate.TargetPoint here = climate.sample(x, y, z);
			long distance = climates.getOrDefault(biomes.getNoiseBiome(x, y, z), List.of()).stream().mapToLong(one -> one.fitness(here)).min().orElse(Long.MAX_VALUE);
			// Only the depth is beyond the list so high up, and then no biome can be nearer. On the edge between two biomes both are right.
			return distance <= Mth.square(depths.distance(here.depth())) || list.stream().noneMatch(one -> one.getFirst().fitness(here) < distance);
		});
	}

	private static List<Question> findQuestions(List<Pair<Climate.ParameterPoint, Holder<Biome>>> all, HolderSet<Biome> right) {
		// Without the depth, because caves have biomes of their own.
		return all.isEmpty() ? List.of() : Stream.of(question(all, right, Climate.Sampler::temperature, Climate.ParameterPoint::temperature), question(all, right, Climate.Sampler::humidity, Climate.ParameterPoint::humidity),
				question(all, right, Climate.Sampler::continentalness, Climate.ParameterPoint::continentalness), question(all, right, Climate.Sampler::erosion, Climate.ParameterPoint::erosion),
				question(all, right, Climate.Sampler::weirdness, Climate.ParameterPoint::weirdness)).filter(question -> question.yes <= MAX_YES).sorted(Comparator.comparingDouble(Question::yes)).toList();
	}

	private static Question question(List<Pair<Climate.ParameterPoint, Holder<Biome>>> all, HolderSet<Biome> right, Function<Climate.Sampler, DensitySampler.Bound> number, Function<Climate.ParameterPoint, Climate.Parameter> range) {
		List<Climate.Parameter> ranges = all.stream().filter(climate -> right.contains(climate.getSecond())).map(climate -> range.apply(climate.getFirst())).toList();
		// Beyond the ends of the list its outermost biomes go on.
		long first = all.stream().mapToLong(climate -> range.apply(climate.getFirst()).min()).min().orElseThrow();
		long last = all.stream().mapToLong(climate -> range.apply(climate.getFirst()).max()).max().orElseThrow();
		long[] lowest = ranges.stream().mapToLong(one -> one.min() == first ? Long.MIN_VALUE : one.min() - MARGIN).toArray();
		long[] highest = ranges.stream().mapToLong(one -> one.max() == last ? Long.MAX_VALUE : one.max() + MARGIN).toArray();
		List<Climate.Parameter> different = ranges.stream().distinct().toList();
		double yes = all.stream().map(climate -> range.apply(climate.getFirst())).filter(other -> different.stream().anyMatch(one -> one.min() < other.max() && other.min() < one.max())).count();
		return new Question(number, lowest, highest, yes / all.size());
	}

	/** Whether one of them is at this block. */
	public boolean isThere(int x, int y, int z) {
		int quartX = QuartPos.fromBlock(x);
		int quartY = QuartPos.fromBlock(y);
		int quartZ = QuartPos.fromBlock(z);
		return isPossible(QuartPos.toBlock(quartX), QuartPos.toBlock(quartY), QuartPos.toBlock(quartZ)) && right.contains(biomes.getNoiseBiome(quartX, quartY, quartZ));
	}

	private boolean isPossible(int x, int y, int z) {
		boolean[] isOut = null;

		for (int i = 0; i < questions.size(); i++) {
			Question question = questions.get(i);
			long number = Climate.quantizeCoord(numbers.get(i).sampleValue(x, y, z));
			boolean isAnyIn = false;
			isOut = isOut == null ? new boolean[question.lowest.length] : isOut;

			for (int climate = 0; climate < isOut.length; climate++) {
				isOut[climate] |= number < question.lowest[climate] || number > question.highest[climate];
				isAnyIn |= !isOut[climate];
			}

			if (!isAnyIn) {
				return false;
			}
		}

		return true;
	}
}
