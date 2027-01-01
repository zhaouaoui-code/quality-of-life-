package qualityoflife.test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import org.jspecify.annotations.Nullable;

import qualityoflife.building.BuildingSearch;
import qualityoflife.coffee.Cafe;
import qualityoflife.coffee.CafePiece;

/** The search of "/teleport cafe". To look for a place in a savanna takes the game long, and the whole server waits for it. */
public class CafeCommandTest {
	static BuildingSearch search(Structures.World world, Function<ChunkPos, @Nullable StructureStart> saved) {
		return new BuildingSearch(Cafe.BUILDING.key(), world.level().registryAccess(), world.generator(),
				ChunkGeneratorStructureState.createForFlat(world.random(), world.seed(), ChunkPos.ZERO, world.generator().getBiomeSource(), Stream.of(CafeTest.cafes(world.level()))),
				world.level().getStructureTemplateManager(), Structures.OVERWORLD_HEIGHT, new WorldBorder(), saved);
	}

	private static double distance(BlockPos pos) {
		return Math.hypot(pos.getX(), pos.getZ());
	}

	/** In a world that is much older than the cafés, they are only found beyond the land that somebody has seen. */
	@GameTest(maxTicks = 400)
	public void looksBeyondOldLand(GameTestHelper helper) {
		for (long seed : new long[] {1L, 20250731L, -77L}) {
			for (int old : new int[] {3000, 8000}) {
				AtomicInteger asked = new AtomicInteger();
				BuildingSearch search = search(Structures.World.overworld(helper.getLevel(), seed), chunk -> {
					asked.incrementAndGet();
					return distance(chunk.getMiddleBlockPosition(0)) < old ? StructureStart.INVALID_START : null;
				});
				long time = System.nanoTime();
				BuildingSearch.Result result = search.find(BlockPos.ZERO, start -> true);
				long duration = (System.nanoTime() - time) / 1000000;
				helper.assertTrue(result.start() != null, "No café beyond " + old + " blocks of old land with the seed " + seed + ", it ends after " + result.radius());
				double distance = distance(CafeTest.piece(result.start()).middle());
				System.out.println("Café: with the seed " + seed + " and " + old + " blocks of old land the nearest one is " + (int) distance + " blocks away, found in " + duration + " ms after asking "
						+ asked + " chunks");
				helper.assertTrue(distance > old - 50 && distance < old + 3000, "A café " + distance + " blocks away beyond " + old + " blocks of old land with the seed " + seed);
				helper.assertTrue(duration < 1900, "The search took " + duration + " ms");
			}
		}

		long time = System.nanoTime();
		BuildingSearch.Result result = search(Structures.World.overworld(helper.getLevel(), 9L), chunk -> StructureStart.INVALID_START).find(BlockPos.ZERO, start -> true);
		System.out.println("Café: where all land is old it ends after " + result.radius() + " blocks and " + (System.nanoTime() - time) / 1000000 + " ms");
		helper.assertTrue(result.start() == null && result.radius() > 15000, "It ends after " + result.radius() + " blocks with " + result.start());
		helper.succeed();
	}

	/** One chunk was built with a café, one without, and one was never there. */
	@GameTest(maxTicks = 100)
	public void savedChunksKnowTheirCafes(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Structure structure = CafeTest.cafe(level).value();
		ChunkPos with = new ChunkPos(3300, 3300);
		ChunkPos without = new ChunkPos(3310, 3300);
		ChunkPos unknown = new ChunkPos(3320, 3300);
		CafePiece cafe = new CafePiece(level.getStructureTemplateManager(), with.getMiddleBlockPosition(70).offset(16, 0, -32), Rotation.CLOCKWISE_90);
		level.getChunk(with.x(), with.z()).setStartForStructure(structure, new StructureStart(structure, with, 0, new PiecesContainer(List.of(cafe))));

		for (ChunkPos chunk : List.of(with, without)) {
			ChunkAccess built = level.getChunk(chunk.x(), chunk.z());
			level.getChunkSource().chunkMap.write(chunk, SerializableChunkData.copyOf(level, built).write()).join();
		}

		StructureStart saved = BuildingSearch.findSaved(level, Cafe.BUILDING.key(), with);
		helper.assertTrue(saved != null && saved.isValid() && saved.getStructure() == structure && saved.getChunkPos().equals(with), "The café is not in the saved chunk: " + saved);
		helper.assertTrue(CafeTest.piece(saved).middle().equals(cafe.middle()) && CafeTest.piece(saved).getRotation() == cafe.getRotation(), "It is at " + CafeTest.piece(saved).middle());
		StructureStart none = BuildingSearch.findSaved(level, Cafe.BUILDING.key(), without);
		helper.assertTrue(none != null && !none.isValid(), "A chunk without a café says " + none);
		StructureStart nothing = BuildingSearch.findSaved(level, Cafe.BUILDING.key(), unknown);
		helper.assertTrue(nothing == null, "A chunk that is not there says " + nothing);
		level.getChunk(with.x(), with.z()).setStartForStructure(structure, StructureStart.INVALID_START);
		helper.succeed();
	}
}
