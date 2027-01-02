package qualityoflife.colory;

import java.util.List;
import java.util.Map;

import com.google.common.collect.MapMaker;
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
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.op.InterpolatedFunction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import qualityoflife.building.BiomeFilter;
import qualityoflife.ferrite.FerriteCavePiece;
import qualityoflife.ferrite.FerriteCaveStructure;
import qualityoflife.ferrite.FerriteLand;

/** The land around a chunk, as the generator will build it. Nothing here loads or needs a chunk. */
final class LandAhead implements AutoCloseable {
	/** Below this all caves are full of lava. */
	private static final int LAVA = -54;
	/** So many chunks away a ferrite cave can begin that comes here. */
	static final int RANGE = 12;
	/** As open as land can be, so that no rock stays between two lakes. */
	private static final double OPEN = -100.0;

	/** The land without the interpolation between the corners of the cells. Both are weak, because the world itself keeps it. */
	private static final Map<RandomState, DensitySampler> CORNERS = new MapMaker().weakKeys().weakValues().makeMap();

	private final Structure.GenerationContext context;
	private final NoiseBasedChunkGenerator generator;
	private final NoiseGeneratorSettings settings;
	private final Climate.Sampler climate;
	private final BiomeResolver biomes;
	private final Carvers carvers;
	private final OtherStructures others;
	private final List<StructureStart> ferriteCaves;
	private final BoundingBox middles;
	private final DensityBufferPool buffers;
	/** Knows where water and lava are. */
	private final NoiseChunk noise;

	/** @param middles where somebody looks for a place. It goes up as high as the ferrite caves there. */
	LandAhead(Structure.GenerationContext context, NoiseBasedChunkGenerator generator, BoundingBox middles) {
		this.context = context;
		this.generator = generator;
		settings = generator.generatorSettings().value();
		// Those of the context are made for the surroundings of a single chunk.
		climate = context.randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		biomes = context.biomeSource().createResolver(climate);
		carvers = new Carvers(generator, biomes, context.heightAccessor(), context.seed());
		others = new OtherStructures(context, climate, biomes);
		ferriteCaves = findFerriteCaves(ColorySites.around(middles));
		int highest = ferriteCaves.stream().map(cave -> FerriteCavePiece.of(cave).cave()).filter(cave -> cave.intersects(middles.minX(), middles.minZ(), middles.maxX(), middles.maxZ()))
				.mapToInt(BoundingBox::maxY).reduce(middles.maxY(), Math::max);
		this.middles = middles.encapsulate(new BlockPos(middles.minX(), highest, middles.minZ()));
		buffers = context.randomState().acquireDensityBufferPool();
		int sea = settings.seaLevel();
		Aquifer.FluidStatus lava = new Aquifer.FluidStatus(Math.min(LAVA, sea), Blocks.LAVA.defaultBlockState());
		Aquifer.FluidStatus water = new Aquifer.FluidStatus(sea, settings.defaultFluid());
		noise = new NoiseChunk(context.randomState(), Beardifier.EMPTY, settings, (x, y, z) -> y < lava.fluidLevel() ? lava : water, Blender.empty(), volume(ColorySites.around(this.middles)));
	}

	@Override
	public void close() {
		noise.close();
		context.randomState().releaseDensityBufferPool(buffers);
	}

	BoundingBox middles() {
		return middles;
	}

	Holder<Biome> biome(int x, int y, int z) {
		return biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
	}

