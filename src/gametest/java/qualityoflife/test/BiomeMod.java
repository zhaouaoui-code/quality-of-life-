package qualityoflife.test;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.google.common.collect.MapMaker;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;

/** What other mods do with the biomes of a world. Its list stays the one of the game. */
public final class BiomeMod {
	/** What is at a place where the game has this biome, in quarters of chunks. */
	interface Change {
		Holder<Biome> at(int x, int y, int z, Holder<Biome> biome);
	}

	private record Changed(List<Holder<Biome>> added, Change change) {
	}

	private static final Map<BiomeSource, Changed> WORLDS = new MapMaker().weakKeys().makeMap();

	private BiomeMod() {
	}

	/** @param added the biomes that the game itself doesn't have there */
	static void change(BiomeSource source, List<Holder<Biome>> added, Change change) {
		WORLDS.put(source, new Changed(added, change));
	}

	public static Stream<Holder<Biome>> add(BiomeSource source, Stream<Holder<Biome>> biomes) {
		Changed changed = WORLDS.get(source);
		return changed == null ? biomes : Stream.concat(biomes, changed.added.stream());
	}

	public static BiomeResolver change(BiomeSource source, BiomeResolver biomes) {
		Changed changed = WORLDS.get(source);
		return changed == null ? biomes : (x, y, z) -> changed.change.at(x, y, z, biomes.getNoiseBiome(x, y, z));
	}
}
