package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.building.BuildingSearch;
import qualityoflife.corn.Corn;
import qualityoflife.corn.CornMazePiece;
import qualityoflife.corn.CornStalksBlock;
import qualityoflife.corn.MazePlan;

/** The corn maze: its walls, its blocks, and where it stands. */
public class CornMazeTest {
	private static final int SIZE = MazePlan.SIZE;
	/** In how many chunks around a maze the tests ask for everything else. Villages reach 6 chunks far, and their mazes 9. */
	private static final int AROUND = 11;
	/** How far away other villages and their mazes are at least, so that the land around two of them doesn't meet. */
	private static final int FAR = 10;

	// The plan

	/** How many blocks each open column is away from the way in, without those that are closed by something. */
	private static Map<MazePlan.Column, Integer> reach(MazePlan plan, Set<MazePlan.Column> closed) {
		MazePlan.Column start = new MazePlan.Column(plan.entrance(), SIZE - 1);
		Map<MazePlan.Column, Integer> steps = new HashMap<>(Map.of(start, 0));
		ArrayDeque<MazePlan.Column> waiting = new ArrayDeque<>(List.of(start));

		while (!waiting.isEmpty()) {
			MazePlan.Column column = waiting.poll();

			for (Direction side : Direction.Plane.HORIZONTAL) {
				MazePlan.Column next = new MazePlan.Column(column.x() + side.getStepX(), column.z() + side.getStepZ());

				if (Mazes.isInside(next.x(), next.z()) && !plan.isWall(next.x(), next.z()) && !closed.contains(next) && !steps.containsKey(next)) {
					steps.put(next, steps.get(column) + 1);
					waiting.add(next);
				}
			}
		}

		return steps;
	}

	private static String draw(MazePlan plan) {
		StringBuilder picture = new StringBuilder();

		for (int z = 0; z < SIZE; z++) {
			for (int x = 0; x < SIZE; x++) {
				MazePlan.Column column = new MazePlan.Column(x, z);
				picture.append(plan.isWall(x, z) ? '#' : plan.lanterns().contains(column) ? 'o' : plan.corners().contains(column) ? 'h' : ' ');
			}

			picture.append('\n');
		}

		return picture.toString();
	}

	@GameTest
	public void everyPlanIsARealMaze(GameTestHelper helper) {
		Set<String> pictures = new HashSet<>();
		List<Integer> ways = new ArrayList<>();
		List<Integer> blocks = new ArrayList<>();
		List<Integer> walls = new ArrayList<>();
		Map<Integer, Integer> lanterns = new TreeMap<>();
		int plans = 3000;

		for (long seed = 0; seed < plans; seed++) {
			MazePlan plan = MazePlan.of(seed * 1000003L - 17L);
			String picture = draw(plan);
			pictures.add(picture);
			Set<MazePlan.Column> closed = new HashSet<>(plan.lanterns());
			closed.addAll(plan.corners());
			closed.add(new MazePlan.Column(Mazes.HALF, Mazes.HALF));
			Map<MazePlan.Column, Integer> steps = reach(plan, closed);
			int open = 0;

			for (int x = 0; x < SIZE; x++) {
				for (int z = 0; z < SIZE; z++) {
					boolean isEdge = Math.min(x, z) == 0 || Math.max(x, z) == SIZE - 1;
					helper.assertTrue(plan.isWall(x, z) || !isEdge || z == SIZE - 1 && plan.isEntrance(x), "There is another way in at " + x + ", " + z + ":\n" + picture);
					helper.assertTrue(!plan.isWall(x, z) || Math.max(Math.abs(x - Mazes.HALF), Math.abs(z - Mazes.HALF)) > 2, "The room is too small:\n" + picture);
					helper.assertTrue(!plan.isWall(x, z) || isEdge || isThin(plan, x, z), "The wall is thick at " + x + ", " + z + ":\n" + picture);
					open += plan.isWall(x, z) ? 0 : 1;
				}
			}

			helper.assertTrue(steps.size() == open - closed.size(), "One reaches " + steps.size() + " of " + open + " columns:\n" + picture);
			helper.assertTrue(plan.way() >= MazePlan.MIN_WAY && plan.lanterns().size() >= 2 && plan.lanterns().size() <= 3 && plan.corners().size() == 3, "It has a way of " + plan.way() + ":\n" + picture);
			ways.add(plan.way());
			blocks.add(IntStream.rangeClosed(-2, 2).boxed().flatMap(x -> IntStream.rangeClosed(-2, 2).mapToObj(z -> new MazePlan.Column(Mazes.HALF + x, Mazes.HALF + z))).filter(steps::containsKey).mapToInt(steps::get).min().orElseThrow());
			walls.add(SIZE * SIZE - open);
			lanterns.merge(plan.lanterns().size(), 1, Integer::sum);
		}

		System.out.println("CORN mazes: " + pictures.size() + " of " + plans + " are different, the way to the middle goes through " + spread(ways) + " cells and " + spread(blocks) + " blocks, there are " + spread(walls)
				+ " columns of corn, lanterns " + lanterns + "\n" + draw(MazePlan.of(1L)) + "\n" + draw(MazePlan.of(2L)));
		helper.assertTrue(pictures.size() == plans, "Only " + pictures.size() + " are different");
		helper.assertTrue(draw(MazePlan.of(77L)).equals(draw(MazePlan.of(77L))), "The same number gives another maze");
		helper.succeed();
	}

	/** Each column of a wall has a path on two sides at least, which face each other or meet at a corner. */
	private static boolean isThin(MazePlan plan, int x, int z) {
		return !(plan.isWall(x + 1, z) && plan.isWall(x, z + 1) && plan.isWall(x + 1, z + 1)) && !(plan.isWall(x - 1, z) && plan.isWall(x, z - 1) && plan.isWall(x - 1, z - 1));
	}

	private static String spread(List<? extends Number> numbers) {
		double[] sorted = numbers.stream().mapToDouble(Number::doubleValue).sorted().toArray();
		return sorted.length == 0 ? "no" : "%.1f to %.1f (%.1f in the middle)".formatted(sorted[0], sorted[sorted.length - 1], sorted[sorted.length / 2]);
	}

	// The blocks

