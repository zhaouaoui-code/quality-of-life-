package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.FerriteCavePiece;

/** Where ferrite caves are, how many there are, and that they are the same in whatever order the land is made. */
public class FerriteCaveTest {
	private static final int RADIUS = 320;

	/** The groves of a world, each with its chunks. */
	private static List<Set<ChunkPos>> groves(Structures.World world) {
		Set<ChunkPos> left = ConcurrentHashMap.newKeySet();
		IntStream.range(-RADIUS, RADIUS).parallel().forEach(x -> {
			BiomeResolver biomes = world.generator().getBiomeSource().createResolver(world.random().createClimateSampler(SamplerContext.EMPTY_UNCACHED));

			for (int z = -RADIUS; z < RADIUS; z++) {
				ChunkPos chunk = new ChunkPos(x, z);

				if (biomes.getNoiseBiome(QuartPos.fromBlock(chunk.getMiddleBlockX()), QuartPos.fromBlock(world.height().getMaxY()), QuartPos.fromBlock(chunk.getMiddleBlockZ())).is(Biomes.CHERRY_GROVE)) {
					left.add(chunk);
				}
			}
		});
		List<Set<ChunkPos>> groves = new ArrayList<>();

		for (ChunkPos first : List.copyOf(left)) {
			if (!left.remove(first)) {
				continue;
			}

			Set<ChunkPos> grove = new HashSet<>(Set.of(first));
			ArrayDeque<ChunkPos> waiting = new ArrayDeque<>(grove);

			while (!waiting.isEmpty()) {
				ChunkPos.rangeClosed(waiting.poll(), 1).filter(left::remove).toList().forEach(chunk -> {
					grove.add(chunk);
					waiting.add(chunk);
				});
			}

			groves.add(grove);
		}

		return groves;
	}

	/** In a dozen worlds with a few hundred groves. */
	@GameTest(maxTicks = 400)
	public void aboutEverySecondGroveHasOne(GameTestHelper helper) {
		long[] seeds = {1L, 7L, 42L, 2024L, -99L, 123456789L, -5550123L, 808L, 31337L, 65536L, -2L, 987654321012L};
		Map<String, Integer> sums = new TreeMap<>();
		double[] nearest = {Double.MAX_VALUE};
		long[] time = new long[2];

		for (int i = 0; i < seeds.length; i++) {
			long seed = seeds[i];
			helper.runAfterDelay(1 + i * 5, () -> {
				Structures.World world = Structures.World.overworld(helper.getLevel(), seed);
				List<Set<ChunkPos>> groves = groves(world);
				long start = System.nanoTime();
				List<FerriteCavePiece> caves = Caves.in(world, 0, 0, RADIUS).stream().map(FerriteCavePiece::of).toList();
				time[0] += System.nanoTime() - start;

				for (Set<ChunkPos> grove : groves) {
					long here = caves.stream().filter(cave -> grove.contains(Caves.chunk(cave))).count();
					String kind = grove.size() < 4 ? "tiny" : grove.size() < 20 ? "small" : grove.size() < 60 ? "middle" : "large";
					sums.merge("groves " + kind, 1, Integer::sum);
					sums.merge("groves " + kind + " with a cave", here > 0 ? 1 : 0, Integer::sum);
					sums.merge("groves", 1, Integer::sum);
					sums.merge("groves with a cave", here > 0 ? 1 : 0, Integer::sum);
				}

				for (FerriteCavePiece cave : caves) {
					sums.merge("caves", 1, Integer::sum);
					sums.merge("caves " + Caves.size(cave), 1, Integer::sum);
					sums.merge("caves " + cave.look(), 1, Integer::sum);
					helper.assertTrue(groves.stream().anyMatch(grove -> grove.contains(Caves.chunk(cave))) || ChunkPos.rangeClosed(Caves.chunk(cave), 1).anyMatch(chunk -> groves.stream().anyMatch(grove -> grove.contains(chunk))),
							"The cave at " + cave.show() + " in " + seed + " is not below cherries");

					for (FerriteCavePiece other : caves) {
						if (other != cave) {
							nearest[0] = Math.min(nearest[0], Math.sqrt(cave.cave().getCenter().atY(0).distSqr(other.cave().getCenter().atY(0))));
						}
					}
				}
			});
		}

		helper.runAfterDelay(3 + seeds.length * 5, () -> {
			System.out.println("PLAYTHROUGH measured: ferrite caves in " + seeds.length + " worlds: " + sums + ", the nearest two are " + Math.round(nearest[0]) + " blocks apart, a cave takes " + time[0] / 1000000 / sums.get("caves") + " ms");
			double share = (double) sums.get("groves with a cave") / sums.get("groves");
			helper.assertTrue(sums.get("groves") > 200 && share > 0.35 && share < 0.65, "Of " + sums.get("groves") + " groves " + sums.get("groves with a cave") + " have a cave");
			helper.assertTrue(nearest[0] > 120.0, "Two are only " + nearest[0] + " blocks apart");
			helper.assertTrue(Math.abs((double) sums.get("caves OPENING") / sums.get("caves") - 0.25) < 0.12 && Math.abs((double) sums.get("caves SPIKE") / sums.get("caves") - 0.37) < 0.13, "They look like " + sums);
			helper.succeed();
		});
	}