	/** The highest block there, or the bottom of a lake. */
	int ground(int x, int z) {
		return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState()) - 1;
	}

	OtherStructures others() {
		return others;
	}

	boolean isInFerriteCave(BlockPos pos) {
		return ferriteCaves.stream().anyMatch(cave -> FerriteCavePiece.of(cave).isHollow(pos));
	}

	/** Those that can come into this box. */
	private List<StructureStart> findFerriteCaves(BoundingBox around) {
		ChunkPos here = context.chunkPos();
		return context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements().filter(set -> set.value().placement() instanceof RandomSpreadStructurePlacement)
				.flatMap(set -> set.value().structures().stream().map(entry -> entry.structure()).filter(structure -> structure.value() instanceof FerriteCaveStructure).flatMap(structure -> {
					FerriteCaveStructure caves = (FerriteCaveStructure) structure.value();
					BiomeFilter groves = new BiomeFilter(context.registryAccess(), context.biomeSource(), climate, caves.biomes());
					int height = caves.biomeHeight(generator, context.heightAccessor());
					// To ask for a cave takes long, and nearly everywhere there is no cherry grove.
					return OtherStructures.findStarts(context, set.value().placement(), new ChunkPos(here.x() - RANGE, here.z() - RANGE), new ChunkPos(here.x() + RANGE, here.z() + RANGE))
							.filter(start -> caves.isPossible(start, ((RandomSpreadStructurePlacement) set.value().placement()).spacing(), chunk -> groves.isThere(chunk.getMiddleBlockX(), height, chunk.getMiddleBlockZ())))
							.filter(start -> caves.canReach(new Structure.GenerationContext(context.registryAccess(), generator, context.biomeSource(), climate, context.randomState(), context.structureTemplateManager(), context.seed(), start, context.heightAccessor(), caves.biomes()::contains), around))
							.map(start -> caves.generate(structure, Level.OVERWORLD, context.registryAccess(), generator, context.biomeSource(), climate, context.randomState(), context.structureTemplateManager(), context.seed(), start, 0, context.heightAccessor(), caves.biomes()::contains));
				})).filter(StructureStart::isValid).toList();
	}

	/** What there is at a block if the land is open there. */
	byte ifOpen(int x, int y, int z) {
		return context.heightAccessor().isOutsideBuildHeight(y) ? ColoryLand.ROCK : withFerriteCaves(x, y, z, kind(noise.aquifer().computeSubstance(x, y, z, OPEN)));
	}

	private static byte kind(BlockState state) {
		return state == null ? ColoryLand.ROCK : state.getFluidState().is(FluidTags.WATER) || state.getFluidState().is(FluidTags.LAVA) ? ColoryLand.FLUID : ColoryLand.AIR;
	}

	/** @param kind what is there without the ferrite caves */
	byte withFerriteCaves(int x, int y, int z, byte kind) {
		if (context.heightAccessor().isOutsideBuildHeight(y)) {
			return ColoryLand.ROCK;
		}

		for (StructureStart cave : ferriteCaves) {
			kind = FerriteLand.change(cave, x, y, z, kind);
		}

		return kind;
	}

	/**
	 * How dense the land is at a few places, without any of the land in between. This is right at the corners of the cells in which the game
	 * works it out, and elsewhere it is a little different.
	 */
	DensityBuffer corners(DensityVolume volume) {
		return sample(CORNERS.computeIfAbsent(context.randomState(), random -> random.getSampler(withoutInterpolation(settings.noiseRouter().finalDensity()))), volume);
	}

	private static DensityFunction withoutInterpolation(DensityFunction land) {
		return new DfRewriteRule() {
			@Override
			public DensityFunction rewrite(DensityFunction part) {
				return part instanceof InterpolatedFunction interpolated ? rewrite(interpolated.input()) : part instanceof DensityFunctions.HolderHolder holder ? rewrite(holder.function().value()) : part.rewriteChildren(this);
			}
		}.rewrite(land);
	}

	/** With the caches of the game this takes half of the time. */
	private DensityBuffer sample(DensitySampler sampler, DensityVolume volume) {
		DensityBuffer density = DensityBuffer.createUnpooled(volume.size());
		sampler.sampleVolume(SamplerContext.builder().useBufferArena(buffers).enableCaches().build(), density, volume);
		return density;
	}

	private DensityVolume volume(BoundingBox box) {
		int bottom = Math.max(box.minY(), context.heightAccessor().getMinY());
		return new DensityVolume(box.getXSpan(), Math.min(box.maxY(), context.heightAccessor().getMaxY()) - bottom + 1, box.getZSpan(), box.minX(), bottom, box.minZ(), 1, 1, 1);
	}

	/** Each block of a small part of it. Outside of that everything counts as rock. */
	final class Box implements ColoryLand {
		/** Open or closed by the land itself, and nobody has asked yet what water, lava, tunnels and ravines make of that. */
		private static final byte OPEN_LAND = 3;
		private static final byte CLOSED_LAND = 4;

		private final DensityVolume volume;
		private final DensityBuffer density;
		private final byte[] cells;
		private boolean hasWater;
		private boolean hasTunnels;

		/** At first it knows nothing about tunnels, water and lava. */
		Box(BoundingBox box) {
			volume = volume(box);
			density = sample(context.randomState().getSampler(settings.noiseRouter().finalDensity()), volume);
			cells = new byte[volume.size()];

			for (int i = 0; i < cells.length; i++) {
				cells[i] = density.get(i) > 0.0F ? CLOSED_LAND : OPEN_LAND;
			}
		}

		/** From now on there are water and lava. */
		void flood() {
			hasWater = true;
		}

		/** From now on there are tunnels and ravines as well. */
		void carve() {
			hasTunnels = true;
		}

		@Override
		public byte at(int x, int y, int z) {
			return withFerriteCaves(x, y, z, x < volume.minBlockX() || x > volume.maxBlockX() || y < volume.minBlockY() || y > volume.maxBlockY() || z < volume.minBlockZ() || z > volume.maxBlockZ() ? ROCK
					: cell(x, y, z, volume.indexUnchecked(x - volume.minBlockX(), y - volume.minBlockY(), z - volume.minBlockZ())));
		}

		/** Only the blocks that somebody asks for are worked out, each once. */
		private byte cell(int x, int y, int z, int index) {
			if (cells[index] == OPEN_LAND) {
				if (!hasWater) {
					return AIR;
				}

				byte kind = kind(noise.aquifer().computeSubstance(x, y, z, density.get(index)));
				cells[index] = kind == ROCK ? CLOSED_LAND : kind;
			}

			if (cells[index] == CLOSED_LAND) {
				if (!hasTunnels) {
					return ROCK;
				}

				// Between a tunnel and water there always stays some rock.
				cells[index] = carvers.at(x, z).isHole(x, y, z) ? kind(noise.aquifer().computeSubstance(x, y, z, 0.0)) : ROCK;
			}

			return cells[index];
		}
	}
}