	private static CornMazePiece build(ServerLevel level, BlockPos middle, Direction entrance, long seed, byte[] heights, List<BoundingBox> houses) {
		CornMazePiece maze = new CornMazePiece(middle, entrance, seed, heights, houses);
		Structure structure = Mazes.structure(level).value();
		StructureStart start = new StructureStart(structure, ChunkPos.containing(middle), 0, new PiecesContainer(List.of(maze)));
		Structures.place(level, start, (int) seed);
		// The chunks know about it, as in new land.
		level.structureManager().setStartForStructure(structure, start, level.getChunk(middle));
		BoundingBox box = maze.getBoundingBox();
		ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4))
				.forEach(chunk -> level.structureManager().addReferenceForStructure(structure, start.getChunkPos().pack(), level.getChunk(chunk.x(), chunk.z())));
		return maze;
	}

	private static void growOak(ServerLevel level, BlockPos foot) {
		BlockPos.betweenClosed(foot.offset(-2, 3, -2), foot.offset(2, 5, 2)).forEach(pos -> level.setBlock(pos, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
		BlockPos.betweenClosed(foot, foot.above(4)).forEach(pos -> level.setBlock(pos, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
	}

	/** In four directions, on land that rises and falls, with trees, water and holes in the way. */
	@GameTest(maxTicks = 100)
	public void isBuiltInEveryDirection(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();

		for (Direction entrance : Direction.Plane.HORIZONTAL) {
			BlockPos ground = Structures.surface(level, 52000 + 128 * entrance.ordinal(), 52005);
			byte[] heights = new byte[SIZE * SIZE];

			for (int x = 0; x < SIZE; x++) {
				for (int z = 0; z < SIZE; z++) {
					heights[x + z * SIZE] = (byte) ((x - Mazes.HALF) / 6);
				}
			}

			growOak(level, ground.offset(-3, 1, 4));
			growOak(level, ground.offset(14, 1, -3));
			growOak(level, ground.offset(-24, 1, 2));
			BlockPos.betweenClosed(ground.offset(6, 1, 6), ground.offset(8, 1, 8)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState()));
			BlockPos.betweenClosed(ground.offset(-8, 1, -8), ground.offset(-6, 6, -6)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
			BlockPos.betweenClosed(ground.offset(2, -2, -9), ground.offset(4, 0, -7)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
			// A pond beside it.
			BoundingBox strip = BoundingBox.fromCorners(ground.offset(-17, -3, -17), ground.offset(17, 6, 17));
			BlockPos.betweenClosed(ground.offset(14, -1, 4), ground.offset(16, 0, 6)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState()));
			// A wall of logs, as some houses have.
			BoundingBox house = BoundingBox.fromCorners(ground.offset(-16, 1, 10), ground.offset(-16, 4, 12));
			BlockPos.betweenClosedStream(house).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.SPRUCE_LOG.defaultBlockState()));
			CornMazePiece maze = build(level, ground, entrance, 40L + entrance.ordinal(), heights, List.of(house));
			String where = " with the way in in the " + entrance;
			List<String> problems = Mazes.inspect(level, maze);
			helper.assertTrue(problems.isEmpty(), problems.size() + " problems" + where + ": " + problems.stream().limit(8).toList());
			helper.assertTrue(maze.entranceSide() == entrance, "It is in the " + maze.entranceSide() + where);
			BlockPos gate = maze.at(maze.plan().entrance(), SIZE - 1);
			helper.assertTrue(gate.subtract(ground).get(entrance.getAxis()) * entrance.getAxisDirection().getStep() == Mazes.HALF, "The way in is at " + gate.subtract(ground) + where);
			helper.assertTrue(level.getBlockState(ground.offset(-24, 1, 2)).is(Blocks.OAK_LOG) && !level.getBlockState(ground.offset(14, 1, -3)).is(Blocks.OAK_LOG), "The wrong trees are gone" + where);
			helper.assertTrue(BlockPos.betweenClosedStream(house).allMatch(pos -> level.getBlockState(pos).is(Blocks.SPRUCE_LOG)), "A house was felled" + where);
			helper.assertTrue(BlockPos.betweenClosedStream(strip).allMatch(pos -> level.getFluidState(pos).isEmpty()), "There is still water" + where);
			Map<Integer, Integer> steps = Mazes.steps(level, maze, 1, 5);
			helper.assertTrue(Collections.max(steps.keySet()) <= 1, "Around it there are steps of " + steps + where);

			for (int far = 0; far < 5; far++) {
				for (int side = 0; side < 2; side++) {
					BlockPos path = maze.at(maze.plan().entrance() + side, SIZE + far);
					path = path.atY(Structures.ground(level, path));
					helper.assertTrue(level.getBlockState(path).is(Blocks.COARSE_DIRT) && level.getBlockState(path.above()).isAir() && level.getBlockState(path.above(2)).isAir(), "There is no path" + where + " after " + far + " blocks");
				}
			}

			BlockPos lantern = maze.at(maze.plan().entrance() - 2, SIZE);
			lantern = lantern.atY(Structures.ground(level, lantern));
			helper.assertTrue(level.getBlockState(lantern).getValueOrElse(CarvedPumpkinBlock.FACING, null) == entrance, "On the hay there is " + level.getBlockState(lantern) + where);
			assertBarrel(helper, level, maze);
		}

		helper.succeed();
	}

	/** In an orchard, and with its chunks in any order: each tree is there or gone, and nothing of it hangs in the air. */
	@GameTest(maxTicks = 100)
	public void treesGoAsAWhole(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int gone = 0;
		int trees = 0;

		for (int seed = 0; seed < 6; seed++) {
			BlockPos ground = Structures.surface(level, 52000 + 100 * seed + 5 * seed, 53005 + 3 * seed);
			List<BlockPos> feet = new ArrayList<>();

			for (int x = -35; x <= 35; x += 7) {
				for (int z = -35; z <= 35; z += 7) {
					feet.add(ground.offset(x, 1, z));
				}
			}

			feet.forEach(foot -> growOak(level, foot));
			CornMazePiece maze = build(level, ground, Direction.SOUTH, seed, new byte[SIZE * SIZE], List.of());
			List<String> problems = new ArrayList<>(Mazes.inspect(level, maze));
			problems.addAll(Structures.remains(level, ground.offset(-40, -2, -40), ground.offset(40, 12, 40), Mazes.corn(maze)));

			for (BlockPos foot : feet) {
				long left = BlockPos.betweenClosedStream(foot.offset(-2, 0, -2), foot.offset(2, 5, 2)).filter(pos -> level.getBlockState(pos).is(BlockTags.LOGS) || level.getBlockState(pos).is(BlockTags.LEAVES)).count();
				trees++;
				gone += left == 0 ? 1 : 0;

				if (left != 0 && left != 78) {
					problems.add(left + " blocks are left of the tree at " + foot.subtract(ground).toShortString());
				}
			}

			helper.assertTrue(problems.isEmpty(), "With the order " + seed + " there are " + problems.size() + " problems: " + problems.stream().limit(8).toList());
		}

		System.out.println("CORN " + gone + " of " + trees + " trees made room for a maze");
		helper.succeed();
	}

	private static BlockPos barrel(ServerLevel level, CornMazePiece maze) {
		return maze.plan().corners().stream().map(corner -> maze.at(corner.x(), corner.z()).above(2)).filter(pos -> level.getBlockState(pos).is(Blocks.BARREL)).findFirst().orElseThrow();
	}

	private static Map<Item, Integer> count(Container container) {
		Map<Item, Integer> counts = new HashMap<>();
		container.forEach(stack -> counts.merge(stack.getItem(), stack.getCount(), Integer::sum));
		counts.remove(Items.AIR);
		return counts;
	}

	private static void assertBarrel(GameTestHelper helper, ServerLevel level, CornMazePiece maze) {
		BarrelBlockEntity barrel = (BarrelBlockEntity) level.getBlockEntity(barrel(level, maze));
		helper.assertTrue(barrel.getLootTable() != null, "The barrel has no loot");
		barrel.unpackLootTable(null);
		Map<Item, Integer> loot = count(barrel);
		helper.assertTrue(loot.getOrDefault(Corn.CORN, 0) >= 3 && loot.getOrDefault(Corn.CORN, 0) <= 6 && loot.getOrDefault(Corn.BAG, 0) >= 1 && loot.getOrDefault(Corn.BAG, 0) <= 3
				&& loot.getOrDefault(Corn.BUTTER, 0) >= 1 && loot.getOrDefault(Corn.BUTTER, 0) <= 3 && loot.containsKey(Items.WHEAT_SEEDS), "The barrel has " + loot);
	}

	/** The chunks around it may come much later, and until then somebody may have taken something. */
	@GameTest(maxTicks = 100)
	public void isSavedAndFinishedLater(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos ground = Structures.surface(level, 52600, 52005);
		byte[] heights = new byte[SIZE * SIZE];
		Arrays.fill(heights, 0, SIZE * 5, (byte) 1);
		CornMazePiece maze = build(level, ground, Direction.WEST, 99L, heights, List.of(new BoundingBox(1, 2, 3, 4, 5, 6)));
		StructureStart start = new StructureStart(Mazes.structure(level).value(), ChunkPos.containing(ground), 0, new PiecesContainer(List.of(maze)));
		CompoundTag tag = start.createTag(StructurePieceSerializationContext.fromLevel(level), ChunkPos.containing(ground));
		StructureStart loaded = StructureStart.loadStaticStart(StructurePieceSerializationContext.fromLevel(level), tag, level.getSeed());
		helper.assertTrue(loaded != null && loaded.isValid(), "It doesn't load: " + tag);
		CornMazePiece other = CornMazePiece.of(loaded);
		helper.assertTrue(draw(other.plan()).equals(draw(maze.plan())) && other.middle().equals(maze.middle()) && other.entranceSide() == maze.entranceSide() && other.getBoundingBox().equals(maze.getBoundingBox()), "It is another one after loading");

		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				helper.assertTrue(other.at(x, z).equals(maze.at(x, z)), "The ground is at " + other.at(x, z) + " and not " + maze.at(x, z));
			}
		}

		BarrelBlockEntity barrel = (BarrelBlockEntity) level.getBlockEntity(barrel(level, maze));
		barrel.unpackLootTable(null);
		Map<Item, Integer> loot = count(barrel);
		Structures.place(level, loaded, 3);
		helper.assertTrue(level.getBlockEntity(barrel(level, maze)) == barrel && count(barrel).equals(loot), "The barrel is another one");
		List<String> problems = Mazes.inspect(level, maze);
		helper.assertTrue(problems.isEmpty(), "After building it twice: " + problems.stream().limit(8).toList());
		int ears = 0;
		int middles = 0;

		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				BlockState state = level.getBlockState(maze.at(x, z).above(2));
				middles += state.is(Corn.STALKS) ? 1 : 0;
				ears += state.getValueOrElse(CornStalksBlock.EARS, false) ? 1 : 0;
			}
		}

		System.out.println("CORN a maze has " + middles + " columns of corn and " + ears + " ears");
		helper.assertTrue(ears > middles / 12 && ears < middles / 3, ears + " ears on " + middles + " columns");
		helper.succeed();
	}

	/** Fishermen work at barrels. One who has to go into the maze for that is lost. Where the room has steps, they get higher up. */
	@GameTest(maxTicks = 700, environment = QualityOfLifeTests.DAY)
	public void villagersDoNotWorkInIt(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Map<Villager, String> villagers = new LinkedHashMap<>();
		List<ChunkPos> chunks = new ArrayList<>();
		List<CornMazePiece> mazes = new ArrayList<>();

		for (Direction uphill : new Direction[] {null, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
			BlockPos ground = Structures.surface(level, 52800 - (uphill == null ? 0 : 200 * (uphill.get2DDataValue() + 1)), 51600);
			byte[] heights = new byte[SIZE * SIZE];

			for (int i = 0; i < heights.length && uphill != null; i++) {
				int along = (i % SIZE - Mazes.HALF) * uphill.getStepX() + (i / SIZE - Mazes.HALF) * uphill.getStepZ();
				heights[i] = (byte) (along < -1 ? -1 : along < 2 ? 0 : 1);
			}

			CornMazePiece maze = build(level, ground, Direction.SOUTH, 5L, heights, List.of());
			mazes.add(maze);
			ChunkPos.rangeClosed(ChunkPos.containing(ground), 3).forEach(chunks::add);

			for (int[] place : new int[][] {{Mazes.HALF - 1, Mazes.HALF + 1}, {Mazes.HALF + 1, Mazes.HALF + 1}, {Mazes.HALF + 1, Mazes.HALF - 1}, {Mazes.HALF - 1, Mazes.HALF - 1}}) {
				villagers.put(put(level, EntityTypes.VILLAGER, maze.at(place[0], place[1]).above()), uphill == null ? "on level land" : "where the " + uphill + " is higher");
			}
		}

		BlockPos barrel = mazes.getLast().at(Mazes.HALF, SIZE + 6).above();
		// There the west is higher.
		BlockPos low = mazes.getLast().at(Mazes.HALF + 2, Mazes.HALF + 2);
		List<Villager> workers = new ArrayList<>(List.of(put(level, EntityTypes.VILLAGER, barrel.east(2))));
		chunks.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
		helper.startSequence().thenExecuteAfter(300, () -> {
			List<String> jobs = villagers.keySet().stream().filter(villager -> !villager.getVillagerData().profession().is(VillagerProfession.NONE)).map(villager -> villager.getVillagerData().profession().getRegisteredName() + " " + villagers.get(villager) + " at " + villager.blockPosition().toShortString()
					+ villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).map(place -> " beside " + place.pos().toShortString()).orElse("")).toList();
			villagers.keySet().forEach(Villager::discard);
			helper.assertTrue(jobs.isEmpty() && workers.getFirst().getVillagerData().profession().is(VillagerProfession.NONE), "They work as " + jobs);
			// The same with barrels where they can go: on the ground, and on a bale below a step.
			level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
			level.setBlockAndUpdate(low.above(), Blocks.HAY_BLOCK.defaultBlockState());
			level.setBlockAndUpdate(low.above(2), Blocks.BARREL.defaultBlockState());
			workers.add(put(level, EntityTypes.VILLAGER, mazes.getLast().at(Mazes.HALF + 1, Mazes.HALF + 1).above()));
		}).thenExecuteAfter(300, () -> {
			List<String> jobs = workers.stream().map(villager -> villager.getVillagerData().profession().getRegisteredName()).toList();
			boolean areFishermen = workers.stream().allMatch(villager -> villager.getVillagerData().profession().is(VillagerProfession.FISHERMAN));
			workers.forEach(Villager::discard);
			level.setBlockAndUpdate(barrel, Blocks.AIR.defaultBlockState());
			chunks.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false));
			helper.assertTrue(areFishermen, "At barrels outside and below a step they work as " + jobs + ", so this test is worth nothing");
		}).thenSucceed();
	}

	private static <T extends Mob> T put(ServerLevel level, EntityType<T> type, BlockPos feet) {
		T mob = type.create(level, EntitySpawnReason.COMMAND);
		mob.snapTo(Vec3.atBottomCenterOf(feet));
		mob.setPersistenceRequired();
		level.addFreshEntity(mob);
		return mob;
	}

	/**
	 * A whole village with a maze beside its outermost house, for a working day, a meeting and a night. Some of them are in the
	 * middle of the maze in the morning. It changes the time of day, so it runs alone.
	 */
	@GameTest(maxTicks = 12500, environment = "quality_of_life_test:corn_village")
	public void theVillageLivesBesideIt(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Structures.World world = new Structures.World(level, level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), 7L, level);
		StructureStart village = world.ask(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_PLAINS), new ChunkPos(3340, 3250), biome -> true);
		helper.assertTrue(village.isValid(), "There is no village");
		List<BoundingBox> houses = village.getPieces().stream().map(StructurePiece::getBoundingBox).toList();
		BoundingBox house = houses.stream().max(Comparator.comparingInt(BoundingBox::maxX)).orElseThrow();
		Structures.place(level, village, 1);
		BlockPos ground = Structures.surface(level, house.maxX() + Mazes.HALF + 7, house.getCenter().getZ());
		CornMazePiece maze = build(level, ground, Direction.WEST, 7L, new byte[SIZE * SIZE], houses);
		BoundingBox corn = Mazes.corn(maze);
		AABB area = AABB.of(village.getBoundingBox()).minmax(AABB.of(maze.getBoundingBox())).inflate(8.0);
		List<ChunkPos> chunks = ChunkPos.rangeClosed(ChunkPos.containing(BlockPos.containing(area.getMinPosition())), ChunkPos.containing(BlockPos.containing(area.getMaxPosition()))).toList();
		chunks.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
		Map<Mob, Integer> leaves = new LinkedHashMap<>();
		leaves.put(put(level, EntityTypes.VILLAGER, maze.at(Mazes.HALF + 1, Mazes.HALF + 1).above()), -1);
		leaves.put(put(level, EntityTypes.VILLAGER, maze.at(Mazes.HALF - 1, Mazes.HALF + 1).above()), -1);
		leaves.put(put(level, EntityTypes.VILLAGER, maze.at(Mazes.HALF + 1, Mazes.HALF - 1).above()), -1);
		leaves.put(put(level, EntityTypes.IRON_GOLEM, maze.at(Mazes.HALF, Mazes.HALF + 1).above()), -1);
		leaves.put(put(level, EntityTypes.CAT, maze.at(Mazes.HALF - 1, Mazes.HALF - 1).above()), -1);
		Map<Mob, Integer> inside = new HashMap<>();
		Map<Mob, Integer> longest = new HashMap<>();
		Map<Mob, Vec3> last = new HashMap<>();
		Map<String, Double> walked = new TreeMap<>();
		long before = level.getDefaultClockTime();
		CoffeeTest.setClock(helper, 2000L);
		helper.onEachTick(() -> {
			for (Mob mob : level.getEntitiesOfClass(Mob.class, area)) {
				Vec3 place = last.put(mob, mob.position());
				walked.merge(mob.getType().toShortString(), place == null ? 0.0 : place.distanceTo(mob.position()), Double::sum);

				if (!corn.isInside(mob.blockPosition())) {
					inside.remove(mob);
					leaves.replace(mob, -1, (int) helper.getTick());
				} else if (!leaves.containsKey(mob)) {
					longest.merge(mob, inside.merge(mob, 1, Integer::sum), Math::max);
				}
			}
		});
		helper.startSequence().thenExecuteAfter(4000, () -> CoffeeTest.setClock(helper, 9000L)).thenExecuteAfter(2500, () -> CoffeeTest.setClock(helper, 13000L)).thenExecuteAfter(5500, () -> {
			List<Mob> all = level.getEntitiesOfClass(Mob.class, area);
			List<String> lost = all.stream().filter(mob -> corn.isInside(mob.blockPosition())).map(mob -> mob.getType().toShortString() + " at " + mob.blockPosition().subtract(maze.middle()).toShortString()).toList();
			System.out.println("CORN a village of " + all.stream().collect(Collectors.groupingBy(mob -> mob.getType().toShortString(), TreeMap::new, Collectors.counting())) + " beside a maze walked " + walked + " blocks. So many ticks those who went into it stayed at most: "
					+ longest.entrySet().stream().map(entry -> entry.getKey().getType().toShortString() + " " + entry.getValue()).sorted().toList() + ". So many ticks those needed who were in the middle: "
					+ leaves.entrySet().stream().map(entry -> entry.getKey().getType().toShortString() + " " + entry.getValue()).toList() + ". At night there are " + lost + " in it, and " + all.stream().filter(Mob::isSleeping).count() + " sleep");
			all.forEach(Mob::discard);
			chunks.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false));
			CoffeeTest.setClock(helper, before);
			helper.assertTrue(lost.isEmpty(), "At night there are " + lost + " in the maze");
			helper.assertTrue(!leaves.containsValue(-1), "Not all of them left the maze: " + leaves.values());
		}).thenSucceed();
	}

	/** The arms of the scarecrow leave less room than a golem needs, so in many mazes it can't walk out of the middle. While somebody is there to see it, it waits. */
	@GameTest(maxTicks = 3300, environment = QualityOfLifeTests.DAY)
	public void golemsGetOutOfTheMiddle(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Map<IronGolem, CornMazePiece> golems = new LinkedHashMap<>();

		for (int i = 0; i < 12; i++) {
			BlockPos ground = Structures.surface(level, 61000 + 160 * i, 61005);
			CornMazePiece maze = build(level, ground, Direction.from2DDataValue(i), 8L + i, new byte[SIZE * SIZE], List.of());
			ChunkPos.rangeClosed(ChunkPos.containing(ground), 2).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
			golems.put(put(level, EntityTypes.IRON_GOLEM, maze.at(Mazes.HALF, Mazes.HALF + (i % 2 == 0 ? 1 : -1)).above()), maze);
		}

		List<IronGolem> all = List.copyOf(golems.keySet());
		List<CornMazePiece> mazes = List.copyOf(golems.values());
		// In this one it can't walk out.
		Map.Entry<IronGolem, CornMazePiece> watched = List.copyOf(golems.entrySet()).get(10);
		ServerPlayer player = AngryMushlingTest.player(helper, Vec3.ZERO);
		player.setGameMode(GameType.CREATIVE);
		player.snapTo(Vec3.atBottomCenterOf(watched.getValue().at(Mazes.HALF + 2, Mazes.HALF).above()));
		int[] last = {0};
		helper.onEachTick(() -> {
			if (golems.entrySet().removeIf(entry -> !Mazes.corn(entry.getValue()).isInside(entry.getKey().blockPosition()))) {
				last[0] = (int) helper.getTick();
			}

			if (helper.getTick() == 1000) {
				double way = watched.getKey().position().distanceTo(Vec3.atBottomCenterOf(watched.getValue().middle().above()));
				player.discard();
				helper.assertTrue(way < 4.5, "Somebody saw a golem that was brought on, now it is " + way + " blocks from the middle");
			}
		});
		helper.runAfterDelay(3200, () -> {
			System.out.println("CORN the last of 12 golems was out of its maze after " + last[0] + " ticks, and " + golems.size() + " are in there");
			List<String> left = golems.entrySet().stream().map(entry -> "seed " + (8 + mazes.indexOf(entry.getValue())) + " at " + entry.getKey().position().subtract(Vec3.atBottomCenterOf(entry.getValue().middle()))).toList();
			all.forEach(Mob::discard);
			mazes.forEach(maze -> ChunkPos.rangeClosed(ChunkPos.containing(maze.middle()), 2).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false)));
			helper.assertTrue(left.isEmpty(), "Golems don't get out: " + left);
			helper.succeed();
		});
	}

	/** They find the work that somebody has put there before they are led out, or they take the barrel, to which the lecterns are a step. */
	@GameTest(maxTicks = 1300, environment = QualityOfLifeTests.DAY)
	public void whoFindsWorkThereStays(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos ground = Structures.surface(level, 53000, 52005);
		CornMazePiece maze = build(level, ground, Direction.NORTH, 11L, new byte[SIZE * SIZE], List.of());
		BoundingBox corn = Mazes.corn(maze);
		ChunkPos.rangeClosed(ChunkPos.containing(ground), 3).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
		List<Villager> villagers = new ArrayList<>();

		for (int x : new int[] {Mazes.HALF - 1, Mazes.HALF + 1}) {
			for (int side : new int[] {-1, 1}) {
				level.setBlockAndUpdate(maze.at(x, Mazes.HALF + 2 * side).above(), Blocks.LECTERN.defaultBlockState());
				villagers.add(put(level, EntityTypes.VILLAGER, maze.at(x, Mazes.HALF + side).above()));
			}
		}

		helper.startSequence().thenExecuteAfter(1200, () -> {
			List<String> jobless = villagers.stream().filter(villager -> villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).filter(place -> corn.isInside(place.pos())).isEmpty())
					.map(villager -> villager.getVillagerData().profession().getRegisteredName() + " at " + villager.blockPosition().subtract(ground).toShortString()).toList();
			villagers.forEach(Mob::discard);
			ChunkPos.rangeClosed(ChunkPos.containing(ground), 3).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false));
			helper.assertTrue(jobless.isEmpty(), "At " + level.getDefaultClockTime() + " these found no work in the maze: " + jobless);
		}).thenSucceed();
	}

	/** Nitwits never work, so only a bed keeps them there. */
	@GameTest(maxTicks = 1300, environment = QualityOfLifeTests.DAY)
	public void whoFindsABedThereStays(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos ground = Structures.surface(level, 53200, 52005);
		CornMazePiece maze = build(level, ground, Direction.NORTH, 12L, new byte[SIZE * SIZE], List.of());
		ChunkPos.rangeClosed(ChunkPos.containing(ground), 3).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
		BlockPos foot = maze.at(Mazes.HALF + 1, Mazes.HALF + 1).above();
		BlockPos head = maze.at(Mazes.HALF + 1, Mazes.HALF + 2).above();
		BlockState bed = Blocks.BED.red().defaultBlockState().setValue(BedBlock.FACING, Direction.getNearest(head.subtract(foot), Direction.NORTH));
		level.setBlock(foot, bed, Block.UPDATE_CLIENTS);
		level.setBlock(head, bed.setValue(BedBlock.PART, BedPart.HEAD), Block.UPDATE_CLIENTS);
		Villager nitwit = put(level, EntityTypes.VILLAGER, maze.at(Mazes.HALF - 1, Mazes.HALF + 1).above());
		nitwit.setVillagerData(nitwit.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.NITWIT));
		helper.startSequence().thenExecuteAfter(1200, () -> {
			boolean hasBed = nitwit.getBrain().isMemoryValue(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), head));
			BlockPos place = nitwit.blockPosition().subtract(ground);
			nitwit.discard();
			ChunkPos.rangeClosed(ChunkPos.containing(ground), 3).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false));
			helper.assertTrue(hasBed, "They have no bed and are at " + place.toShortString());
		}).thenSucceed();
	}

	/** Three who do nothing by themselves, in the room in the middle. */
	private static List<Mob> putIdle(ServerLevel level, CornMazePiece maze) {
		List<Mob> mobs = List.of(put(level, EntityTypes.VILLAGER, maze.at(Mazes.HALF, Mazes.HALF + 1).above()), put(level, EntityTypes.IRON_GOLEM, maze.at(Mazes.HALF + 1, Mazes.HALF).above()),
				put(level, EntityTypes.CAT, maze.at(Mazes.HALF - 1, Mazes.HALF).above()));
		mobs.forEach(Mob::removeFreeWill);
		return mobs;
	}

	private static boolean isLed(Mob mob) {
		return mob.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET);
	}

	/** They are still led after somebody has taken all the ears. Where the corn is cut, it is a field like any other. */
	@GameTest(maxTicks = 500)
	public void nobodyIsLedOverAField(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Map<Boolean, List<Mob>> mobs = new LinkedHashMap<>();
		Set<Mob> led = new HashSet<>();
		List<ChunkPos> chunks = new ArrayList<>();

		for (boolean isCut : new boolean[] {false, true}) {
			BlockPos ground = Structures.surface(level, isCut ? 54200 : 54000, 52005);
			CornMazePiece maze = build(level, ground, Direction.SOUTH, 13L, new byte[SIZE * SIZE], List.of());

			for (int i = 0; i < SIZE * SIZE; i++) {
				// Each piece takes those above it with it.
				BlockPos pos = maze.at(i % SIZE, i / SIZE).above(isCut ? 1 : 2);

				if (level.getBlockState(pos).is(Corn.STALKS) && (isCut || level.getBlockState(pos).getValue(CornStalksBlock.EARS))) {
					level.destroyBlock(pos, false);
				}
			}

			ChunkPos.rangeClosed(ChunkPos.containing(ground), 3).forEach(chunks::add);
			mobs.put(isCut, putIdle(level, maze));
		}

		chunks.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
		// They want nothing of their own, so whoever gets a way has it from the guide. Animals of this land may push them about.
		helper.startSequence().thenExecuteFor(200, () -> mobs.values().stream().flatMap(List::stream).filter(mob -> isLed(mob) || mob.getNavigation().isInProgress()).forEach(led::add)).thenExecute(() -> {
			Map<Boolean, List<String>> names = new LinkedHashMap<>();
			mobs.forEach((isCut, all) -> names.put(isCut, all.stream().filter(led::contains).map(mob -> mob.getType().toShortString()).toList()));
			Mob villager = mobs.get(true).getFirst();
			System.out.println("CORN beside the field where a maze was there are " + level.getEntitiesOfClass(Mob.class, villager.getBoundingBox().inflate(64.0)).stream().filter(mob -> mob != villager)
					.collect(Collectors.groupingBy(mob -> mob.getType().toShortString(), TreeMap::new, Collectors.counting())) + ", and the villager at " + villager.position() + " wants to go to "
					+ villager.getBrain().getMemory(MemoryModuleType.WALK_TARGET).map(target -> target.getTarget().currentPosition().toString()) + ", it looks at " + villager.getBrain().getMemory(MemoryModuleType.LOOK_TARGET).map(Object::toString)
					+ ", the nearest villager is " + level.getEntitiesOfClass(Villager.class, villager.getBoundingBox().inflate(64.0)).stream().filter(mob -> mob != villager).mapToDouble(mob -> mob.distanceTo(villager)).min());
			mobs.values().forEach(all -> all.forEach(Mob::discard));
			chunks.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false));
			helper.assertTrue(names.get(false).size() == 3, "Of those in a maze without ears only these are led: " + names.get(false));
			helper.assertTrue(names.get(true).isEmpty(), "On the field where the maze was these are led: " + names.get(true));
		}).thenSucceed();
	}

	/** Nobody leads those who live or work there or were brought there by a player. */
	@GameTest(maxTicks = 300)
	public void whoBelongsThereIsNotLed(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos ground = Structures.surface(level, 54600, 52005);
		CornMazePiece maze = build(level, ground, Direction.EAST, 15L, new byte[SIZE * SIZE], List.of());
		ChunkPos.rangeClosed(ChunkPos.containing(ground), 3).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
		Map<Mob, String> mobs = new LinkedHashMap<>();
		int place = 0;

		for (MemoryModuleType<GlobalPos> memory : List.of(MemoryModuleType.HOME, MemoryModuleType.JOB_SITE, MemoryModuleType.POTENTIAL_JOB_SITE)) {
			Villager villager = put(level, EntityTypes.VILLAGER, maze.at(Mazes.HALF - 1 + place % 2 * 2, Mazes.HALF - 1 + place / 2 * 2).above());
			villager.getBrain().setMemory(memory, GlobalPos.of(level.dimension(), maze.at(Mazes.HALF, Mazes.HALF + 2).above()));
			mobs.put(villager, memory.toString());
			place++;
		}

		Cat cat = put(level, EntityTypes.CAT, maze.at(Mazes.HALF + 1, Mazes.HALF + 1).above());
		cat.setTame(true, true);
		mobs.put(cat, "a tame cat");
		// In the middle of the way in, because it is wider than a block.
		IronGolem golem = put(level, EntityTypes.IRON_GOLEM, maze.at(maze.plan().entrance(), SIZE - 3).above());
		golem.snapTo(Vec3.atBottomCenterOf(maze.at(maze.plan().entrance(), SIZE - 3).above()).lerp(Vec3.atBottomCenterOf(maze.at(maze.plan().entrance() + 1, SIZE - 2).above()), 0.5));
		golem.setPlayerCreated(true);
		mobs.put(golem, "a golem somebody has built");
		mobs.keySet().forEach(Mob::removeFreeWill);
		Map<Mob, Vec3> before = new HashMap<>();
		mobs.keySet().forEach(mob -> before.put(mob, mob.position()));
		helper.startSequence().thenExecuteAfter(200, () -> {
			List<String> led = mobs.keySet().stream().filter(mob -> isLed(mob) || mob.position().distanceTo(before.get(mob)) > 1.0).map(mobs::get).toList();
			mobs.keySet().forEach(Mob::discard);
			ChunkPos.rangeClosed(ChunkPos.containing(ground), 3).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false));
			helper.assertTrue(led.isEmpty(), "These are led out of the maze: " + led);
		}).thenSucceed();
	}

	/** Somebody may have hung up a bell in the room. They stay for the meeting, and after it they go home. */
	@GameTest(maxTicks = 500)
	public void whoMeetsThereStays(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos ground = Structures.surface(level, 54400, 52005);
		CornMazePiece maze = build(level, ground, Direction.SOUTH, 14L, new byte[SIZE * SIZE], List.of());
		ChunkPos.rangeClosed(ChunkPos.containing(ground), 3).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
		BlockPos bell = maze.at(Mazes.HALF, Mazes.HALF + 2).above();
		level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
		List<Mob> mobs = putIdle(level, maze);
		Villager villager = (Villager) mobs.getFirst();
		villager.getBrain().setMemory(MemoryModuleType.MEETING_POINT, GlobalPos.of(level.dimension(), bell));
		villager.getBrain().setActiveActivityIfPossible(Activity.MEET);
		helper.assertTrue(villager.getBrain().isActive(Activity.MEET), "They do " + villager.getBrain().getActiveNonCoreActivity());
		helper.startSequence().thenExecuteAfter(100, () -> {
			helper.assertTrue(!isLed(villager), "They are led out of their meeting");
			villager.getBrain().setActiveActivityIfPossible(Activity.IDLE);
		}).thenExecuteAfter(100, () -> {
			boolean isLed = isLed(villager);
			mobs.forEach(Mob::discard);
			ChunkPos.rangeClosed(ChunkPos.containing(ground), 3).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false));
			helper.assertTrue(isLed, "Nobody leads them after the meeting");
		}).thenSucceed();
	}

	// Where it is

	/** What the game itself lets start in a chunk. */
	private static Map<Structure, StructureStart> starts(Structures.World world, ChunkGeneratorStructureState state, ChunkPos pos) {
		ServerLevel level = world.level();
		ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, world.height(), PalettedContainerFactory.create(level.registryAccess()), null);
		world.generator().createStructures(level.registryAccess(), state, level.structureManager(), chunk, level.getStructureTemplateManager(), Level.OVERWORLD);
		Map<Structure, StructureStart> starts = new HashMap<>(chunk.getAllStarts());
		starts.values().removeIf(start -> !start.isValid());
		return starts;
	}

	private static ChunkGeneratorStructureState state(Structures.World world) {
		// The places of the strongholds take long to find, and nobody asks for them here.
		return ChunkGeneratorStructureState.createForFlat(world.random(), world.seed(), ChunkPos.ZERO, world.generator().getBiomeSource(), world.level().registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements()
				.filter(set -> !set.is(BuiltinStructureSets.STRONGHOLDS)).map(set -> (Holder<StructureSet>) set));
	}

	private static int distance(BoundingBox one, BoundingBox other) {
		return Math.max(Math.max(one.minX() - other.maxX(), other.minX() - one.maxX()), Math.max(one.minZ() - other.maxZ(), other.minZ() - one.maxZ()));
	}

	private static boolean isHouse(StructurePiece piece) {
		return piece instanceof PoolElementStructurePiece part && part.getElement().getProjection() == StructureTemplatePool.Projection.RIGID && Math.min(piece.getBoundingBox().getXSpan(), piece.getBoundingBox().getZSpan()) >= 5;
	}

	/** In several worlds: which villages have one, how close it is, and that it touches nothing of them. */
	@GameTest(maxTicks = 600)
	public void standsBesideVillages(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Structure structure = Mazes.structure(level).value();
		RandomSpreadStructurePlacement villages = (RandomSpreadStructurePlacement) level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(BuiltinStructureSets.VILLAGES).value().placement();
		RandomSpreadStructurePlacement mazes = Structures.placement(level, "villages_corn_mazes");
		Map<String, Integer> counts = new TreeMap<>();
		Map<String, Integer> withMaze = new TreeMap<>();
		List<Integer> toHouse = new ArrayList<>();
		List<Integer> toVillage = new ArrayList<>();
		List<Integer> slopes = new ArrayList<>();
		List<Double> times = new ArrayList<>();
		List<Integer> fromStart = new ArrayList<>();
		List<Integer> reach = new ArrayList<>();
		int lowCorners = 0;
		int onlyLowCorners = 0;
		Map<String, Integer> neighbors = new TreeMap<>();
		StructurePieceSerializationContext saving = StructurePieceSerializationContext.fromLevel(level);
		helper.assertTrue(mazes.spacing() == villages.spacing() && mazes.separation() == villages.separation(), "It asks every " + mazes.spacing() + " chunks");

		for (long seed : new long[] {1L, 42L, 20261231L, -5L, 777L, 123456789L}) {
			Structures.World world = Structures.World.overworld(level, seed);
			ChunkGeneratorStructureState state = state(world);
			List<StructureSet> sets = state.possibleStructureSets().stream().map(Holder::value).toList();
			helper.assertTrue(sets.stream().map(StructureSet::placement).toList().indexOf(villages) < sets.stream().map(StructureSet::placement).toList().indexOf(mazes), "The game makes the maze before its village");

			for (int cellX = -5; cellX <= 5; cellX++) {
				for (int cellZ = -5; cellZ <= 5; cellZ++) {
					ChunkPos chunk = villages.getPotentialStructureChunk(seed, cellX * villages.spacing(), cellZ * villages.spacing());
					helper.assertTrue(chunk.equals(mazes.getPotentialStructureChunk(seed, cellX * villages.spacing(), cellZ * villages.spacing())) && mazes.isStructureChunk(state, chunk.x(), chunk.z()), "The maze asks in another chunk than " + chunk);
					long time = System.nanoTime();
					StructureStart alone = world.forgetful().ask(Mazes.structure(level), chunk, structure.biomes()::contains);
					double milliseconds = (System.nanoTime() - time) / 1e6;
					Map<Structure, StructureStart> starts = starts(world, state, chunk);
					StructureStart maze = starts.get(structure);
					StructureStart village = village(level, starts);
					helper.assertTrue(alone.isValid() == (maze != null) && (maze == null || CornMazePiece.of(alone).createTag(saving).equals(CornMazePiece.of(maze).createTag(saving))), "The answer is not always the same at " + chunk);
					String where = " in the world " + seed + " at " + chunk;

					if (village == null) {
						helper.assertTrue(maze == null, "There is a maze without a village" + where);
						continue;
					}

					String kind = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(village.getStructure()).getPath();
					counts.merge(kind, 1, Integer::sum);
					times.add(milliseconds);
					reach.add(village.getPieces().stream().map(StructurePiece::getBoundingBox).mapToInt(box -> Stream.of(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).mapToInt(chunk::getChessboardDistance).max().orElseThrow()).max().orElseThrow());

					if (maze == null) {
						continue;
					}

					withMaze.merge(kind, 1, Integer::sum);
					helper.assertTrue(kind.equals("village_plains") || kind.equals("village_taiga"), "There is a maze at a " + kind + where);
					CornMazePiece piece = CornMazePiece.of(maze);
					BoundingBox corn = Mazes.corn(piece);
					int house = village.getPieces().stream().filter(CornMazeTest::isHouse).mapToInt(part -> distance(corn, part.getBoundingBox())).min().orElseThrow();
					int any = village.getPieces().stream().mapToInt(part -> distance(corn, part.getBoundingBox())).min().orElseThrow();
					toHouse.add(house);
					toVillage.add(any);
					helper.assertTrue(any > 6 && house <= 32, "It is " + any + " blocks away from the village and " + house + " from a house" + where);
					BoundingBox box = maze.getBoundingBox();
					helper.assertTrue(Math.max(Math.max((box.maxX() >> 4) - chunk.x(), chunk.x() - (box.minX() >> 4)), Math.max((box.maxZ() >> 4) - chunk.z(), chunk.z() - (box.minZ() >> 4))) <= 8, "It is too far away from where it starts" + where);
					fromStart.add((int) Math.hypot(piece.middle().getX() - chunk.getMiddleBlockX(), piece.middle().getZ() - chunk.getMiddleBlockZ()));
					int lowest = Integer.MAX_VALUE;
					int highest = Integer.MIN_VALUE;

					for (int x = 0; x < SIZE; x++) {
						for (int z = 0; z < SIZE; z++) {
							int y = piece.at(x, z).getY();
							lowest = Math.min(lowest, y);
							highest = Math.max(highest, y);
							helper.assertTrue((x == 0 || Math.abs(y - piece.at(x - 1, z).getY()) <= 1) && (z == 0 || Math.abs(y - piece.at(x, z - 1).getY()) <= 1), "There is a step at " + x + ", " + z + where);
						}
					}

					slopes.add(highest - lowest);
					List<MazePlan.Column> low = piece.plan().corners().stream().filter(corner -> Stream.of(piece.at(corner.x() + Integer.signum(Mazes.HALF - corner.x()), corner.z()), piece.at(corner.x(), corner.z() + Integer.signum(Mazes.HALF - corner.z())))
							.anyMatch(beside -> beside.getY() > piece.at(corner.x(), corner.z()).getY())).toList();
					lowCorners += low.contains(piece.plan().corners().getLast()) ? 1 : 0;
					onlyLowCorners += low.size() == 3 ? 1 : 0;
					helper.assertTrue(lowest >= world.generator().getSeaLevel() - 1, "It is as low as " + lowest + where);
					countNeighbors(helper, world, state, maze, where, neighbors);
				}
			}
		}

		System.out.println("CORN villages " + counts + ", with a maze " + withMaze + ". To the next house " + spread(toHouse) + " blocks, to anything of the village " + spread(toVillage) + ", to where it starts " + spread(fromStart)
				+ ". It goes up and down by " + spread(slopes) + ", in " + lowCorners + " the barrel has to stand in another corner than on level land, and in " + onlyLowCorners + " there is none for it. To ask for one takes " + spread(times) + " ms. Villages reach " + spread(reach) + " chunks far. Around these " + toHouse.size() + " mazes there are " + neighbors);
		helper.assertTrue(Collections.max(reach) <= 6, "A village reaches " + Collections.max(reach) + " chunks far");
		helper.assertTrue(onlyLowCorners <= 1, "In " + onlyLowCorners + " mazes villagers may get at the barrel");
		int plains = counts.get("village_plains");
		int taiga = counts.get("village_taiga");
		helper.assertTrue(withMaze.getOrDefault("village_plains", 0) * 10 > plains * 5 && withMaze.getOrDefault("village_plains", 0) * 10 < plains * 8, "Of " + plains + " villages in plains " + withMaze + " have one");
		helper.assertTrue(withMaze.getOrDefault("village_taiga", 0) * 10 > taiga * 4, "Of " + taiga + " villages in forests " + withMaze + " have one");
		helper.succeed();
	}

	private static boolean isOnTheGround(Structure structure) {
		return structure.step() == GenerationStep.Decoration.SURFACE_STRUCTURES || structure.step() == GenerationStep.Decoration.TOP_LAYER_MODIFICATION;
	}

	/** Asks for everything else that starts around it and stands on the ground, and counts it. Nothing of that may be in the maze, and other villages and their mazes have to be further away. */
	private static void countNeighbors(GameTestHelper helper, Structures.World world, ChunkGeneratorStructureState state, StructureStart maze, String where, Map<String, Integer> neighbors) {
		CornMazePiece piece = CornMazePiece.of(maze);
		BoundingBox corn = Mazes.corn(piece);
		var structures = world.level().registryAccess().lookupOrThrow(Registries.STRUCTURE);

		for (ChunkPos chunk : ChunkPos.rangeClosed(ChunkPos.containing(piece.middle()), AROUND).toList()) {
			// To let the game try the mineshafts of all these chunks would take minutes.
			if (state.possibleStructureSets().stream().noneMatch(set -> set.value().structures().stream().anyMatch(entry -> isOnTheGround(entry.structure().value())) && set.value().placement().isStructureChunk(state, chunk.x(), chunk.z()))) {
				continue;
			}

			for (StructureStart start : starts(world, state, chunk).values()) {
				Structure structure = start.getStructure();
				boolean isMaze = structure == maze.getStructure();
				boolean isVillage = structures.wrapAsHolder(structure).is(StructureTags.VILLAGE);

				if (!isOnTheGround(structure) || (isMaze || isVillage) && chunk.equals(maze.getChunkPos())) {
					continue;
				}

				int distance = isMaze ? distance(corn, Mazes.corn(CornMazePiece.of(start))) : start.getPieces().stream().mapToInt(part -> distance(corn, part.getBoundingBox())).min().orElseThrow();
				String name = structures.getKey(structure).getPath();
				neighbors.merge(name, 1, Integer::sum);
				helper.assertTrue(distance > (isMaze || isVillage ? FAR : 0), "There are " + distance + " blocks from the maze to another " + name + where);
			}
		}
	}

	/**
	 * Villages that start as close together as the game allows. In the first three worlds here a maze once stood in the other
	 * village or in its maze, and in the others close to it.
	 */
	@GameTest(maxTicks = 200)
	public void keepsAwayFromOtherVillages(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Structure structure = Mazes.structure(level).value();
		Structures.World world = Structures.World.overworld(level, 1L);
		ChunkGeneratorStructureState state = state(world);
		List<Integer> toVillage = new ArrayList<>();
		List<Integer> between = new ArrayList<>();

		for (ChunkPos[] pair : new ChunkPos[][] {{new ChunkPos(1793, 3013), new ChunkPos(1802, 3012)}, {new ChunkPos(-3681, -130), new ChunkPos(-3672, -129)}, {new ChunkPos(3527, -3158), new ChunkPos(3539, -3159)},
				{new ChunkPos(24, 260), new ChunkPos(35, 262)}, {new ChunkPos(1929, 2789), new ChunkPos(1938, 2795)}}) {
			List<Map<Structure, StructureStart>> starts = Stream.of(pair).map(chunk -> starts(world, state, chunk)).toList();

			for (int i = 0; i < 2; i++) {
				StructureStart maze = starts.get(i).get(structure);
				StructureStart other = village(level, starts.get(1 - i));
				helper.assertTrue(other != null, "There is no village at " + pair[1 - i]);

				if (maze != null) {
					BoundingBox corn = Mazes.corn(CornMazePiece.of(maze));
					toVillage.add(other.getPieces().stream().mapToInt(part -> distance(corn, part.getBoundingBox())).min().orElseThrow());
				}
			}

			if (starts.stream().allMatch(all -> all.containsKey(structure))) {
				between.add(distance(Mazes.corn(CornMazePiece.of(starts.getFirst().get(structure))), Mazes.corn(CornMazePiece.of(starts.getLast().get(structure)))));
			}
		}

		System.out.println("CORN where villages are close together, mazes are " + toVillage + " blocks from the other village and " + between + " from each other");
		helper.assertTrue(toVillage.size() >= 5 && !between.isEmpty(), "There are only " + toVillage.size() + " mazes");
		helper.assertTrue(Stream.concat(toVillage.stream(), between.stream()).allMatch(distance -> distance > FAR), "They are " + toVillage + " blocks from the other village and " + between + " from each other");
		helper.succeed();
	}

	private static StructureStart village(ServerLevel level, Map<Structure, StructureStart> starts) {
		return starts.values().stream().filter(start -> level.registryAccess().lookupOrThrow(Registries.STRUCTURE).wrapAsHolder(start.getStructure()).is(StructureTags.VILLAGE)).findFirst().orElse(null);
	}

	/** Many threads make land at the same time, and what one of them has found is remembered for the others. */
	@GameTest(maxTicks = 400)
	public void isTheSameForManyAtOnce(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Structure structure = Mazes.structure(level).value();
		RandomSpreadStructurePlacement mazes = Structures.placement(level, "villages_corn_mazes");
		Structures.World world = Structures.World.overworld(level, 20261231L);
		ChunkGeneratorStructureState state = state(world);
		Structures.World other = world.forgetful();
		List<ChunkPos> chunks = new ArrayList<>();
		List<CompoundTag> alone = new ArrayList<>();
		List<Future<CompoundTag>> together;
		int found = 0;

		for (int i = 0; i < 144 && found < 6; i++) {
			chunks.add(mazes.getPotentialStructureChunk(world.seed(), (i % 12 - 6) * mazes.spacing(), (i / 12 - 6) * mazes.spacing()));
			alone.add(save(level, other.ask(Mazes.structure(level), chunks.getLast(), structure.biomes()::contains)));
			found += alone.getLast().isEmpty() ? 0 : 1;
		}

		helper.assertTrue(found == 6, "There are only " + found + " mazes");

		try (ExecutorService threads = Executors.newFixedThreadPool(8)) {
			// Each chunk four times, two of them as the game makes it.
			together = IntStream.range(0, 4 * chunks.size()).mapToObj(i -> threads.submit(() -> {
				ChunkPos chunk = chunks.get(i / 4);
				return save(level, i % 2 == 0 ? world.ask(Mazes.structure(level), chunk, structure.biomes()::contains) : starts(world, state, chunk).getOrDefault(structure, StructureStart.INVALID_START));
			})).toList();
		}

		for (int i = 0; i < together.size(); i++) {
			helper.assertTrue(together.get(i).resultNow().equals(alone.get(i / 4)), "At " + chunks.get(i / 4) + " there is " + together.get(i).resultNow() + " instead of " + alone.get(i / 4));
		}

		System.out.println("CORN eight threads get the same " + found + " mazes at " + chunks.size() + " places");
		helper.succeed();
	}

	private static CompoundTag save(ServerLevel level, StructureStart start) {
		return start.isValid() ? CornMazePiece.of(start).createTag(StructurePieceSerializationContext.fromLevel(level)) : new CompoundTag();
	}

	/** The server waits while somebody looks for one, also in a world where many chunks were there before there were any. */
	@GameTest(maxTicks = 400)
	public void isFoundQuickly(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();

		for (long seed : new long[] {1L, 20250731L}) {
			for (int old : new int[] {0, 4000}) {
				Structures.World world = Structures.World.overworld(level, seed);
				BuildingSearch search = new BuildingSearch(Mazes.KEY, level.registryAccess(), world.generator(), state(world), level.getStructureTemplateManager(), world.height(), new WorldBorder(),
						chunk -> Math.hypot(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ()) < old ? StructureStart.INVALID_START : null);
				long time = System.nanoTime();
				BuildingSearch.Result result = search.find(BlockPos.ZERO, start -> true);
				long duration = (System.nanoTime() - time) / 1000000;
				helper.assertTrue(result.start() != null, "No maze beyond " + old + " blocks of old land, it ends after " + result.radius());
				BlockPos middle = CornMazePiece.of(result.start()).middle();
				double distance = Math.hypot(middle.getX(), middle.getZ());
				System.out.println("CORN the nearest maze beyond " + old + " blocks of old land is " + (int) distance + " blocks away, found in " + duration + " ms");
				helper.assertTrue(distance > old - 150 && distance < old + 4000 && duration < 1900, "It is " + distance + " blocks away, found in " + duration + " ms");
			}
		}

		helper.succeed();
	}

	@GameTest
	public void theCommands(GameTestHelper helper) {
		CommandDispatcher<CommandSourceStack> commands = helper.getLevel().getServer().getCommands().getDispatcher();
		CommandSourceStack operator = helper.getLevel().getServer().createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER);

		for (String command : List.of("teleport corn_maze", "tp corn_maze", "locate structure quality_of_life:corn_maze", "place structure quality_of_life:corn_maze")) {
			helper.assertTrue(!commands.parse(command, operator).getReader().canRead(), "Nobody knows /" + command);
			helper.assertTrue(commands.parse(command, operator.withPermission(LevelBasedPermissionSet.ALL)).getReader().canRead(), "Everybody can use /" + command);
		}

		helper.succeed();
	}
}
