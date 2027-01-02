package qualityoflife.ferrite;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Predicate;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.collect.MapMaker;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import org.jspecify.annotations.Nullable;

import qualityoflife.building.Findable;
import qualityoflife.building.LandColumns;

/** The caves below cherry groves and pale gardens. The game asks for one in many chunks, and {@link CaveSites} chooses which of them get it. */
public class FerriteCaveStructure extends Structure implements Findable {
	public static final MapCodec<FerriteCaveStructure> CODEC = simpleCodec(FerriteCaveStructure::new);

	/** How far the smallest and the largest caves go to each side, in blocks. */
	private static final double SMALLEST = 11.0;
	private static final double LARGEST = 58.0;
	/** Chunks further away than 8 don't hear of the cave, so it ends before that. In blocks. */
	private static final int FURTHEST = 112;
	/** Lower than this there isn't enough rock for a cave. */
	private static final int LOWEST_GROUND = 45;
	/** How many chunks away from the middle the next village or outpost has to be, whose houses reach far, and how many everything else, such as a ruined portal with its lava. */
	private static final int VILLAGE_DISTANCE = 9;
	private static final int OTHER_DISTANCE = 6;

	/** To dig a cave takes up to half a second, and each Colory near it asks for it again. */
	private static final int MAX_KNOWN = 32;

	/** What is known about each world. The keys are weak, so that closed worlds are forgotten. */
	private final Map<RandomState, CaveSites> sites = new MapMaker().weakKeys().makeMap();
	/** The caves that start in some chunks, or nothing where there isn't enough room for one. */
	private final Map<RandomState, Cache<ChunkPos, Optional<FerriteCavePiece>>> caves = new MapMaker().weakKeys().makeMap();

	public FerriteCaveStructure(StructureSettings settings) {
		super(settings);
	}

	/** High in the air, because there may be caves with a biome of their own below. */
	@Override
	public int biomeHeight(ChunkGenerator generator, LevelHeightAccessor height) {
		return height.getMaxY();
	}

	@Override
	public int reach() {
		return 6;
	}

	@Override
	public boolean isPossible(ChunkPos start, int square, Predicate<ChunkPos> isRightBiome) {
		int cornerX = Math.floorDiv(start.x(), square) * square;
		int cornerZ = Math.floorDiv(start.z(), square) * square;
		return ChunkPos.rangeClosed(new ChunkPos(cornerX, cornerZ), new ChunkPos(cornerX + square - 1, cornerZ + square - 1)).anyMatch(isRightBiome);
	}

	@Override
	public BlockPos middle(StructureStart start) {
		return FerriteCavePiece.of(start).show().below();
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		ChunkPos chunk = context.chunkPos();
		RandomSpreadStructurePlacement placement = isAskedByHand(context) ? null : findPlacement(context);
		Land land = new Land(context, placement);
		CaveSites.Site site = placement == null ? land.isHigh(chunk.x(), chunk.z()) ? new CaveSites.Site(chunk.x(), chunk.z(), chunk.pack(), 4) : null
				: sites.computeIfAbsent(context.randomState(), world -> new CaveSites()).find(chunk.x(), chunk.z(), land);

		if (site == null) {
			return Optional.empty();
		}

		BlockPos middle = new BlockPos(site.chunkX() * 16 + 8, biomeHeight(context.chunkGenerator(), context.heightAccessor()), site.chunkZ() * 16 + 8);
		return Optional.of(new GenerationStub(middle, pieces -> {
			long seed = context.random().nextLong();
			(placement == null ? dig(land, seed, middle, site) : digOnce(context, () -> dig(land, seed, middle, site))).ifPresent(pieces::addPiece);
		}));
	}

	/** Whether the cave that the game asks for in the chunk of this context can come into this box. Nothing is dug for that. */
	public boolean canReach(GenerationContext context, BoundingBox box) {
		return findValidGenerationPoint(context).map(GenerationStub::position)
				.filter(middle -> box.inflatedBy(furthest(context.chunkPos().getChessboardDistance(ChunkPos.containing(middle)))).isInside(middle.getX(), box.minY(), middle.getZ())).isPresent();
	}

	/** How far the cave goes to each side at most, if its middle is so many chunks away from the one in which the game asks for it. In blocks. */
	private static int furthest(int chunks) {
		return FURTHEST - 16 * chunks;
	}

	private Optional<FerriteCavePiece> digOnce(GenerationContext context, Callable<Optional<FerriteCavePiece>> work) {
		try {
			return caves.computeIfAbsent(context.randomState(), world -> CacheBuilder.newBuilder().maximumSize(MAX_KNOWN).build()).get(context.chunkPos(), work);
		} catch (ExecutionException problem) {
			throw new IllegalStateException(problem);
		}
	}

