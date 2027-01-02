package qualityoflife.colory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/** TEMPORARY: what the old search says about the places of the new one. */
public final class ColoryTimes {
	private final ServerLevel level;

	public ColoryTimes(ServerLevel level) {
		this.level = level;
	}

	private Structure.GenerationContext context(NoiseBasedChunkGenerator generator, RandomState random, long seed, ChunkPos chunk) {
		return new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(), random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random,
				level.getStructureTemplateManager(), seed, chunk, level, level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Colory.KEY).value().biomes()::contains);
	}

	public void judge(NoiseBasedChunkGenerator generator, long seed, int places, String name) {
		RandomState random = RandomState.create(level.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
		ChunkGeneratorStructureState state = generator.createState(level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET), random, seed);
		ColoryCheck.load(random, state);
		RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement) state.getPlacementsForStructure(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Colory.KEY)).getFirst();
		ColoryStructure colory = (ColoryStructure) level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Colory.KEY).value();
		Map<String, Integer> counts = new ConcurrentHashMap<>();
		IntStream.range(0, places).parallel().forEach(i -> {
			ChunkPos chunk = placement.getPotentialStructureChunk(seed, (i % 20 - 10) * placement.spacing(), (i / 20 - 5) * placement.spacing());
			ColoryPiece piece = colory.findValidGenerationPoint(context(generator, random, seed, chunk)).map(stub -> (ColoryPiece) stub.getPiecesBuilder().build().pieces().getFirst()).orElse(null);

			if (piece == null) {
				counts.merge("none", 1, Integer::sum);
				return;
			}

			BlockPos middle = piece.middle();
			int turn = IntStream.range(0, ColorySites.TURNS).filter(one -> Math.hypot(piece.way().x - ColorySites.wayX(one), piece.way().z - ColorySites.wayZ(one)) < 0.01).findFirst().orElseThrow();
			OldColorySites.Site site = new OldColorySites.Site(middle.getX(), middle.getY(), middle.getZ(), turn, 0.0);
			OldLandAhead land = new OldLandAhead(context(generator, random, seed, chunk), generator);
			ColoryLand exact = land.exactly(OldColoryStructure.surroundings(new BoundingBox(new BlockPos(site.x(), site.y(), site.z())).inflatedBy(2)));
			double score = new OldColorySites(exact, 0).measure(site).score();
			String result = score <= 0.0 ? "WRONG wall" : !OldColorySites.isDry(exact, site) ? "WRONG wet" : !OldColoryStructure.isGood(land, site) ? "WRONG place" : "good";
			counts.merge(result, 1, Integer::sum);

			if (!result.equals("good")) {
				System.out.println("PLAYTHROUGH measured: " + result + " in " + name + " " + seed + " from chunk " + chunk + " " + OldColoryStructure.describe(land, site));
			}
		});
		System.out.println("PLAYTHROUGH measured: " + name + " " + seed + ": " + counts);
	}
}
