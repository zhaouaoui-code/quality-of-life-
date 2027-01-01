package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MushroomBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import qualityoflife.ferrite.CaveLook;
import qualityoflife.ferrite.Ferrite;
import qualityoflife.ferrite.FerriteCavePiece;

/** What the tests of the ferrite caves need. */
final class Caves {
	/** So many blocks of other caves are enough to say that it leads somewhere. */
	static final int ELSEWHERE = 100;
	/** What the game builds into caves. */
	private static final Map<String, List<Block>> MADE = Map.of("spawner", List.of(Blocks.SPAWNER), "geode", List.of(Blocks.AMETHYST_BLOCK, Blocks.BUDDING_AMETHYST, Blocks.CALCITE),
			"mineshaft", List.of(Blocks.RAIL, Blocks.OAK_PLANKS, Blocks.OAK_FENCE, Blocks.COBWEB), "chest", List.of(Blocks.CHEST), "dripstone", List.of(Blocks.POINTED_DRIPSTONE, Blocks.DRIPSTONE_BLOCK),
			"lush cave", List.of(Blocks.SPORE_BLOSSOM, Blocks.BIG_DRIPLEAF, Blocks.HANGING_ROOTS, Blocks.ROOTED_DIRT), "trial chamber", List.of(Blocks.TRIAL_SPAWNER, Blocks.VAULT, Blocks.TUFF_BRICKS),
			"sculk", List.of(Blocks.SCULK), "lichen", List.of(Blocks.GLOW_LICHEN));

	private Caves() {
	}

	static Structures.World world(ServerLevel level) {
		return new Structures.World(level, level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level.getSeed(), level);
	}

	/** All caves in a square of a world. Nothing is loaded or built for that. */
	static List<StructureStart> in(Structures.World world, int middleX, int middleZ, int radius) {
		Holder<Structure> cave = Structures.get(world.level(), "ferrite_cave");
		RandomSpreadStructurePlacement placement = Structures.placement(world.level(), "ferrite_caves");
		List<StructureStart> starts = new ArrayList<>();

		for (int x = middleX - radius; x < middleX + radius; x += placement.spacing()) {
			for (int z = middleZ - radius; z < middleZ + radius; z += placement.spacing()) {
				StructureStart start = world.ask(cave, placement.getPotentialStructureChunk(world.seed(), x, z), cave.value().biomes()::contains);

				if (start.isValid()) {
					starts.add(start);
				}
			}
		}

		return starts;
	}

	/** Whether it lies below a pale garden. Nothing is loaded for that. */
	static boolean isPale(ServerLevel level, FerriteCavePiece cave) {
		return level.getUncachedNoiseBiome(QuartPos.fromBlock(cave.show().getX()), QuartPos.fromBlock(level.getMaxY()), QuartPos.fromBlock(cave.show().getZ())).is(Biomes.PALE_GARDEN);
	}