	/** Whoever asks first and whatever the game has forgotten meanwhile, the answer is the same. And it survives being saved. */
	@GameTest
	public void alwaysTheSame(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Structures.World world = Structures.World.overworld(level, 42L);
		Holder<Structure> cave = Structures.get(level, "ferrite_cave");
		List<StructureStart> starts = Caves.in(world, 0, 0, 200);
		helper.assertTrue(starts.size() > 3, "There are only " + starts.size());

		for (StructureStart start : starts.reversed()) {
			StructureStart again = world.forgetful().ask(cave, start.getChunkPos(), cave.value().biomes()::contains);
			StructurePieceSerializationContext context = StructurePieceSerializationContext.fromLevel(level);
			CompoundTag saved = start.createTag(context, start.getChunkPos());
			helper.assertTrue(again.isValid() && saved.equals(again.createTag(context, start.getChunkPos())), "At " + start.getChunkPos() + " it is another one");
			StructureStart loaded = StructureStart.loadStaticStart(context, saved, 42L);
			helper.assertTrue(loaded != null && loaded.createTag(context, start.getChunkPos()).equals(saved), "At " + start.getChunkPos() + " it is another one after it was saved");
		}

		helper.succeed();
	}

	/** In a block of stone far above the other tests, twice, with the chunks in another order. */
	@GameTest(maxTicks = 400)
	public void inAnyOrder(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Structures.World world = Structures.World.overworld(level, 42L);
		StructureStart start = Caves.in(world, 0, 0, RADIUS).stream().min(Comparator.comparingInt(one -> one.getBoundingBox().getXSpan() * one.getBoundingBox().getZSpan())).orElseThrow();
		FerriteCavePiece cave = FerriteCavePiece.of(start);
		BoundingBox box = cave.cave().inflatedBy(11);
		int bottom = Math.max(level.getMinY() + 1, box.minY());
		int ground = cave.show().getY();
		ChunkPos.rangeClosed(start.getChunkPos(), 9).forEach(chunk -> level.getChunk(chunk.x(), chunk.z()));
		Map<BlockPos, BlockState> first = new HashMap<>();
		int[] differences = {0};

		for (int turn = 0; turn < 2; turn++) {
			int seed = turn + 5;
			helper.runAfterDelay(2 + turn * 20, () -> {
				fill(level, box, bottom, ground);
				long time = System.nanoTime();
				Structures.place(level, start, seed);
				time = System.nanoTime() - time;

				for (BlockPos pos : BlockPos.betweenClosed(box.minX(), bottom, box.minZ(), box.maxX(), ground + 6, box.maxZ())) {
					BlockState state = level.getBlockState(pos);

					if (seed == 5) {
						first.put(pos.immutable(), state);
					} else if (first.get(pos) != state) {
						differences[0]++;
					}
				}

				System.out.println("PLAYTHROUGH measured: " + Caves.size(cave) + " cave built in " + time / 1000000 + " ms, over " + (box.getXSpan() / 16 + 1) * (box.getZSpan() / 16 + 1) + " chunks");
			});
		}

		helper.runAfterDelay(50, () -> {
			BlockPos.betweenClosed(box.minX(), bottom, box.minZ(), box.maxX(), ground + 6, box.maxZ()).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
			helper.assertTrue(differences[0] == 0 && first.values().stream().anyMatch(state -> state.is(Ferrite.FERRITE)), differences[0] + " blocks are different");
			helper.succeed();
		});
	}

	private static void fill(ServerLevel level, BoundingBox box, int bottom, int ground) {
		for (BlockPos pos : BlockPos.betweenClosed(box.minX(), bottom, box.minZ(), box.maxX(), ground + 6, box.maxZ())) {
			Block block = pos.getY() < ground - 4 ? Blocks.STONE : pos.getY() < ground - 1 ? Blocks.DIRT : pos.getY() == ground - 1 ? Blocks.GRASS_BLOCK : Blocks.AIR;
			level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	@GameTest
	public void theCommand(GameTestHelper helper) {
		CommandDispatcher<CommandSourceStack> commands = helper.getLevel().getServer().getCommands().getDispatcher();
		CommandSourceStack operator = helper.getLevel().getServer().createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER);

		for (String command : List.of("teleport ferrite_cave", "tp ferrite_cave", "locate structure quality_of_life:ferrite_cave", "teleport mushroom_hut")) {
			helper.assertTrue(!commands.parse(command, operator).getReader().canRead(), "/" + command + " is no command");
			helper.assertTrue(commands.parse(command, operator.withPermission(LevelBasedPermissionSet.ALL)).getReader().canRead(), "Everybody can use /" + command);
		}

		helper.assertTrue(helper.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE).get(Ferrite.CAVE).isPresent(), "The structure is missing");
		helper.succeed();
	}
}
