package qualityoflife.colory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.structures.OceanMonumentStructure;

import qualityoflife.building.Findable;
import qualityoflife.ferrite.FerriteCaveStructure;

/** What else the game builds around a place. Some structures take longer to work out than all the rest of the search for a Colory, so this only does it if a part of one can really be there. */
final class OtherStructures {
	/** Chunks further away than this from the one where a structure starts don't hear of it. */
	private static final int RANGE = 8;
	/** So far around a structure there is none. Some of them also change the land around them. */
	private static final int DISTANCE = 4;
	private static final int DISTANCE_TO_CHANGES = 26;
	/** Nothing of our own buildings is lower than this, because they stand on dry and level land. */
	private static final int LOWEST_BUILDING = 40;
	/** And nothing of villages and outposts. Their streets can go down into caves that are open at the top. To put one together takes long, and deeper down there are enough other walls, so nothing above that comes near one at all. */
	private static final int LOWEST_STREET = 16;
	/** How much room a structure with jigsaws leaves between its edge and the furthest chunk that hears of it, if it changes the land around it. */
	private static final int JIGSAW_EDGE = 12;

	/** @param hasStreets whether it is a village or an outpost */
	private record Kind(Structure structure, StructurePlacement placement, boolean hasStreets) {
		private int lowest() {
			return structure instanceof Findable ? LOWEST_BUILDING : hasStreets ? LOWEST_STREET : Integer.MIN_VALUE;
		}

		private BoundingBox around(BoundingBox box) {
			return box.inflatedBy(structure.terrainAdaptation() == TerrainAdjustment.NONE ? DISTANCE : DISTANCE_TO_CHANGES);
		}
	}

	private record Start(Kind kind, ChunkPos chunk) {
	}

	private final Structure.GenerationContext context;
	private final Climate.Sampler climate;
	private final BiomeResolver biomes;
	/** Those that take long come last. */
	private final List<Kind> kinds;
	private final Map<Start, Optional<Structure.GenerationStub>> starts = new HashMap<>();
	private final Map<Start, List<BoundingBox>> pieces = new HashMap<>();

	OtherStructures(Structure.GenerationContext context, Climate.Sampler climate, BiomeResolver biomes) {
		this.context = context;
		this.climate = climate;
		this.biomes = biomes;
		kinds = context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements()
				.flatMap(set -> set.value().structures().stream().map(entry -> entry.structure().value()).map(structure -> new Kind(structure, set.value().placement(), hasStreets(set))))
				.filter(kind -> isOther(kind.structure) && kind.structure.biomes().stream().anyMatch(context.biomeSource().possibleBiomes()::contains))
				.sorted(Comparator.comparing(kind -> kind.structure instanceof JigsawStructure)).toList();
	}

	private static boolean hasStreets(Holder<StructureSet> set) {
		return set.is(BuiltinStructureSets.VILLAGES) || set.is(BuiltinStructureSets.PILLAGER_OUTPOSTS);
	}

	/** In ferrite caves there may be one, and another Colory is never near. */
	static boolean isOther(Structure structure) {
		return !(structure instanceof FerriteCaveStructure || structure instanceof ColoryStructure);
	}

	/** Whether any of them comes near this box. */
	boolean isNear(BoundingBox box) {
		return isNear(box, start -> true);
	}

	/** Whether that is already clear without any work. */
	boolean isClearlyNear(BoundingBox box) {
		return isNear(box, start -> start.kind.hasStreets || pieces.containsKey(start));
	}

	private boolean isNear(BoundingBox box, Predicate<Start> which) {
		return kinds.stream().anyMatch(kind -> findStarts(kind, box).filter(which).anyMatch(start -> canReach(start, box) && (kind.hasStreets || findPieces(start).stream().anyMatch(kind.around(box)::intersects))));
	}

