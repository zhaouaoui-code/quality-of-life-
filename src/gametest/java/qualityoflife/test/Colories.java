package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

import qualityoflife.QualityOfLife;
import qualityoflife.building.BuildingSearch;
import qualityoflife.colory.Colory;
import qualityoflife.colory.ColoryCheck;
import qualityoflife.colory.ColoryPiece;
import qualityoflife.ferrite.FerriteCavePiece;
import qualityoflife.gremlin.Gremlin;
import qualityoflife.gremlin.Gremlins;
import qualityoflife.gremlin.OreJock;

/** What the tests of the Colories need. */
final class Colories {
	static final double EYES = 1.62;
	private static final Set<Block> STONES = Set.of(Blocks.SMOOTH_BASALT, Blocks.ANDESITE, Blocks.DIORITE);
	private static final Set<Block> FLOOR = Set.of(Blocks.SMOOTH_BASALT, Blocks.ANDESITE, Blocks.GRAVEL);

	private Colories() {
	}

	/** What there is in a square of a world, and how long it took to find out. Nothing is loaded or built for that. */
	record Found(List<StructureStart> starts, int asked, long time) {
	}

	/** @param radius in squares, in each of which the game asks once */
	static Found in(Structures.World world, int radius) {
		int side = 2 * radius;
		long time = System.nanoTime();
		List<StructureStart> starts = IntStream.range(0, side * side).parallel().mapToObj(i -> ask(world, i % side - radius, i / side - radius)).filter(StructureStart::isValid).toList();
		return new Found(starts, side * side, System.nanoTime() - time);
	}

	/** One after the other, somewhere where nobody has asked yet. */
	static Found far(Structures.World world, int number) {
		long time = System.nanoTime();
		List<StructureStart> starts = IntStream.range(0, number).mapToObj(i -> ask(world, 200 + i, 200)).filter(StructureStart::isValid).toList();
		return new Found(starts, number, System.nanoTime() - time);
	}

	private static StructureStart ask(Structures.World world, int x, int z) {
		return at(world, place(world, x, z));
	}

	/** The chunk of this square in which the game asks for one. */
	static ChunkPos place(Structures.World world, int x, int z) {
		RandomSpreadStructurePlacement placement = Structures.placement(world.level(), "colories");
		return placement.getPotentialStructureChunk(world.seed(), x * placement.spacing(), z * placement.spacing());
	}

	/**
	 * How the command found one.
	 *
	 * @param times when it began to work out each of the places that it asked, in milliseconds
	 */
	record Search(@Nullable StructureStart start, List<Long> times, long time) {
	}

	/** This world as if it had just been opened. */
	static Structures.World fresh(ServerLevel level) {
		Structures.World world = Caves.world(level).forgetful();
		ColoryCheck.load(world.random(), level.getChunkSource().getGeneratorState());
		return world;
	}