	/** Small ones more often than large ones, and large ones only below large groves. */
	private Optional<FerriteCavePiece> dig(Land land, long seed, BlockPos middle, CaveSites.Site site) {
		Random random = new Random(seed);
		double largest = Math.min(LARGEST, 10 + 13 * site.inland());
		double reach = SMALLEST + (largest - SMALLEST) * Math.pow(random.nextDouble(), 1.4);
		double dice = random.nextDouble();
		CaveLook look = dice < 0.26 ? CaveLook.OPENING : dice < 0.77 ? CaveLook.SPIKE : CaveLook.HIDDEN;
		int around = CavePlan.around(reach);

		try (Ground ground = new Ground(land, new BoundingBox(middle.getX() - around, CaveLand.BOTTOM, middle.getZ() - around, middle.getX() + around, CaveLand.BOTTOM, middle.getZ() + around))) {
			CavePlan plan = CavePlan.make(ground, seed, middle.getX(), middle.getZ(), reach, furthest(site.distanceToStart()), look);
			return Optional.ofNullable(plan).map(cave -> new FerriteCavePiece(cave, seed, CaveLand.BOTTOM + ground.column(cave.showX(), cave.showZ()).length));
		}
	}

	/** The place command allows every biome. Then the cave has to be right here. */
	private boolean isAskedByHand(GenerationContext context) {
		return context.registryAccess().lookupOrThrow(Registries.BIOME).listElements().anyMatch(biome -> !biomes().contains(biome) && context.validBiome().test(biome));
	}

	/** Tells in which chunks the game asks for this structure. Data packs can change it. */
	private @Nullable RandomSpreadStructurePlacement findPlacement(GenerationContext context) {
		return context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements()
				.filter(set -> set.value().structures().stream().anyMatch(entry -> entry.structure().value() == this))
				.map(set -> set.value().placement())
				.filter(RandomSpreadStructurePlacement.class::isInstance)
				.map(RandomSpreadStructurePlacement.class::cast)
				.findFirst().orElse(null);
	}

	/** Whether there is a ferrite cave so near to this place that lava would run into it. */
	public static boolean isNear(WorldGenLevel level, BlockPos pos) {
		return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(Ferrite.CAVE).map(Holder::value)
				.filter(cave -> !level.getChunk(pos).getReferencesForStructure(cave).isEmpty())
				.map(cave -> {
					StructureManager structures = level.getLevel().structureManager();
					return (level instanceof WorldGenRegion region ? structures.forWorldGenRegion(region) : structures).getStructureWithPieceAt(pos.getX(), pos.getY(), pos.getZ(), cave).isValid();
				}).orElse(false);
	}

	@Override
	public StructureType<?> type() {
		return Ferrite.CAVE_TYPE;
	}

	/** The world as the generator would build it. Nothing here loads or needs a chunk. */
	final class Land implements CaveSites.Land {
		private final GenerationContext context;
		private final @Nullable RandomSpreadStructurePlacement placement;
		private final BiomeResolver biomes;
		private final int biomeHeight;

		Land(GenerationContext context, @Nullable RandomSpreadStructurePlacement placement) {
			this.context = context;
			this.placement = placement;
			// The one of the context is made for the surroundings of a single chunk.
			biomes = context.biomeSource().createUncachedResolver(context.randomState());
			biomeHeight = biomeHeight(context.chunkGenerator(), context.heightAccessor());
		}

		@Override
		public long seed() {
			return context.seed();
		}

		@Override
		public @Nullable CaveGrove groveAt(int chunkX, int chunkZ) {
			return grove(chunkX * 16 + 8, chunkZ * 16 + 8);
		}

		private @Nullable CaveGrove grove(int x, int z) {
			Holder<Biome> biome = biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(biomeHeight), QuartPos.fromBlock(z));
			return placement != null && !biomes().contains(biome) ? null : biome.is(Biomes.PALE_GARDEN) ? CaveGrove.PALE : CaveGrove.CHERRY;
		}

		@Override
		public int square() {
			return placement.spacing();
		}

		@Override
		public long start(int chunkX, int chunkZ) {
			return placement.getPotentialStructureChunk(context.seed(), chunkX, chunkZ).pack();
		}

		@Override
		public boolean fits(int chunkX, int chunkZ) {
			return !hasNeighbor(new ChunkPos(chunkX, chunkZ)) && isHigh(chunkX, chunkZ);
		}