	/** Whether it takes long to answer that, because all parts of a large structure have to be put together. */
	boolean takesLong(BoundingBox box) {
		return kinds.stream().filter(kind -> kind.structure instanceof JigsawStructure && !kind.hasStreets).anyMatch(kind -> findStarts(kind, box).anyMatch(start -> canReach(start, box)));
	}

	/** Where the game asks for a structure of this kind that could come near this box. */
	private Stream<Start> findStarts(Kind kind, BoundingBox box) {
		BoundingBox around = kind.around(box);
		return around.maxY() < kind.lowest() ? Stream.empty() : findStarts(context, kind.placement, new ChunkPos((around.minX() >> 4) - RANGE, (around.minZ() >> 4) - RANGE), new ChunkPos((around.maxX() >> 4) + RANGE, (around.maxZ() >> 4) + RANGE))
				.map(chunk -> new Start(kind, chunk));
	}

	/** Whether there is one, and not too far away. None of the parts of those with jigsaws is further away from the middle one than this. */
	private boolean canReach(Start start, BoundingBox box) {
		return starts.computeIfAbsent(start, this::find).filter(stub -> !(start.kind.structure instanceof JigsawStructure jigsaw)
				|| new BoundingBox(stub.position()).inflatedBy(JigsawStructure.MAX_TOTAL_STRUCTURE_RANGE - (jigsaw.terrainAdaptation() == TerrainAdjustment.NONE ? 0 : JIGSAW_EDGE) + 1).intersects(start.kind.around(box))).isPresent();
	}

	private List<BoundingBox> findPieces(Start start) {
		return pieces.computeIfAbsent(start, any -> starts.get(start).orElseThrow().getPiecesBuilder().build().pieces().stream().map(StructurePiece::getBoundingBox).toList());
	}

	/** Whether there is one, and where, as the game finds out. */
	private Optional<Structure.GenerationStub> find(Start start) {
		Structure structure = start.kind.structure;
		ChunkPos chunk = start.chunk;

		// It looks at all biomes around it, and that takes long. Nearly everywhere the one in the middle is wrong already.
		if (structure instanceof OceanMonumentStructure && !biomes.getNoiseBiome(QuartPos.fromBlock(chunk.getMiddleBlockX()), QuartPos.fromBlock(context.chunkGenerator().getSeaLevel()), QuartPos.fromBlock(chunk.getMiddleBlockZ()))
				.is(BiomeTags.REQUIRED_OCEAN_MONUMENT_SURROUNDING)) {
			return Optional.empty();
		}

		return structure.findValidGenerationPoint(new Structure.GenerationContext(context.registryAccess(), context.chunkGenerator(), context.biomeSource(), climate, context.randomState(),
				context.structureTemplateManager(), context.seed(), chunk, context.heightAccessor(), structure.biomes()::contains));
	}

	/** The chunks between these two in which the game asks for a structure. */
	static Stream<ChunkPos> findStarts(Structure.GenerationContext context, StructurePlacement placement, ChunkPos from, ChunkPos to) {
		if (!(placement instanceof RandomSpreadStructurePlacement spread)) {
			return Colory.stateOf(context.randomState()).stream().flatMap(state -> ChunkPos.rangeClosed(from, to).filter(chunk -> placement.isStructureChunk(state, chunk.x(), chunk.z())));
		}

		List<ChunkPos> starts = new ArrayList<>();
		int spacing = spread.spacing();

		for (int x = Math.floorDiv(from.x(), spacing); x <= Math.floorDiv(to.x(), spacing); x++) {
			for (int z = Math.floorDiv(from.z(), spacing); z <= Math.floorDiv(to.z(), spacing); z++) {
				ChunkPos start = spread.getPotentialStructureChunk(context.seed(), x * spacing, z * spacing);

				if (start.x() >= from.x() && start.x() <= to.x() && start.z() >= from.z() && start.z() <= to.z() && spread.applyAdditionalChunkRestrictions(start.x(), start.z(), context.seed())) {
					starts.add(start);
				}
			}
		}

		return starts.stream();
	}
}