	/** Whether a tunnel of a mineshaft runs through it. Nothing is loaded for that. */
	static boolean meetsMineshaft(Structures.World world, FerriteCavePiece cave) {
		ServerLevel level = world.level();
		Holder<Structure> mineshaft = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.MINESHAFT);
		StructurePlacement placement = level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(BuiltinStructureSets.MINESHAFTS).value().placement();
		BoundingBox box = cave.cave().inflatedBy(80);
		return ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4))
				.filter(pos -> placement.isStructureChunk(level.getChunkSource().getGeneratorState(), pos.x(), pos.z()))
				.map(pos -> world.ask(mineshaft, pos, mineshaft.value().biomes()::contains)).filter(StructureStart::isValid).flatMap(start -> start.getPieces().stream())
				.anyMatch(piece -> BlockPos.betweenClosedStream(piece.getBoundingBox()).filter(cave::isHollow).limit(8).count() == 8);
	}

	static String size(FerriteCavePiece cave) {
		int across = Math.max(cave.cave().getXSpan(), cave.cave().getZSpan());
		return across < 45 ? "small" : across < 80 ? "middle" : "big";
	}

	// Walking

	private static boolean isFree(BlockGetter level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getCollisionShape(level, pos).isEmpty() && !state.getFluidState().is(FluidTags.LAVA);
	}

	private static boolean isFooting(BlockGetter level, BlockPos feet) {
		return isFree(level, feet) && isFree(level, feet.above()) && (!isFree(level, feet.below()) || level.getFluidState(feet).is(FluidTags.WATER));
	}

	/**
	 * From one place to wherever one can get on foot and back again, with jumps of one block and swimming.
	 *
	 * @return for every place where one can stand the one before it, the nearest first
	 */
	static Map<BlockPos, BlockPos> walk(BlockGetter level, BlockPos start, BoundingBox box, int drop) {
		return walk(level, start, box, drop, pos -> true);
	}

	/** The same, but never through the open air outside. */
	static Map<BlockPos, BlockPos> walkBelow(ServerLevel level, FerriteCavePiece cave, BoundingBox box, int drop) {
		return walk(level, cave.room(), box, drop, pos -> cave.isHollow(pos) || isBelowGround(level, pos));
	}

	private static Map<BlockPos, BlockPos> walk(BlockGetter level, BlockPos start, BoundingBox box, int drop, Predicate<BlockPos> isAllowed) {
		Map<BlockPos, BlockPos> before = new LinkedHashMap<>();
		ArrayDeque<BlockPos> waiting = new ArrayDeque<>();
		before.put(start, start);
		waiting.add(start);

		while (!waiting.isEmpty()) {
			BlockPos at = waiting.poll();
			List<BlockPos> next = new ArrayList<>();

			if (level.getFluidState(at).is(FluidTags.WATER)) {
				next.add(at.above());
				next.add(at.below());
			}

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				BlockPos beside = at.relative(direction);

				if (!isFree(level, beside.above()) || !isFree(level, beside) && !isFree(level, at.above(2))) {
					continue;
				}

				for (int y = 1; y >= -drop && (y > 0 || isFree(level, beside.above(y))); y--) {
					if (isFooting(level, beside.above(y))) {
						next.add(beside.above(y));
						break;
					}
				}
			}

			for (BlockPos pos : next) {
				if (box.isInside(pos) && !before.containsKey(pos) && isFooting(level, pos) && isAllowed.test(pos)) {
					before.put(pos, at);
					waiting.add(pos);
				}
			}
		}

		return before;
	}

	static List<BlockPos> way(Map<BlockPos, BlockPos> before, BlockPos end) {
		List<BlockPos> way = new ArrayList<>(List.of(end));

		while (!before.get(way.getLast()).equals(way.getLast())) {
			way.add(before.get(way.getLast()));
		}

		Collections.reverse(way);
		return way;
	}

	/** Whether there are at least three blocks of ground above it. Trees aren't ground. */
	private static boolean isBelowGround(ServerLevel level, BlockPos pos) {
		return IntStream.range(pos.getY() + 2, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ())).mapToObj(pos::atY)
				.filter(at -> !isFree(level, at) && !level.getBlockState(at).is(BlockTags.LOGS) && !level.getBlockState(at).is(BlockTags.LEAVES)).limit(3).count() == 3;
	}

	/** In another cave, and not below the sky. */
	static boolean isElsewhere(ServerLevel level, FerriteCavePiece cave, BlockPos pos) {
		return isBelowGround(level, pos) && BlockPos.betweenClosedStream(pos.offset(-2, -2, -2), pos.offset(2, 2, 2)).noneMatch(cave::isHollow);
	}

	// Looking at the blocks

	/** What the real world has become where one cave is. */
	record Report(FerriteCavePiece cave, Map<String, Integer> counts, int walkedCave, int walkedElsewhere, int walkedWithDrops, List<String> problems) {
		int count(String name) {
			return counts.getOrDefault(name, 0);
		}

		boolean isJoined() {
			return walkedElsewhere >= ELSEWHERE;
		}

		@Override
		public String toString() {
			BoundingBox box = cave.cave();
			return "%s %s at %s, %dx%dx%d, %s, walked %d and %d elsewhere (%d with drops)%s".formatted(size(cave), cave.look(), cave.show().toShortString(), box.getXSpan(), box.getYSpan(), box.getZSpan(), counts,
					walkedCave, walkedElsewhere, walkedWithDrops, problems.isEmpty() ? "" : " PROBLEMS " + problems);
		}
	}

	static void load(ServerLevel level, BoundingBox box) {
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				level.getChunk(x, z);
			}
		}
	}

	private static String name(BlockState state) {
		return state.is(Ferrite.FERRITE) ? "ferrite" : state.is(Ferrite.IRON_FERRITE) ? "iron" : state.is(Ferrite.THERMITE) ? "thermite" : state.is(Ferrite.BURNING_THERMITE) ? "burning"
				: state.is(Blocks.CAVE_VINES) ? "vines" : state.is(Blocks.MOSS_BLOCK) || state.is(Blocks.PALE_MOSS_BLOCK) ? "moss" : state.is(Blocks.PINK_PETALS) || state.is(Blocks.PALE_MOSS_CARPET) ? "petals"
				: isCobble(state) ? "cobblestone" : null;
	}

	static boolean isCobble(BlockState state) {
		return state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE) || state.is(Blocks.COBBLED_DEEPSLATE);
	}

	/** An ore that lies in cobblestone, as in the patches of the caves. */
	static boolean isPatchOre(BlockGetter level, BlockPos pos) {
		return level.getBlockState(pos).is(ConventionalBlockTags.ORES) && Direction.stream().anyMatch(direction -> isCobble(level.getBlockState(pos.relative(direction))));
	}

	/** How much rock one sees in the cave and in the others around it, and how much of it is ore. */
	private static void countWalls(ServerLevel level, FerriteCavePiece cave, BlockPos pos, BlockState state, Map<String, Integer> counts) {
		boolean isOre = state.is(ConventionalBlockTags.ORES);

		if (!isOre && !isStone(state) && !state.is(Ferrite.FERRITE) && !isCobble(state)) {
			return;
		}

		String ore = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().replace("deepslate_", "");
		boolean isPatch = isOre && isPatchOre(level, pos);
		List<BlockPos> holes = Direction.stream().map(pos::relative).filter(beside -> !level.getBlockState(beside).isSolidRender() && level.getFluidState(beside).isEmpty()).toList();

		if (isPatch) {
			counts.merge("ores", 1, Integer::sum);
		}

		if (holes.stream().anyMatch(cave::isHollow)) {
			counts.merge("wall", 1, Integer::sum);

			if (isOre) {
				counts.merge("seen " + ore, 1, Integer::sum);
				counts.merge("seen ores", 1, Integer::sum);
			}
		} else if (!isPatch && !isCobble(state) && holes.stream().anyMatch(hole -> hole.getY() < level.getHeight(Heightmap.Types.OCEAN_FLOOR, hole.getX(), hole.getZ()) - 4)) {
			counts.merge("other wall", 1, Integer::sum);

			if (isOre) {
				counts.merge("other " + ore, 1, Integer::sum);
				counts.merge("other ores", 1, Integer::sum);
			}
		}
	}

	static Map<String, Set<BlockPos>> made(ServerLevel level, FerriteCavePiece cave) {
		BoundingBox box = cave.cave().inflatedBy(3);
		load(level, box.inflatedBy(16));
		Map<String, Set<BlockPos>> made = new TreeMap<>();

		for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			Block block = level.getBlockState(pos).getBlock();

			if (pos.getY() < level.getHeight(Heightmap.Types.OCEAN_FLOOR, pos.getX(), pos.getZ()) - 6) {
				MADE.forEach((name, blocks) -> {
					if (blocks.contains(block)) {
						made.computeIfAbsent(name, key -> new HashSet<>()).add(pos.immutable());
					}
				});
			}
		}

		return made;
	}

	static Report report(ServerLevel level, FerriteCavePiece cave) {
		BoundingBox box = cave.cave().inflatedBy(12);
		load(level, box.inflatedBy(40));
		Map<String, Integer> counts = new HashMap<>();
		List<String> problems = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>();
		Set<BlockPos> running = new HashSet<>();
		int[][] edges = new int[2][2];

		for (BlockPos at : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState state = level.getBlockState(at);
			String name = name(state);

			countWalls(level, cave, at, state, counts);

			if (!state.isAir() && !state.isSolidRender() && !state.canSurvive(level, at)) {
				String what = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath() + " without its rock";

				if (isFromCave(level, cave, at)) {
					problems.add(what + " at " + at.toShortString() + ", on " + BuiltInRegistries.BLOCK.getKey(level.getBlockState(at.below()).getBlock()).getPath());
				} else {
					// The game does that on its own as well, and mushrooms don't like the torches of the tests.
					counts.merge(what, 1, Integer::sum);
				}
			}

			if (name != null && (!name.equals("petals") || cave.isHollow(at)) && (!name.equals("moss") || cave.cave().isInside(at) && at.getY() < cave.show().getY())) {
				counts.merge(name, 1, Integer::sum);
			}

			if (state.is(Ferrite.THERMITE) && Direction.stream().anyMatch(direction -> level.getFluidState(at.relative(direction)).is(FluidTags.LAVA)) || state.is(Ferrite.BURNING_THERMITE)) {
				problems.add("lava at thermite " + at.toShortString());
			}

			if (cave.isHollow(at)) {
				counts.merge("hollow", 1, Integer::sum);
				counts.merge("hollow below the grove", level.getBiome(at.atY(cave.show().getY())).is(level.getBiome(cave.show())) ? 1 : 0, Integer::sum);

				if (!state.getFluidState().isEmpty()) {
					counts.merge(state.getFluidState().is(FluidTags.LAVA) ? "lava" : state.getFluidState().isSource() ? "water" : "running water", 1, Integer::sum);

					if (state.getFluidState().is(FluidTags.WATER) && !state.getFluidState().isSource()) {
						running.add(at.immutable());
					}
				}
			}

			if (state.is(ConventionalBlockTags.ORES) && Direction.stream().filter(direction -> level.getBlockState(at.relative(direction)).is(Ferrite.FERRITE)).count() > 4) {
				counts.merge("ores in ferrite", 1, Integer::sum);
			}

			// How often it is ferrite on one side and stone on the other, at the borders of chunks and everywhere else.
			for (Direction direction : List.of(Direction.EAST, Direction.SOUTH)) {
				BlockState other = level.getBlockState(at.relative(direction));
				boolean isFerrite = state.is(Ferrite.FERRITE);

				if (isFerrite && isStone(other) || isStone(state) && other.is(Ferrite.FERRITE)) {
					int border = (direction == Direction.EAST ? at.getX() & 15 : at.getZ() & 15) == 15 ? 1 : 0;
					edges[border][0]++;
				}
			}

			if (state.isSolidRender() && !seen.contains(at) && isLoose(level, at.immutable(), seen)) {
				counts.merge("floating " + BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(), 1, Integer::sum);
			}

			if (state.is(Blocks.CHERRY_LOG) && hangs(level, at)) {
				BlockPos log = at.immutable();

				if (IntStream.rangeClosed(1, 8).anyMatch(down -> cave.isHollow(log.below(down)) || level.getBlockState(log.below(down)).is(Ferrite.FERRITE))) {
					problems.add("a tree without ground at " + at.toShortString());
				} else {
					counts.merge("ends of branches", 1, Integer::sum);
				}
			}

			if (state.is(Blocks.PALE_OAK_LOG) && hangsOver(level, at)) {
				if (Direction.stream().anyMatch(direction -> cave.isHollow(at.relative(direction).below(3)))) {
					problems.add("a pale oak over the edge at " + at.toShortString());
				} else {
					counts.merge("pale oaks over an edge of the land", 1, Integer::sum);
				}
			}
		}

		countSprings(level, running, counts);
		counts.put("edge percent", edges[0][0] == 0 ? 100 : Math.round(1500.0F * edges[1][0] / edges[0][0]));
		BoundingBox surroundings = box.inflatedBy(40);
		Map<BlockPos, BlockPos> both = walkBelow(level, cave, surroundings, 1);
		Map<BlockPos, BlockPos> drops = walkBelow(level, cave, surroundings, 3);

		for (BlockPos pos : both.keySet()) {
			if (level.getBlockState(pos).is(Ferrite.THERMITE)) {
				problems.add("walked through " + pos);
			}
		}

		return new Report(cave, counts, (int) both.keySet().stream().filter(cave::isHollow).count(), (int) both.keySet().stream().filter(pos -> isElsewhere(level, cave, pos)).count(),
				(int) drops.keySet().stream().filter(pos -> isElsewhere(level, cave, pos)).count(), problems);
	}

	/** How long each chunk takes, of a cave that is there already. Only for that, because what was made there is different afterwards. */
	static String buildAgain(ServerLevel level, FerriteCavePiece cave) {
		ChunkPos middle = chunk(cave);
		StructureStart start = in(world(level), middle.x(), middle.z(), 9).stream().filter(one -> FerriteCavePiece.of(one).show().equals(cave.show())).findFirst().orElseThrow();
		List<Long> times = new ArrayList<>();
		BoundingBox box = start.getBoundingBox();
		load(level, box.inflatedBy(16));

		ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).forEach(chunk -> {
			long time = System.nanoTime();
			start.placeInChunk(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(),
					new BoundingBox(chunk.getMinBlockX(), level.getMinY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxY(), chunk.getMaxBlockZ()), chunk);
			times.add(System.nanoTime() - time);
		});
		return "%d chunks, %.1f ms each, the longest took %.1f ms".formatted(times.size(), times.stream().mapToLong(Long::longValue).average().orElseThrow() / 1e6, Collections.max(times) / 1e6);
	}

	static int countThermite(ServerLevel level, FerriteCavePiece cave) {
		BoundingBox box = cave.cave().inflatedBy(12);
		load(level, box);
		return (int) BlockPos.betweenClosedStream(box).filter(pos -> level.getBlockState(pos).is(Ferrite.THERMITE)).count();
	}

	/** Whether the cave has made what is around this, other than the floor below a mushroom. */
	private static boolean isFromCave(ServerLevel level, FerriteCavePiece cave, BlockPos pos) {
		return !(level.getBlockState(pos).getBlock() instanceof MushroomBlock && level.getBlockState(pos.below()).isSolidRender())
				&& Direction.stream().map(pos::relative).anyMatch(beside -> cave.isHollow(beside) || level.getBlockState(beside).is(Ferrite.FERRITE));
	}

	private static boolean isStone(BlockState state) {
		return state.is(BlockTags.BASE_STONE_OVERWORLD);
	}

	/** Whether this block hangs together with only a few others, with nothing around them. */
	private static boolean isLoose(ServerLevel level, BlockPos start, Set<BlockPos> seen) {
		Set<BlockPos> rock = new HashSet<>(Set.of(start));
		ArrayDeque<BlockPos> waiting = new ArrayDeque<>(rock);

		while (!waiting.isEmpty()) {
			BlockPos pos = waiting.poll();

			for (Direction direction : Direction.values()) {
				BlockPos next = pos.relative(direction);

				if (!rock.contains(next) && level.getBlockState(next).isSolidRender()) {
					if (rock.size() >= 12 || seen.contains(next)) {
						return false;
					}

					rock.add(next);
					waiting.add(next);
				}
			}
		}

		seen.addAll(rock);
		return true;
	}

	/** Where the water comes from that runs through the cave: a spring is a single block in the rock, everything else is a pool that the cave has cut open. */
	private static void countSprings(ServerLevel level, Set<BlockPos> running, Map<String, Integer> counts) {
		Set<BlockPos> seen = new HashSet<>(running);
		ArrayDeque<BlockPos> waiting = new ArrayDeque<>(running);

		while (!waiting.isEmpty() && seen.size() < 5000) {
			BlockPos pos = waiting.poll();

			for (Direction direction : Direction.values()) {
				BlockPos beside = pos.relative(direction);

				if (!level.getFluidState(beside).is(FluidTags.WATER) || !seen.add(beside)) {
					continue;
				}

				if (!level.getFluidState(beside).isSource()) {
					waiting.add(beside);
					continue;
				}

				boolean isSpring = Direction.stream().noneMatch(side -> level.getFluidState(beside.relative(side)).is(FluidTags.WATER) && level.getFluidState(beside.relative(side)).isSource());
				counts.merge(isSpring ? "springs" : "cut pools", 1, Integer::sum);
				System.out.println("PLAYTHROUGH note: water runs from " + beside.toShortString() + " between " + Direction.stream().map(side -> BuiltInRegistries.BLOCK.getKey(level.getBlockState(beside.relative(side)).getBlock()).getPath()).toList());
			}
		}
	}

	/** Whether nothing but air is below the lowest log of a trunk. */
	private static boolean hangs(ServerLevel level, BlockPos log) {
		if (level.getBlockState(log.below()).is(BlockTags.LOGS) || !level.getBlockState(log.below()).isAir()) {
			return false;
		}

		// A branch hangs on other logs.
		return BlockPos.betweenClosedStream(log.offset(-1, 0, -1), log.offset(1, 1, 1)).filter(pos -> !pos.equals(log) && level.getBlockState(pos).is(BlockTags.LOGS)).count() < 2
				&& BlockPos.betweenClosedStream(log.offset(-1, -1, -1), log.offset(1, -1, 1)).noneMatch(pos -> level.getBlockState(pos).is(BlockTags.LOGS));
	}

	/** Whether this part of a wide trunk has no ground below it, or only the bit of earth that the game puts there. */
	private static boolean hangsOver(ServerLevel level, BlockPos log) {
		boolean isLowest = level.getBlockState(log.above()).is(BlockTags.LOGS) && !level.getBlockState(log.below()).is(BlockTags.LOGS)
				&& BlockPos.betweenClosedStream(log.offset(-1, -1, -1), log.offset(1, -1, 1)).noneMatch(pos -> level.getBlockState(pos).is(BlockTags.LOGS));
		return isLowest && !level.getBlockState(log.below(2)).isSolidRender() && !level.getBlockState(log.below(3)).isSolidRender();
	}

	/** Torches everywhere where one can walk, so that one sees something, but not in the way of somebody. */
	static void light(ServerLevel level, FerriteCavePiece cave, int apart, Set<BlockPos> way) {
		List<BlockPos> torches = new ArrayList<>();

		for (BlockPos pos : walk(level, cave.room(), cave.cave().inflatedBy(20), 3).keySet().stream().sorted().toList()) {
			if (!way.contains(pos) && level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isSolidRender() && torches.stream().noneMatch(other -> other.closerThan(pos, apart))) {
				level.setBlockAndUpdate(pos, Blocks.TORCH.defaultBlockState());
				torches.add(pos);
			}
		}
	}

	static ChunkPos chunk(FerriteCavePiece cave) {
		return ChunkPos.containing(cave.show());
	}

	static boolean is(FerriteCavePiece cave, CaveLook look, String size) {
		return cave.look() == look && (size == null || size(cave).equals(size));
	}
}