		/** Also a little further away from the middle, and no lake above it. */
		private boolean isHigh(int chunkX, int chunkZ) {
			int middleX = chunkX * 16 + 8;
			int middleZ = chunkZ * 16 + 8;

			try (LandColumns columns = new LandColumns(context, new BoundingBox(middleX - 12, LOWEST_GROUND - 1, middleZ - 12, middleX + 12, LOWEST_GROUND - 1, middleZ + 12))) {
				for (int i = 0; i < 9; i += 2) {
					NoiseColumn column = columns.column(middleX + (i / 3 - 1) * 12, middleZ + (i % 3 - 1) * 12);
					int top = top(context, column, LOWEST_GROUND - 1);

					if (top < LOWEST_GROUND - 1 || !column.getBlock(top).getFluidState().isEmpty()) {
						return false;
					}
				}
			}

			return true;
		}

		/** Whether there may be a building above it, such as a village. It is enough that the game asks for one in the right biome. */
		private boolean hasNeighbor(ChunkPos chunk) {
			return context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements().anyMatch(set -> set.value().placement() instanceof RandomSpreadStructurePlacement other
					&& set.value().structures().stream().anyMatch(entry -> isOnTheGround(entry.structure().value())) && isNear(other, chunk, isVillage(set) ? VILLAGE_DISTANCE : OTHER_DISTANCE, start -> isAbove(set.value(), start)));
		}

		private boolean isAbove(StructureSet set, ChunkPos start) {
			Holder<Biome> biome = biomes.getNoiseBiome(QuartPos.fromBlock(start.getMiddleBlockX()), QuartPos.fromBlock(biomeHeight), QuartPos.fromBlock(start.getMiddleBlockZ()));
			return set.structures().stream().map(entry -> entry.structure().value()).anyMatch(other -> isOnTheGround(other) && other.biomes().contains(biome));
		}

		private static boolean isOnTheGround(Structure structure) {
			return structure.step() == GenerationStep.Decoration.SURFACE_STRUCTURES;
		}

		private static boolean isVillage(Holder<StructureSet> set) {
			return set.is(BuiltinStructureSets.VILLAGES) || set.is(BuiltinStructureSets.PILLAGER_OUTPOSTS);
		}

		private boolean isNear(RandomSpreadStructurePlacement other, ChunkPos chunk, int distance, Predicate<ChunkPos> isThere) {
			int spacing = other.spacing();

			for (int x = Math.floorDiv(chunk.x() - distance, spacing); x <= Math.floorDiv(chunk.x() + distance, spacing); x++) {
				for (int z = Math.floorDiv(chunk.z() - distance, spacing); z <= Math.floorDiv(chunk.z() + distance, spacing); z++) {
					ChunkPos start = other.getPotentialStructureChunk(context.seed(), x * spacing, z * spacing);

					if (start.getChessboardDistance(chunk) <= distance && other.applyAdditionalChunkRestrictions(start.x(), start.z(), context.seed()) && isThere.test(start)) {
						return true;
					}
				}
			}

			return false;
		}
	}

	/** The highest block that isn't air, or the one below the lowest if there is none. */
	private static int top(GenerationContext context, NoiseColumn column, int lowest) {
		int top = context.heightAccessor().getMaxY();

		while (top >= lowest && column.getBlock(top).isAir()) {
			top--;
		}

		return top;
	}

	/** What there is in the land around the middle of a cave. */
	final class Ground implements CaveLand, AutoCloseable {
		private final Land land;
		private final LandColumns columns;
		private final Tunnels tunnels;

		Ground(Land land, BoundingBox area) {
			this.land = land;
			columns = new LandColumns(land.context, area);
			tunnels = new Tunnels(land.context, land.biomes, columns);
		}

		@Override
		public void close() {
			columns.close();
		}

		@Override
		public @Nullable CaveGrove grove(int x, int z) {
			return land.grove(x, z);
		}

		@Override
		public byte[] column(int x, int z) {
			NoiseColumn blocks = columns.column(x, z);
			byte[] column = new byte[top(land.context, blocks, BOTTOM) + 1 - BOTTOM];

			for (int i = 0; i < column.length; i++) {
				BlockState state = blocks.getBlock(BOTTOM + i);
				column[i] = state.isAir() ? AIR : state.getFluidState().isEmpty() ? ROCK : FLUID;
			}

			tunnels.cut(x, z, column);
			int length = column.length;

			while (length > 0 && column[length - 1] == AIR) {
				length--;
			}

			return length == column.length ? column : Arrays.copyOf(column, length);
		}
	}
}