	/** @param saved what the chunks say that are there already, or null */
	static Search search(Structures.World world, BlockPos from, Function<ChunkPos, @Nullable StructureStart> saved) {
		Holder<StructureSet> set = world.level().registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, QualityOfLife.id("colories")));
		List<Long> times = new ArrayList<>();
		long begin = System.nanoTime();
		BuildingSearch search = new BuildingSearch(Colory.KEY, world.level().registryAccess(), world.generator(),
				ChunkGeneratorStructureState.createForFlat(world.random(), world.seed(), ChunkPos.ZERO, world.generator().getBiomeSource(), Stream.of(set)), world.level().getStructureTemplateManager(), world.height(), new WorldBorder(), chunk -> {
					StructureStart start = saved.apply(chunk);

					if (start == null) {
						times.add((System.nanoTime() - begin) / 1000000);
					}

					return start;
				});
		StructureStart start = search.find(from, any -> true).start();
		return new Search(start, times, (System.nanoTime() - begin) / 1000000);
	}

	/** Those in ferrite caves, in a much larger square of so many chunks to each side. */
	static List<ColoryPiece> inFerriteCaves(Structures.World world, int radius) {
		RandomSpreadStructurePlacement placement = Structures.placement(world.level(), "colories");
		List<FerriteCavePiece> caves = Caves.in(world, 0, 0, radius).stream().map(FerriteCavePiece::of).toList();
		Set<ChunkPos> starts = new HashSet<>();

		for (FerriteCavePiece cave : caves) {
			BoundingBox box = cave.cave().inflatedBy(48);
			starts.addAll(ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).filter(chunk -> placement.getPotentialStructureChunk(world.seed(), chunk.x(), chunk.z()).equals(chunk)).toList());
		}

		List<ColoryPiece> found = starts.parallelStream().map(chunk -> at(world, chunk)).filter(StructureStart::isValid).map(ColoryPiece::of)
				.filter(colory -> caves.stream().anyMatch(cave -> isIn(cave, colory))).toList();
		System.out.println("PLAYTHROUGH measured: " + caves.size() + " ferrite caves in " + 32 * radius + " x " + 32 * radius + " blocks, near which the game asks for " + starts.size() + " Colories, and " + found.size() + " of them are in a ferrite cave");
		return found;
	}

	static boolean isIn(FerriteCavePiece cave, ColoryPiece colory) {
		return cave.isHollow(BlockPos.containing(front(colory, 9.0, 0.0, 2.0)));
	}

	/** What would come of it if the game asked for one in this chunk. */
	static StructureStart at(Structures.World world, ChunkPos chunk) {
		Holder<Structure> colory = Structures.get(world.level(), "colory");
		return world.ask(colory, chunk, colory.value().biomes()::contains);
	}

	/** All that is saved about one, or what there is instead. */
	static String describe(ServerLevel level, @Nullable StructureStart start) {
		return start != null && start.isValid() ? ColoryPiece.of(start).createTag(StructurePieceSerializationContext.fromLevel(level)).toString() : "none";
	}

	static List<OreJock> jocks(ServerLevel level, ColoryPiece colory) {
		return inside(level, colory, OreJock.class);
	}

	static List<Gremlin> gremlins(ServerLevel level, ColoryPiece colory) {
		return inside(level, colory, Gremlin.class);
	}

	static List<Mob> all(ServerLevel level, ColoryPiece colory) {
		return inside(level, colory, Mob.class);
	}

	private static <T extends Mob> List<T> inside(ServerLevel level, ColoryPiece colory, Class<T> kind) {
		return level.getEntitiesOfClass(kind, AABB.of(colory.getBoundingBox()), mob -> colory.isHollow(mob.blockPosition()));
	}

	/** Somewhere in front of it, so many blocks from its middle and to the side. */
	static Vec3 front(ColoryPiece colory, double deep, double aside, double up) {
		Vec3 way = colory.way();
		return Vec3.atBottomCenterOf(colory.middle()).add(way.scale(deep)).add(new Vec3(-way.z, 0.0, way.x).scale(aside)).add(0.0, up, 0.0);
	}

	/** Where one can stand there, or null. */
	static BlockPos floor(ServerLevel level, Vec3 place) {
		for (int up = 4; up >= -5; up--) {
			BlockPos pos = BlockPos.containing(place).above(up);

			if (Structures.isFree(level, pos) && Structures.isFree(level, pos.above()) && !Structures.isFree(level, pos.below())) {
				return pos;
			}
		}

		return null;
	}

	static BlockHitResult look(ServerLevel level, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
	}

	private static double free(ServerLevel level, Vec3 from, Vec3 way) {
		return look(level, from, from.add(way.scale(40.0))).getLocation().distanceTo(from);
	}

	/** What the real world has become where one of them is. */
	record Report(ColoryPiece colory, Map<String, Integer> counts, int wide, int deep, int high, int walked, Map<String, Integer> front, List<String> inside, List<String> problems) {
		int count(String name) {
			return counts.getOrDefault(name, 0);
		}

		int ores() {
			return counts.entrySet().stream().filter(entry -> entry.getKey().endsWith("_ore")).mapToInt(Map.Entry::getValue).sum();
		}

		@Override
		public String toString() {
			return "Colory at %s, room %d wide %d deep %d high, %d places to walk, %d of %d in the wall are ores, %s, inside %s%s%s".formatted(colory.middle().toShortString(), wide, deep, high, walked, ores(), count("wall"), counts, inside, front.isEmpty() ? "" : ", in front " + front,
					problems.isEmpty() ? "" : " PROBLEMS " + problems);
		}
	}

	static Report report(ServerLevel level, ColoryPiece colory) {
		BoundingBox box = colory.getBoundingBox();
		Caves.load(level, box.inflatedBy(40));
		Map<String, Integer> counts = new TreeMap<>();
		List<String> problems = new ArrayList<>();
		List<BlockPos> diamonds = new ArrayList<>();

		for (BlockPos at : BlockPos.betweenClosed(box.minX() - 3, box.minY() - 3, box.minZ() - 3, box.maxX() + 3, box.maxY() + 3, box.maxZ() + 3)) {
			BlockPos pos = at.immutable();
			BlockState state = level.getBlockState(pos);
			String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().replace("deepslate_", "");

			if (!state.getFluidState().isEmpty() && isBesideWall(colory, pos)) {
				problems.add(name + " at " + pos.toShortString());
			}

			if (colory.isHollow(pos)) {
				if (state.is(Blocks.GLOW_LICHEN)) {
					counts.merge("lichen", 1, Integer::sum);
				} else if (!state.isAir() && !state.is(Gremlins.GLOW)) {
					problems.add(name + " inside at " + pos.toShortString());
				}

				for (Direction side : Direction.values()) {
					if (!colory.isHollow(pos.relative(side)) && !level.getBlockState(pos.relative(side)).isSolidRender()) {
						problems.add("a hole at " + pos.relative(side).toShortString());
					}
				}
			} else if (colory.isPart(pos) && pos.getY() >= colory.middle().getY()) {
				boolean isDeep = pos.getY() < 0;
				counts.merge("wall", 1, Integer::sum);
				counts.merge(name, 1, Integer::sum);

				if (state.is(ConventionalBlockTags.ORES)) {
					if (BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().startsWith("deepslate") != isDeep) {
						problems.add("the wrong ore at " + pos.toShortString());
					}
				} else if (!STONES.contains(state.getBlock()) && !state.is(isDeep ? Blocks.COBBLED_DEEPSLATE : Blocks.COBBLESTONE)) {
					problems.add(name + " in the wall at " + pos.toShortString());
				}

				if (name.equals("diamond_ore")) {
					diamonds.add(pos);
				}

				// So the wall is one block thick.
				if (Direction.stream().noneMatch(side -> colory.isHollow(pos.relative(side)))) {
					problems.add("a second layer at " + pos.toShortString());
				}

				if (!colory.isHollow(pos.below()) && !level.getBlockState(pos.below()).isSolidRender()) {
					problems.add("nothing below " + pos.toShortString());
				}
			} else if (colory.isPart(pos) && colory.isHollow(pos.above()) && !FLOOR.contains(state.getBlock()) && !state.is(isDeep(pos) ? Blocks.COBBLED_DEEPSLATE : Blocks.COBBLESTONE)) {
				problems.add(name + " in the floor at " + pos.toShortString());
			}

			if (colory.isPart(pos) && state.is(Blocks.GRAVEL) && level.getBlockState(pos.below()).isAir()) {
				problems.add("gravel falls at " + pos.toShortString());
			}

			if (!state.isAir() && state.getFluidState().isEmpty() && !state.canSurvive(level, pos)) {
				problems.add(name + " without anything to hold on to at " + pos.toShortString());
			}
		}

		Report report = new Report(colory, counts, wide(level, colory), (int) free(level, front(colory, 6.5, 0.0, 3.0), colory.way()), high(level, colory), walk(level, colory), front(level, colory), inside(level, colory), problems);
		check(report.ores() >= 36 && report.ores() <= 44, report.ores() + " ores", problems);
		check(diamonds.size() == 1 || diamonds.size() == 2, diamonds.size() + " diamonds", problems);
		check(report.count("emerald_ore") <= 2, report.count("emerald_ore") + " emeralds", problems);
		check(2 * report.count("smooth_basalt") > report.count("wall") - report.ores(), "too little basalt", problems);
		check(diamonds.stream().anyMatch(ore -> isSeen(level, colory, ore)), "nobody sees a diamond", problems);
		return report;
	}

	/** What stands in the way right before its wall. */
	private static Map<String, Integer> front(ServerLevel level, ColoryPiece colory) {
		Map<String, Integer> front = new TreeMap<>();

		for (double deep = 7.0; deep <= 14.0; deep++) {
			for (double aside = -4.0; aside <= 4.0; aside++) {
				for (double up = 1.0; up <= 4.0; up++) {
					BlockPos pos = BlockPos.containing(front(colory, deep, aside, up));
					BlockState state = level.getBlockState(pos);

					if (!colory.isPart(pos) && !state.getCollisionShape(level, pos).isEmpty()) {
						front.merge(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(), 1, Integer::sum);
					}
				}
			}
		}

		return front;
	}

	private static boolean isDeep(BlockPos pos) {
		return pos.getY() < 0;
	}

	private static void check(boolean isRight, String problem, Collection<String> problems) {
		if (!isRight) {
			problems.add(problem);
		}
	}

	private static boolean isBesideWall(ColoryPiece colory, BlockPos pos) {
		return BlockPos.betweenClosedStream(pos.offset(-2, -2, -2), pos.offset(2, 2, 2)).anyMatch(near -> colory.isPart(near) && near.getY() >= colory.middle().getY());
	}

	/** Whether somebody who walks around in front of it sees this block. */
	static boolean isSeen(ServerLevel level, ColoryPiece colory, BlockPos block) {
		for (int deep = 8; deep <= 14; deep++) {
			for (int aside = -6; aside <= 6; aside += 2) {
				BlockPos floor = floor(level, front(colory, deep, aside, 0.0));

				if (floor != null && look(level, Vec3.atBottomCenterOf(floor).add(0.0, EYES, 0.0), Vec3.atCenterOf(block)).getBlockPos().equals(block)) {
					return true;
				}
			}
		}

		return false;
	}

	private static int wide(ServerLevel level, ColoryPiece colory) {
		Vec3 middle = front(colory, 12.0, 0.0, 3.0);
		Vec3 side = new Vec3(-colory.way().z, 0.0, colory.way().x);
		return (int) (free(level, middle, side) + free(level, middle, side.reverse()));
	}

	private static int high(ServerLevel level, ColoryPiece colory) {
		Vec3 middle = front(colory, 12.0, 0.0, 3.0);
		return (int) (free(level, middle, new Vec3(0.0, 1.0, 0.0)) + free(level, middle, new Vec3(0.0, -1.0, 0.0)));
	}

	/** To how many places of the floor in front one comes that is right before its wall. */
	static int walk(ServerLevel level, ColoryPiece colory) {
		BlockPos start = floor(level, front(colory, 7.5, 0.0, 0.0));
		return start == null ? 0 : Caves.walk(level, start, colory.getBoundingBox().inflatedBy(16), 1).size();
	}

	private static List<String> inside(ServerLevel level, ColoryPiece colory) {
		List<String> all = new ArrayList<>();
		gremlins(level, colory).forEach(gremlin -> all.add((gremlin.isDeepslate() ? "deep " : "") + gremlin.ore.id() + (gremlin.isInWall() ? " in the wall" : "")));
		jocks(level, colory).forEach(jock -> all.add((jock.isDeepslate() ? "deep " : "") + (jock.isResting() ? "resting " : "angry ") + "jock" + (jock.isInWall() ? " in the wall" : "")));
		return all.stream().sorted().toList();
	}

	/** What is wrong with those who live there, if they were never disturbed. */
	static List<String> wrongInside(ServerLevel level, ColoryPiece colory, boolean isPeaceful) {
		List<OreJock> jocks = jocks(level, colory);
		List<Gremlin> gremlins = gremlins(level, colory);
		List<String> problems = new ArrayList<>();
		boolean isDeep = isDeep(colory.middle());
		check(jocks.size() == (isPeaceful ? 0 : 1) && jocks.stream().allMatch(jock -> jock.isResting() && jock.isPersistenceRequired() && jock.isDeepslate() == isDeep && !jock.isInWall() && jock.getHealth() == jock.getMaxHealth()), "jocks " + jocks, problems);
		check(gremlins.size() == 3 && gremlins.stream().map(gremlin -> gremlin.ore).distinct().count() == 3
				&& gremlins.stream().allMatch(gremlin -> gremlin.isPersistenceRequired() && gremlin.isDeepslate() == isDeep && !gremlin.isInWall() && gremlin.getHealth() == gremlin.getMaxHealth()), "gremlins " + gremlins, problems);
		return problems;
	}

	/** How many milliseconds all its chunks take, of one that is there already. Only for that, because there are more mobs in it afterwards. */
	static double buildAgain(ServerLevel level, ColoryPiece colory, int radius) {
		StructureStart start = in(Caves.world(level), radius).starts().stream().filter(one -> ColoryPiece.of(one).middle().equals(colory.middle())).findFirst().orElseThrow();
		BoundingBox box = start.getBoundingBox();
		Caves.load(level, box.inflatedBy(16));
		long time = System.nanoTime();
		ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).forEach(chunk -> start.placeInChunk(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(),
				new BoundingBox(chunk.getMinBlockX(), level.getMinY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxY(), chunk.getMaxBlockZ()), chunk));
		return (System.nanoTime() - time) / 1e6;
	}

	/** How many ores of each kind are in 10000 blocks of this box. */
	static Map<String, Integer> ores(ServerLevel level, BoundingBox box) {
		Map<String, Integer> counts = new TreeMap<>();

		for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState state = level.getBlockState(pos);

			if (state.is(ConventionalBlockTags.ORES)) {
				counts.merge(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().replace("deepslate_", ""), 1, Integer::sum);
			}
		}

		long all = (long) box.getXSpan() * box.getYSpan() * box.getZSpan();
		counts.replaceAll((name, count) -> (int) Math.round(10000.0 * count / all));
		return counts;
	}

	/** Whether air leads from the inside to somewhere else. */
	static boolean isOpen(ServerLevel level, ColoryPiece colory) {
		Set<BlockPos> air = new HashSet<>(Set.of(colory.middle()));
		ArrayDeque<BlockPos> waiting = new ArrayDeque<>(air);

		while (!waiting.isEmpty()) {
			BlockPos pos = waiting.poll();

			if (!colory.isHollow(pos)) {
				return true;
			}

			Direction.stream().map(pos::relative).filter(next -> !level.getBlockState(next).isSolidRender() && air.add(next)).forEach(waiting::add);
		}

		return false;
	}
}
