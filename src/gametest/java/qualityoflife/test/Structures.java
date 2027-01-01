package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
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

	/** How high the land is there, without trees and plants. */
	static int ground(ServerLevel level, BlockPos column) {
		BlockPos.MutableBlockPos pos = column.atY(level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()) - 1).mutable();

		while (pos.getY() > level.getMinY() && (!level.getBlockState(pos).isCollisionShapeFullBlock(level, pos) || level.getBlockState(pos).is(BlockTags.LOGS) || level.getBlockState(pos).is(BlockTags.LEAVES))) {
			pos.move(Direction.DOWN);
		}

		return pos.getY();
	}

	/** Chunk by chunk, in any order, as the game does it. */
	static void place(ServerLevel level, StructureStart start, int seed) {
		place(level, start, seed, chunk -> {
		});
	}

	/** @param decorate what else grows in each chunk, which the game does right before it builds there */
	static void place(ServerLevel level, StructureStart start, int seed, Consumer<ChunkPos> decorate) {
		BoundingBox box = start.getBoundingBox();
		List<ChunkPos> chunks = new ArrayList<>();

		for (int x = box.minX() - 16 >> 4; x <= box.maxX() + 16 >> 4; x++) {
			for (int z = box.minZ() - 16 >> 4; z <= box.maxZ() + 16 >> 4; z++) {
				chunks.add(new ChunkPos(x, z));
				level.getChunk(x, z);
			}
		}

		Collections.shuffle(chunks, new Random(seed));
		chunks.forEach(chunk -> {
			decorate.accept(chunk);
			start.placeInChunk(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(),
					new BoundingBox(chunk.getMinBlockX(), level.getMinY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxY(), chunk.getMaxBlockZ()), chunk);
		});
	}

	/**
	 * What is left of trees around a building that were only taken away in part: logs without any leaf, and leaves that no log
	 * holds. It goes by the blocks, because leaves remember how far away their log was. Fallen trees never have leaves.
	 */
	static List<String> remains(ServerLevel level, BlockPos from, BlockPos to, BoundingBox building) {
		Set<BlockPos> leaves = new HashSet<>();
		Set<BlockPos> held = new HashSet<>();

		for (BlockPos pos : BlockPos.betweenClosed(from.offset(-LeavesBlock.DECAY_DISTANCE, -LeavesBlock.DECAY_DISTANCE, -LeavesBlock.DECAY_DISTANCE), to.offset(LeavesBlock.DECAY_DISTANCE, LeavesBlock.DECAY_DISTANCE, LeavesBlock.DECAY_DISTANCE))) {
			BlockState state = level.getBlockState(pos);

			if (state.is(BlockTags.LEAVES) && !state.getValueOrElse(LeavesBlock.PERSISTENT, false)) {
				leaves.add(pos.immutable());
			} else if (state.is(BlockTags.LOGS) && !building.isInside(pos)) {
				held.add(pos.immutable());
			}
		}

		List<BlockPos> logs = List.copyOf(held);

		for (int step = 1; step < LeavesBlock.DECAY_DISTANCE; step++) {
			held.addAll(held.stream().flatMap(pos -> Direction.stream().map(pos::relative)).filter(leaves::contains).toList());
		}

		// The game itself lets crowns grow so far that their outermost leaves are not held. They vanish soon.
		ArrayDeque<BlockPos> waiting = new ArrayDeque<>(held);

		while (!waiting.isEmpty()) {
			Direction.stream().map(waiting.poll()::relative).filter(pos -> leaves.contains(pos) && level.getBlockState(pos).getValueOrElse(LeavesBlock.DISTANCE, 0) == LeavesBlock.DECAY_DISTANCE && held.add(pos)).forEach(waiting::add);
		}

		BoundingBox area = BoundingBox.fromCorners(from, to);
		List<String> remains = new ArrayList<>(leaves.stream().filter(pos -> area.isInside(pos) && !held.contains(pos)).map(pos -> "a leaf without a log at " + pos.toShortString()).toList());
		Set<BlockPos> seen = new HashSet<>();

		for (BlockPos log : logs) {
			if (!area.isInside(log) || !seen.add(log)) {
				continue;
			}

			List<BlockPos> trunk = new ArrayList<>(List.of(log));
			boolean isTree = false;

			for (int i = 0; i < trunk.size(); i++) {
				for (BlockPos next : BlockPos.betweenClosed(trunk.get(i).offset(-1, -1, -1), trunk.get(i).offset(1, 1, 1))) {
					BlockState state = level.getBlockState(next);
					isTree |= state.is(BlockTags.LEAVES);

					if (state.is(BlockTags.LOGS) && !building.isInside(next) && !seen.contains(next)) {
						seen.add(next.immutable());
						trunk.add(next.immutable());
					}
				}
			}

			boolean isFallen = !level.getBlockState(log).is(Blocks.ACACIA_LOG) && (trunk.size() == 1 ? BlockPos.betweenClosedStream(log.offset(-5, -2, -5), log.offset(5, 2, 5)) : trunk.stream())
					.map(level::getBlockState).anyMatch(state -> state.is(BlockTags.LOGS) && state.getValueOrElse(RotatedPillarBlock.AXIS, Direction.Axis.Y) != Direction.Axis.Y);

			if (!isTree && !isFallen) {
				remains.add(trunk.size() + " logs without leaves at " + log.toShortString());
			}
		}

		return remains;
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
