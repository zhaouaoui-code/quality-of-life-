package qualityoflife.colory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import qualityoflife.ferrite.FerriteCavePiece;
import qualityoflife.ferrite.FerriteCaveStructure;
import qualityoflife.ferrite.FerriteLand;

/** The land around a chunk, as the generator will build it. Nothing here loads or needs a chunk. */
final class OldLandAhead {
	/** Below this all caves are full of lava. */
	private static final int LAVA = -54;
	/** So many chunks away a structure can begin that comes here. */
	static final int RANGE = 12;
	/** So far around a structure there is none. Some of them also change the land around them. */
	private static final int DISTANCE = 4;
	private static final int DISTANCE_TO_CHANGES = 26;

	private final Structure.GenerationContext context;
	private final NoiseBasedChunkGenerator generator;
	private final NoiseGeneratorSettings settings;
	private final Climate.Sampler climate;
	private final BiomeResolver biomes;
	private final Map<ChunkPos, OldCarvedCaves> carved = new HashMap<>();
	private final List<StructureStart> ferriteCaves;
	private List<BoundingBox> structures;

	OldLandAhead(Structure.GenerationContext context, NoiseBasedChunkGenerator generator) {
		this.context = context;
		this.generator = generator;
		settings = generator.generatorSettings().value();
		// Those of the context are made for the surroundings of a single chunk.
		climate = context.randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		biomes = context.biomeSource().createResolver(climate);
		ferriteCaves = findStructures(FerriteCaveStructure.class::isInstance);
	}

	Holder<Biome> biome(int x, int y, int z) {
		return biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
	}

