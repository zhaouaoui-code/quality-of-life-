package qualityoflife.colory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.common.collect.ImmutableList;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import org.jspecify.annotations.Nullable;

/** The tunnels and ravines of the land around a place. */
public final class Carvers {
	private final ChunkGenerator generator;
	private final BiomeResolver biomes;
	private final LevelHeightAccessor height;
	private final long seed;
	/** In all biomes of the game the same ones begin. So nobody has to ask for the biome of each chunk, which takes longer than all the tunnels. Empty if a data pack has changed that, and null before anyone asks. */
	private @Nullable List<Holder<WorldCarver>> everywhere;
	private final Map<ChunkPos, List<Holder<WorldCarver>>> starts = new HashMap<>();
	private final Map<ChunkPos, CarvedCaves> carved = new HashMap<>();

	public Carvers(ChunkGenerator generator, BiomeResolver biomes, LevelHeightAccessor height, long seed) {
		this.generator = generator;
		this.biomes = biomes;
		this.height = height;
		this.seed = seed;
	}

	private List<Holder<WorldCarver>> in(Holder<Biome> biome) {
		return ImmutableList.copyOf(generator.getBiomeGenerationSettings(biome).getCarvers());
	}

	/** Those that may begin in this chunk, in the order in which the game asks them. */
	List<Holder<WorldCarver>> startingIn(ChunkPos chunk) {
		if (everywhere == null) {
			List<List<Holder<WorldCarver>>> kinds = generator.getBiomeSource().possibleBiomes().stream().map(this::in).distinct().toList();
			everywhere = kinds.size() == 1 ? kinds.getFirst() : List.of();
		}

		return !everywhere.isEmpty() ? everywhere
				: starts.computeIfAbsent(chunk, start -> in(biomes.getNoiseBiome(QuartPos.fromBlock(start.getMinBlockX()), 0, QuartPos.fromBlock(start.getMinBlockZ()))));
	}

	/** What they cut out of the chunk with this block. */
	public CarvedCaves at(int x, int z) {
		return carved.computeIfAbsent(new ChunkPos(x >> 4, z >> 4), chunk -> new CarvedCaves(chunk, this, generator, height, seed));
	}
}
