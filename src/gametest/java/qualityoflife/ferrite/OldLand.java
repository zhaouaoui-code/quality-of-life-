package qualityoflife.ferrite;

import java.util.Arrays;
import java.util.function.Predicate;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.Structure.GenerationContext;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import org.jspecify.annotations.Nullable;

/** TEMPORARY: the land as it was worked out, only to be measured and compared. The world as the generator would build it. Nothing here loads or needs a chunk. */
final class OldLand implements CaveSites.Land, CaveLand {
	static long columnTime;
	static int columnCount;
	static long cutTime;
	static long biomeTime;
	static int biomeCount;
	static long neighborTime;
	static long highTime;
	static int fitCount;

	private static final int LOWEST_GROUND = 45;
	private static final int VILLAGE_DISTANCE = 9;
	private static final int OTHER_DISTANCE = 6;

	private final FerriteCaveStructure structure;
	private final GenerationContext context;
	private final @Nullable RandomSpreadStructurePlacement placement;
	private final BiomeResolver biomes;
	private final OldTunnels tunnels;
	private final int biomeHeight;

	OldLand(FerriteCaveStructure structure, GenerationContext context, @Nullable RandomSpreadStructurePlacement placement) {
		this.structure = structure;
		this.context = context;
		this.placement = placement;
		// The one of the context is made for the surroundings of a single chunk.
		biomes = context.biomeSource().createUncachedResolver(context.randomState());
		biomeHeight = structure.biomeHeight(context.chunkGenerator(), context.heightAccessor());
		tunnels = new OldTunnels(context, biomes);
	}

	@Override
	public long seed() {
		return context.seed();
	}

	@Override
	public @Nullable CaveGrove groveAt(int chunkX, int chunkZ) {
		return grove(chunkX * 16 + 8, chunkZ * 16 + 8);
	}

	@Override
	public @Nullable CaveGrove grove(int x, int z) {
		long time = System.nanoTime();
		Holder<Biome> biome = biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(biomeHeight), QuartPos.fromBlock(z));
		biomeTime += System.nanoTime() - time;
		biomeCount++;
		return placement != null && !structure.biomes().contains(biome) ? null : biome.is(Biomes.PALE_GARDEN) ? CaveGrove.PALE : CaveGrove.CHERRY;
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
		long time = System.nanoTime();
		boolean hasNeighbor = hasNeighbor(new ChunkPos(chunkX, chunkZ));
		neighborTime += System.nanoTime() - time;
		fitCount++;

		if (hasNeighbor) {
			return false;
		}

		time = System.nanoTime();
		boolean isHigh = isHigh(chunkX, chunkZ);
		highTime += System.nanoTime() - time;
		return isHigh;
	}

	/** Also a little further away from the middle, and no lake above it. */
	boolean isHigh(int chunkX, int chunkZ) {
		for (int i = 0; i < 9; i += 2) {
			byte[] column = columnWithoutTunnels(chunkX * 16 + 8 + (i / 3 - 1) * 12, chunkZ * 16 + 8 + (i % 3 - 1) * 12);

			if (column.length + BOTTOM < LOWEST_GROUND || column[column.length - 1] == FLUID) {
				return false;
			}
		}

		return true;
	}

	/** Whether there may be a building above it, such as a village. It is enough that the game asks for one in the right biome. */
	private boolean hasNeighbor(ChunkPos chunk) {
		return context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements().anyMatch(set -> set.value().placement() instanceof RandomSpreadStructurePlacement other
				&& isNear(other, chunk, isVillage(set) ? VILLAGE_DISTANCE : OTHER_DISTANCE, start -> isAbove(set.value(), start)));
	}

	private boolean isAbove(StructureSet set, ChunkPos start) {
		Holder<Biome> biome = biomes.getNoiseBiome(QuartPos.fromBlock(start.getMiddleBlockX()), QuartPos.fromBlock(biomeHeight), QuartPos.fromBlock(start.getMiddleBlockZ()));
		return set.structures().stream().map(entry -> entry.structure().value()).anyMatch(other -> other.step() == GenerationStep.Decoration.SURFACE_STRUCTURES && other.biomes().contains(biome));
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

	@Override
	public byte[] column(int x, int z) {
		long time = System.nanoTime();
		byte[] column = columnWithoutTunnels(x, z);
		long middle = System.nanoTime();
		tunnels.cut(x, z, column);
		columnTime += middle - time;
		cutTime += System.nanoTime() - middle;
		columnCount++;
		int length = column.length;

		while (length > 0 && column[length - 1] == AIR) {
			length--;
		}

		return length == column.length ? column : Arrays.copyOf(column, length);
	}

	byte[] columnWithoutTunnels(int x, int z) {
		NoiseColumn blocks = context.chunkGenerator().getBaseColumn(x, z, context.heightAccessor(), context.randomState());
		int top = context.heightAccessor().getMaxY();

		while (top >= BOTTOM && blocks.getBlock(top).isAir()) {
			top--;
		}

		byte[] column = new byte[Math.max(0, top + 1 - BOTTOM)];

		for (int i = 0; i < column.length; i++) {
			BlockState state = blocks.getBlock(BOTTOM + i);
			column[i] = state.isAir() ? AIR : state.getFluidState().isEmpty() ? ROCK : FLUID;
		}

		return column;
	}
}