	/** The highest block there, or the bottom of a lake. */
	int ground(int x, int z) {
		return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState()) - 1;
	}

	/** How high the ferrite caves go that come into these columns, or this height if there are none. */
	int highestFerriteCave(BoundingBox columns, int height) {
		return ferriteCaves.stream().map(cave -> FerriteCavePiece.of(cave).cave()).filter(cave -> cave.intersects(columns.minX(), columns.minZ(), columns.maxX(), columns.maxZ()))
				.mapToInt(BoundingBox::maxY).reduce(height, Math::max);
	}

	boolean isInFerriteCave(BlockPos pos) {
		return ferriteCaves.stream().anyMatch(cave -> FerriteCavePiece.of(cave).isHollow(pos));
	}

	/** Fast, but it knows nothing about tunnels, water and lava. */
	ColoryLand roughly(BoundingBox box) {
		Box land = new Box(box);
		DensityBuffer density = land.density();

		for (int i = 0; i < land.cells.length; i++) {
			land.cells[i] = density.get(i) > 0.0F ? ColoryLand.ROCK : ColoryLand.AIR;
		}

		return withFerriteCaves(land);
	}

	ColoryLand exactly(BoundingBox box) {
		Box land = new Box(box);
		DensityBuffer density = land.density();
		int sea = settings.seaLevel();
		Aquifer.FluidStatus lava = new Aquifer.FluidStatus(Math.min(LAVA, sea), Blocks.LAVA.defaultBlockState());
		Aquifer.FluidStatus water = new Aquifer.FluidStatus(sea, settings.defaultFluid());

		try (NoiseChunk noise = new NoiseChunk(context.randomState(), Beardifier.EMPTY, settings, (x, y, z) -> y < lava.fluidLevel() ? lava : water, Blender.empty(), land.volume)) {
			for (int x = box.minX(); x <= box.maxX(); x++) {
				for (int z = box.minZ(); z <= box.maxZ(); z++) {
					OldCarvedCaves caves = carved.computeIfAbsent(new ChunkPos(x >> 4, z >> 4), chunk -> new OldCarvedCaves(chunk, generator, biomes, context.heightAccessor(), context.seed()));

					for (int y = land.volume.minBlockY(); y <= land.volume.maxBlockY(); y++) {
						int index = land.index(x, y, z);
						BlockState state = noise.aquifer().computeSubstance(x, y, z, density.get(index));

						// Between a tunnel and water there always stays some rock.
						if (state == null && caves.isHole(x, y, z)) {
							state = noise.aquifer().computeSubstance(x, y, z, 0.0);
						}

						land.cells[index] = state == null ? ColoryLand.ROCK : state.getFluidState().is(FluidTags.WATER) || state.getFluidState().is(FluidTags.LAVA) ? ColoryLand.FLUID : ColoryLand.AIR;
					}
				}
			}
		}

		return withFerriteCaves(land);
	}

	private ColoryLand withFerriteCaves(ColoryLand land) {
		return ferriteCaves.isEmpty() ? land : (x, y, z) -> {
			byte kind = land.at(x, y, z);

			for (StructureStart cave : ferriteCaves) {
				kind = FerriteLand.change(cave, x, y, z, kind);
			}

			return kind;
		};
	}

	/** Whether a structure of any other kind comes near this box. */
	boolean hasStructure(BoundingBox box) {
		if (structures == null) {
			structures = findStructures(OldLandAhead::isOther).stream().flatMap(start -> {
				int distance = start.getStructure().terrainAdaptation() == TerrainAdjustment.NONE ? DISTANCE : DISTANCE_TO_CHANGES;
				return start.getPieces().stream().map(piece -> piece.getBoundingBox().inflatedBy(distance));
			}).toList();
		}

		return structures.stream().anyMatch(box::intersects);
	}

	String describe(BoundingBox box) {
		hasStructure(box);
		StringBuilder text = new StringBuilder("surroundings " + box);

		for (StructureStart start : findStructures(OldLandAhead::isOther)) {
			int distance = start.getStructure().terrainAdaptation() == TerrainAdjustment.NONE ? DISTANCE : DISTANCE_TO_CHANGES;
			List<BoundingBox> near = start.getPieces().stream().map(piece -> piece.getBoundingBox()).filter(piece -> piece.inflatedBy(distance).intersects(box)).toList();

			if (!near.isEmpty()) {
				text.append("; ").append(context.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure())).append(" from chunk ").append(start.getChunkPos()).append(" as a whole ").append(start.getBoundingBox()).append(", near are ").append(near);
			}
		}

		return text.toString();
	}

	/** In ferrite caves there may be one, and another Colory is never near. */
	static boolean isOther(Structure structure) {
		return !(structure instanceof FerriteCaveStructure || structure instanceof ColoryStructure);
	}

	private List<StructureStart> findStructures(Predicate<Structure> which) {
		List<StructureStart> found = new ArrayList<>();
		context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements().forEach(set -> set.value().structures().stream().map(entry -> entry.structure()).filter(other -> which.test(other.value())).forEach(other -> {
			findStarts(set.value().placement()).filter(start -> isPossible(other.value(), set.value().placement(), start)).forEach(start -> {
				StructureStart structure = other.value().generate(other, Level.OVERWORLD, context.registryAccess(), generator, context.biomeSource(), climate, context.randomState(),
						context.structureTemplateManager(), context.seed(), start, 0, context.heightAccessor(), other.value().biomes()::contains);

				if (structure.isValid()) {
					found.add(structure);
				}
			});
		}));
		return found;
	}

	/** To ask for a ferrite cave takes long, and nearly everywhere there is no cherry grove. */
	private boolean isPossible(Structure structure, StructurePlacement placement, ChunkPos start) {
		return !(structure instanceof FerriteCaveStructure caves && placement instanceof RandomSpreadStructurePlacement spread)
				|| caves.isPossible(start, spread.spacing(), chunk -> caves.biomes().contains(biome(chunk.getMiddleBlockX(), caves.biomeHeight(generator, context.heightAccessor()), chunk.getMiddleBlockZ())));
	}

	/** The chunks around here in which the game asks for a structure. */
	private Stream<ChunkPos> findStarts(StructurePlacement placement) {
		ChunkPos here = context.chunkPos();

		if (!(placement instanceof RandomSpreadStructurePlacement spread)) {
			return Colory.stateOf(context.randomState()).stream().flatMap(state -> ChunkPos.rangeClosed(here, RANGE).filter(chunk -> placement.isStructureChunk(state, chunk.x(), chunk.z())));
		}

		List<ChunkPos> starts = new ArrayList<>();
		int spacing = spread.spacing();

		for (int x = Math.floorDiv(here.x() - RANGE, spacing); x <= Math.floorDiv(here.x() + RANGE, spacing); x++) {
			for (int z = Math.floorDiv(here.z() - RANGE, spacing); z <= Math.floorDiv(here.z() + RANGE, spacing); z++) {
				ChunkPos start = spread.getPotentialStructureChunk(context.seed(), x * spacing, z * spacing);

				if (start.getChessboardDistance(here) <= RANGE && spread.applyAdditionalChunkRestrictions(start.x(), start.z(), context.seed())) {
					starts.add(start);
				}
			}
		}

		return starts.stream();
	}

	/** Outside of the box everything counts as rock. */
	private final class Box implements ColoryLand {
		private final DensityVolume volume;
		private final byte[] cells;

		private Box(BoundingBox box) {
			int bottom = Math.max(box.minY(), context.heightAccessor().getMinY());
			volume = new DensityVolume(box.getXSpan(), Math.min(box.maxY(), context.heightAccessor().getMaxY()) - bottom + 1, box.getZSpan(), box.minX(), bottom, box.minZ(), 1, 1, 1);
			cells = new byte[volume.size()];
		}

		private DensityBuffer density() {
			DensityBuffer density = DensityBuffer.createUnpooled(volume.size());
			context.randomState().getSampler(settings.noiseRouter().finalDensity()).sampleVolume(SamplerContext.EMPTY_UNCACHED, density, volume);
			return density;
		}

		private int index(int x, int y, int z) {
			return volume.indexUnchecked(x - volume.minBlockX(), y - volume.minBlockY(), z - volume.minBlockZ());
		}

		@Override
		public byte at(int x, int y, int z) {
			return x < volume.minBlockX() || x > volume.maxBlockX() || y < volume.minBlockY() || y > volume.maxBlockY() || z < volume.minBlockZ() || z > volume.maxBlockZ() ? ROCK : cells[index(x, y, z)];
		}
	}
}
