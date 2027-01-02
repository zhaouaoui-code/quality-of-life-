package qualityoflife.colory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/** What Colories know about the other structures around them, next to what the game really builds there. */
public final class ColoryCheck {
	private ColoryCheck() {
	}

	/** As the game does it for a world that it loads. Without this nobody knows where the strongholds are. */
	public static void load(RandomState random, ChunkGeneratorStructureState state) {
		Colory.STATES.put(random, state);
	}

	/**
	 * Lets the game find all structures that start around this chunk.
	 *
	 * @param known how many pieces of each kind a Colory that starts here notices
	 * @return those that it doesn't
	 */
	public static List<String> findUnnoticed(ServerLevel level, ChunkPos chunk, Map<String, Integer> known) {
		NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
		RandomState random = level.getChunkSource().randomState();
		Structure.GenerationContext context = new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random,
				level.getStructureTemplateManager(), level.getSeed(), chunk, level, biome -> true);
		OtherStructures others = new OtherStructures(context, context.climateSampler(), context.biomeResolver());
		Stream<StructureStart> starts = ChunkPos.rangeClosed(chunk, LandAhead.RANGE).flatMap(pos -> level.getChunk(pos.x(), pos.z(), ChunkStatus.STRUCTURE_STARTS).getAllStarts().values().stream())
				.filter(start -> start.isValid() && OtherStructures.isOther(start.getStructure()));
		return starts.flatMap(start -> start.getPieces().stream().map(piece -> {
			known.merge(name(level, start), 1, Integer::sum);
			return others.isNear(piece.getBoundingBox()) ? null : name(level, start) + " at " + piece.getBoundingBox();
		})).filter(Objects::nonNull).toList();
	}

	/** How far away from this box the pieces of other structures are that come near it in the real world. Nothing is built for that. */
	public static Map<String, Integer> findDistances(ServerLevel level, BoundingBox box, int radius) {
		BoundingBox around = box.inflatedBy(radius);
		Map<String, Integer> distances = new HashMap<>();
		ChunkPos.rangeClosed(new ChunkPos(around.minX() >> 4, around.minZ() >> 4), new ChunkPos(around.maxX() >> 4, around.maxZ() >> 4)).forEach(chunk -> {
			level.getChunk(chunk.x(), chunk.z(), ChunkStatus.STRUCTURE_REFERENCES);

			for (StructureStart start : level.structureManager().startsForStructure(chunk.x(), chunk.z(), OtherStructures::isOther)) {
				start.getPieces().stream().map(piece -> distance(box, piece.getBoundingBox())).filter(distance -> distance <= radius).forEach(distance -> distances.merge(name(level, start), distance, Math::min));
			}
		});
		return distances;
	}

	/** How many blocks are between them, or -1 if they touch or overlap. */
	private static int distance(BoundingBox one, BoundingBox other) {
		int x = Math.max(one.minX() - other.maxX(), other.minX() - one.maxX());
		int y = Math.max(one.minY() - other.maxY(), other.minY() - one.maxY());
		int z = Math.max(one.minZ() - other.maxZ(), other.minZ() - one.maxZ());
		return Math.max(Math.max(x, y), z) - 1;
	}

	private static String name(ServerLevel level, StructureStart start) {
		return Objects.requireNonNull(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure())).getPath();
	}
}
