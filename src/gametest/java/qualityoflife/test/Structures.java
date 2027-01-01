package qualityoflife.test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import qualityoflife.QualityOfLife;

/** What the tests of all buildings need. */
final class Structures {
	static final LevelHeightAccessor OVERWORLD_HEIGHT = LevelHeightAccessor.create(-64, 384);

	private Structures() {
	}

	static Holder<Structure> get(ServerLevel level, String name) {
		return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(ResourceKey.create(Registries.STRUCTURE, QualityOfLife.id(name)));
	}

	static RandomSpreadStructurePlacement placement(ServerLevel level, String set) {
		return (RandomSpreadStructurePlacement) level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, QualityOfLife.id(set))).value().placement();
	}

	/** The topmost block of the ground. */
	static BlockPos surface(ServerLevel level, int x, int z) {
		level.getChunk(x >> 4, z >> 4);
		return new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
	}

	/** Chunk by chunk, in any order, as the game does it. */
	static void place(ServerLevel level, StructureStart start, int seed) {
		BoundingBox box = start.getBoundingBox();
		List<ChunkPos> chunks = new ArrayList<>();

		for (int x = box.minX() - 16 >> 4; x <= box.maxX() + 16 >> 4; x++) {
			for (int z = box.minZ() - 16 >> 4; z <= box.maxZ() + 16 >> 4; z++) {
				chunks.add(new ChunkPos(x, z));
				level.getChunk(x, z);
			}
		}

		Collections.shuffle(chunks, new Random(seed));
		chunks.forEach(chunk -> start.placeInChunk(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(),
				new BoundingBox(chunk.getMinBlockX(), level.getMinY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxY(), chunk.getMaxBlockZ()), chunk));
	}

	static boolean isFree(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getFluidState(pos).isEmpty();
	}

	static FlatLevelSource flat(Holder<Biome> biome, FlatLayerInfo... layers) {
		return new FlatLevelSource(new FlatLevelGeneratorSettings(Optional.empty(), biome, List.of()).withBiomeAndLayers(List.of(layers), Optional.empty(), biome));
	}

	/** A world that is never built. Its random state is new, so that nothing is remembered from the last time. */
	record World(ServerLevel level, ChunkGenerator generator, RandomState random, long seed, LevelHeightAccessor height) {
		static World of(ServerLevel level, ResourceKey<NoiseGeneratorSettings> settings, BiomeSource biomes, long seed) {
			Holder<NoiseGeneratorSettings> noise = level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(settings);
			return new World(level, new NoiseBasedChunkGenerator(biomes, noise), RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, noise.value()), seed, OVERWORLD_HEIGHT);
		}

		static World overworld(ServerLevel level, long seed) {
			return of(level, NoiseGeneratorSettings.OVERWORLD, MultiNoiseBiomeSource.createFromPreset(level.registryAccess()
					.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)), seed);
		}

		World forgetful() {
			return generator instanceof NoiseBasedChunkGenerator noise
					? new World(level, generator, RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, noise.generatorSettings().value()), seed, height)
					: this;
		}

		StructureStart ask(Holder<Structure> structure, ChunkPos chunk, Predicate<Holder<Biome>> allowed) {
			return structure.value().generate(structure, Level.OVERWORLD, level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED),
					random, level.getStructureTemplateManager(), seed, chunk, 0, height, allowed);
		}

		int ground(int x, int z) {
			return generator.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, height, random);
		}
	}
}
