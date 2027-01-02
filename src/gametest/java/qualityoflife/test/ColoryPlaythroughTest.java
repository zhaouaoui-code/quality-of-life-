package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;

import qualityoflife.colory.ColoryCheck;
import qualityoflife.colory.ColoryPiece;
import qualityoflife.colory.ColoryTimes;
import qualityoflife.ferrite.FerriteCavePiece;

/** Looks for Colories in real worlds, and at what has become of them there: how many there are and where, whether they are whole, who lives in them, and how one gets there. */
public class ColoryPlaythroughTest extends Playthrough {
	private static final List<String> SEEDS = List.of("42", "jocks");
	/** In squares in which the game asks for one. */
	private static final int RADIUS = 6;
	/** The server must not think for too long at once. */
	private static final int VISITS = 24;
	private List<ColoryPiece> colories = List.of();
	private final Set<String> problems = new HashSet<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"colory".equals(System.getenv("PLAYTHROUGH_PART"))) {
			return;
		}

		this.context = context;

		if (isOnlyTimes()) {
			measureTimes();
			return;
		}

		step("the films", () -> new ColoryFilms().runTest(context));

		for (String seed : SEEDS) {
			TestWorldSave save;

			try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
				settings.setSeed(seed);
				settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
				settings.setDifficulty(Difficulty.NORMAL);
				settings.setAllowCommands(true);
			}).create()) {
				this.world = singleplayer;
				save = singleplayer.getWorldSave();
				context.getInput().resizeWindow(1280, 720);
				context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
				context.waitTicks(60);
				step("as the game asks in " + seed, this::compare);
				step("where they are in " + seed, this::find);
				step("other structures in " + seed, this::checkStructures);
				step("blocks in " + seed, this::visit);
				step("ferrite caves in " + seed, () -> visitFerriteCaves(seed));
				step("arriving in " + seed, () -> arrive(seed));
				step("locate in " + seed, this::locate);
				step("searching in " + seed, () -> search(seed));
				step("pictures in " + seed, () -> photographSome(seed));
				step("the time in " + seed, this::measure);
				step("leaving and coming back in " + seed, this::leave);
			}

			try (TestSingleplayerContext singleplayer = save.open()) {
				this.world = singleplayer;
				step("the next day in " + seed, this::comeBack);
			}
		}

		finish();
	}

	/** While the search is made faster. */
	private static boolean isOnlyTimes() {
		try {
			return java.nio.file.Files.readString(java.nio.file.Path.of(System.getenv("GITHUB_EVENT_PATH"))).contains("[only times]");
		} catch (java.io.IOException problem) {
			throw new java.io.UncheckedIOException(problem);
		}
	}

	private void measureTimes() {
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			this.world = singleplayer;
			context.waitTicks(100);
			step("old filter", () -> server(ColoryPlaythroughTest::tryOldFilter));

			for (var kind : List.of(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.AMPLIFIED, net.minecraft.world.level.levelgen.NoiseGeneratorSettings.LARGE_BIOMES)) {
				ColoryTimes times = onServer(ColoryTimes::new);
				System.out.println("PLAYTHROUGH measured: now " + kind.identifier());

				for (long seed : new long[] {1, 42, 7}) {
					step("times in " + seed + kind.identifier(), () -> server(level -> times.run((net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator) Structures.World.of(level, kind, Structures.World.overworld(level, seed).generator().getBiomeSource(), seed).generator(), seed, 200)));
				}

				times.print();
			}
		}

		finish();
	}

	private static void tryOldFilter(ServerLevel level) {
		var biomes = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME);
		var savanna = biomes.getOrThrow(net.minecraft.world.level.biome.Biomes.SAVANNA);
		var plains = biomes.getOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS);
		var added = biomes.getOrThrow(net.minecraft.world.level.biome.Biomes.BASALT_DELTAS);

		for (var mod : List.of(added, savanna)) {
			Structures.World world = Structures.World.overworld(level, 1L);
			var source = world.generator().getBiomeSource();
			BiomeMod.change(source, mod == added ? List.of(added) : List.of(), (x, y, z, biome) -> Math.floorMod((x >> 8) + 2 * (z >> 8), 4) == 0 && biome == plains ? mod : biome);
			var climate = world.random().createClimateSampler(net.minecraft.world.level.levelgen.densityfunction.SamplerContext.EMPTY_UNCACHED);
			var resolver = source.createResolver(climate);
			HolderSet<net.minecraft.world.level.biome.Biome> right = HolderSet.direct(savanna, added);
			var old = new OldBiomeFilter(level.registryAccess(), source, climate, right);
			var now = new qualityoflife.building.BiomeFilter(level.registryAccess(), source, climate, right);
			Random random = new Random(1L);
			int all = 0;
			int oldWrong = 0;
			int nowWrong = 0;

			for (int i = 0; i < 20000; i++) {
				int x = random.nextInt(-100000, 100000);
				int z = random.nextInt(-100000, 100000);
				boolean isRight = right.contains(resolver.getNoiseBiome(x >> 2, 319 >> 2, z >> 2));
				all += isRight ? 1 : 0;
				oldWrong += old.isThere(x, 319, z) != isRight ? 1 : 0;
				nowWrong += now.isThere(x, 319, z) != isRight ? 1 : 0;
			}

			System.out.println("PLAYTHROUGH measured: a mod puts " + (mod == added ? "a new biome" : "savannas") + " where the list has plains: right at " + all + " of 20000 places, the old filter is wrong at " + oldWrong + ", the new one at " + nowWrong);
		}

		for (int i = 0; i < 12; i++) {
			Structures.World world = Structures.World.overworld(level, 100L + i);
			var climate = world.random().createClimateSampler(net.minecraft.world.level.levelgen.densityfunction.SamplerContext.EMPTY_UNCACHED);
			var groves = Structures.get(level, "ferrite_cave").value().biomes();
			long start = System.nanoTime();
			new qualityoflife.building.BiomeFilter(level.registryAccess(), world.generator().getBiomeSource(), climate, groves);
			long middle = System.nanoTime();
			new OldBiomeFilter(level.registryAccess(), world.generator().getBiomeSource(), climate, groves);
			System.out.println("PLAYTHROUGH measured: filter for new world " + i + ": " + (middle - start) / 1000 + " microseconds, the old one " + (System.nanoTime() - middle) / 1000);
		}
	}

	/** In new land the game asks for them by itself, without anybody having asked before. They are the ones that the search names. */
	private void compare() {
		List<ChunkPos> places = onServer(level -> IntStream.range(0, 36).mapToObj(i -> Colories.place(Caves.world(level), i % 6 - 3, i / 6 - 3)).toList());
		List<String> made = new ArrayList<>();
		places.forEach(chunk -> made.add(onServer(level -> Colories.describe(level, level.getChunk(chunk.x(), chunk.z(), ChunkStatus.STRUCTURE_STARTS).getStartForStructure(Structures.get(level, "colory").value())))));
		List<String> asked = onServer(level -> {
			Structures.World world = Colories.fresh(level);
			return places.parallelStream().map(chunk -> Colories.describe(level, Colories.at(world, chunk))).toList();
		});
		List<ChunkPos> wrong = IntStream.range(0, places.size()).filter(i -> !made.get(i).equals(asked.get(i))).mapToObj(places::get).toList();
		System.out.println("PLAYTHROUGH measured: in " + places.size() + " new chunks the game made " + made.stream().filter(one -> !one.equals("none")).count() + " Colories, and " + wrong.size() + " chunks differ from what the search says");
		check(wrong.isEmpty(), "The search says something else about " + wrong);
	}

	private void find() {
		Colories.Found found = onServer(level -> Colories.in(Caves.world(level), RADIUS));
		colories = found.starts().stream().map(ColoryPiece::of).sorted(Comparator.comparingDouble(colory -> colory.middle().distSqr(new BlockPos(0, 0, 0)))).toList();
		int side = 2 * RADIUS * onServer(level -> Structures.placement(level, "colories").spacing()) * 16;
		double nearest = colories.stream().flatMapToDouble(one -> colories.stream().filter(other -> other != one).mapToDouble(other -> Math.hypot(one.middle().getX() - other.middle().getX(), one.middle().getZ() - other.middle().getZ()))).min().orElse(0.0);
		double[] gaps = colories.stream().mapToDouble(one -> colories.stream().filter(other -> other != one).mapToDouble(other -> Math.hypot(one.middle().getX() - other.middle().getX(), one.middle().getZ() - other.middle().getZ())).min().orElse(0.0)).sorted().toArray();
		int each = (int) Math.sqrt((double) side * side / colories.size());
		System.out.println("PLAYTHROUGH measured: " + colories.size() + " of " + found.asked() + " in " + side + " x " + side + " blocks, one in " + each + " squared, the next one is "
				+ (int) gaps[gaps.length / 2] + " blocks away, at least " + (int) nearest + ", heights " + colories.stream().map(colory -> colory.middle().getY()).sorted().toList() + ", " + found.time() / 1000000 / found.asked() + " ms each with all processors");
		check(nearest >= 300.0, "Two are only " + nearest + " blocks apart");
		check(each >= 550 && each <= 680, "There is one in " + each + " x " + each + " blocks");
	}

	/** They notice everything else that the game builds around them, and none of it comes near them. */
	private void checkStructures() {
		Map<String, Integer> known = new TreeMap<>();

		for (int i = 0; i < 10; i++) {
			int number = i;
			problems.addAll(onServer(level -> ColoryCheck.findUnnoticed(level, Colories.place(Caves.world(level), number % 5 - 2, 2 * (number / 5) - 1), known)));
		}

		Map<String, List<Integer>> distances = new TreeMap<>();

		for (ColoryPiece colory : colories) {
			BoundingBox box = colory.getBoundingBox();
			BoundingBox around = box.encapsulate(new BoundingBox(BlockPos.containing(Colories.front(colory, 19.0, 0.0, 0.0))).inflatedBy(3));
			onServer(level -> ColoryCheck.findDistances(level, around, 16)).forEach((name, distance) -> {
				distances.computeIfAbsent(name, any -> new ArrayList<>()).add(distance);
				problems.addAll(distance < 4 ? List.of(name + " is " + distance + " blocks from the Colory at " + colory.middle().toShortString()) : List.of());
			});
		}

		distances.values().forEach(list -> list.sort(null));
		System.out.println("PLAYTHROUGH measured: the game started these pieces around 10 places, and all but " + problems.size() + " were noticed: " + known);
		System.out.println("PLAYTHROUGH measured: of " + colories.size() + " Colories these have another structure within 16 blocks, so many blocks away: " + distances);
		report();
	}

	private void visit() {
		List<Colories.Report> reports = new ArrayList<>();

		for (ColoryPiece colory : colories.stream().limit(VISITS).toList()) {
			long time = System.nanoTime();
			// As if somebody came there for the first time.
			command("forceload add " + (colory.middle().getX() - 24) + " " + (colory.middle().getZ() - 24) + " " + (colory.middle().getX() + 24) + " " + (colory.middle().getZ() + 24));
			context.waitTicks(20);
			Colories.Report report = onServer(level -> Colories.report(level, colory));
			System.out.println("PLAYTHROUGH measured: " + report + " after " + (System.nanoTime() - time) / 1000000 + " ms");
			reports.add(report);
			problems.addAll(report.problems());
			problems.addAll(report.walked() < 60 ? List.of("no room to walk at " + colory.middle().toShortString()) : List.of());
			problems.addAll(onServer(level -> Colories.wrongInside(level, colory, false)));
			problems.addAll(onServer(level -> Colories.isOpen(level, colory)) ? List.of("one is open") : List.of());
			command("forceload remove all");
		}

		Map<String, Integer> sums = new TreeMap<>();
		reports.forEach(report -> report.counts().forEach((name, count) -> sums.merge(name, count, Integer::sum)));
		System.out.println("PLAYTHROUGH measured: " + reports.size() + " of them have together " + sums + ", room wide/deep/high at least " + reports.stream().mapToInt(Colories.Report::wide).min().orElse(0) + "/"
				+ reports.stream().mapToInt(Colories.Report::deep).min().orElse(0) + "/" + reports.stream().mapToInt(Colories.Report::high).min().orElse(0));
		report();
	}

	private void report() {
		List<String> all = List.copyOf(problems);
		problems.clear();
		check(all.isEmpty(), all.size() + " problems: " + all.stream().limit(12).toList());
	}

	/** They are rare there, so the test also asks for some. */
	private void visitFerriteCaves(String seed) {
		int seen = 0;

		for (ColoryPiece colory : onServer(level -> Colories.inFerriteCaves(Caves.world(level), 600)).stream().limit(3).toList()) {
			goTo(Level.OVERWORLD, colory.middle().getX(), colory.middle().getY() + 3, colory.middle().getZ());
			lookInFerriteCave(colory, seed + "-" + seen++);
		}

		for (FerriteCavePiece cave : onServer(level -> Caves.in(Caves.world(level), 0, 0, 300)).stream().map(FerriteCavePiece::of).filter(cave -> !Caves.size(cave).equals("small")).limit(8).toList()) {
			StructureStart start = onServer(level -> Colories.at(Caves.world(level), ChunkPos.containing(cave.room())));

			if (start.isValid() && Colories.isIn(cave, ColoryPiece.of(start))) {
				ColoryPiece colory = ColoryPiece.of(start);
				goTo(Level.OVERWORLD, colory.middle().getX(), colory.middle().getY() + 3, colory.middle().getZ());
				server(level -> Structures.place(level, start, 1));
				lookInFerriteCave(colory, seed + "-" + seen++);
			}
		}

		System.out.println("PLAYTHROUGH measured: " + seen + " Colories in ferrite caves");
		report();
	}

	private void lookInFerriteCave(ColoryPiece colory, String name) {
		context.waitTicks(20);
		Colories.Report report = onServer(level -> Colories.report(level, colory));
		System.out.println("PLAYTHROUGH measured: in a ferrite cave " + report);
		problems.addAll(report.problems());
		problems.addAll(onServer(level -> Colories.wrongInside(level, colory, false)));
		server(level -> player().addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20000, 0, false, false)));
		view(colory, Colories.front(colory, 13.0, 3.0, 4.0), Colories.front(colory, 0.0, 0.0, 2.0));
		photograph("colory-in-ferrite-" + name);
	}

	private void arrive(String seed) {
		for (int i = 0; i < 8; i++) {
			double angle = i * 2.4;
			double far = 300.0 * i;
			goTo(Level.OVERWORLD, Math.cos(angle) * far, 200.0, Math.sin(angle) * far);
			server(level -> player().setGameMode(GameType.CREATIVE));
			long time = System.nanoTime();
			command("execute as @p at @s run teleport colory");
			long taken = (System.nanoTime() - time) / 1000000;
			context.waitTicks(5);
			String answer = onServer(level -> {
				Vec3 feet = player().position();
				ColoryPiece colory = colories.stream().min(Comparator.comparingDouble(one -> one.middle().distToCenterSqr(feet))).orElseThrow();
				double far1 = feet.subtract(Vec3.atBottomCenterOf(colory.middle())).horizontalDistance();
				boolean isGood = far1 > 9.5 && far1 < 15.5 && player().hasEffect(MobEffects.NIGHT_VISION) && !level.containsAnyLiquid(player().getBoundingBox()) && level.noCollision(player()) && !colory.isHollow(player().blockPosition())
						&& Colories.look(level, player().getEyePosition(), Colories.front(colory, 7.0, 0.0, 2.0)).getLocation().distanceTo(Colories.front(colory, 7.0, 0.0, 2.0)) < 1.0;
				problems.addAll(isGood ? List.of() : List.of("arrived at " + feet + " for " + colory.middle().toShortString()));
				return "came to " + feet + ", " + (int) far1 + " blocks from the middle of the Colory at " + colory.middle().toShortString() + (isGood ? "" : " WRONG");
			});
			System.out.println("PLAYTHROUGH measured: in " + seed + " from " + (int) far + " blocks away the player " + answer + " after " + taken + " ms");

			if (i % 3 == 0) {
				photograph("colory-arrival-" + seed + "-" + i);
			}
		}

		report();
	}

	/** What the command of the game says. */
	private void locate() {
		for (int i = 0; i < 6; i++) {
			BlockPos from = new BlockPos(700 * (i % 3 - 1), 70, 900 * (i % 2) - 450);
			long time = System.nanoTime();
			BlockPos found = onServer(level -> level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(Structures.get(level, "colory")), from, 100, false).getFirst());
			long taken = (System.nanoTime() - time) / 1000000;
			ColoryPiece colory = colories.stream().min(Comparator.comparingDouble(one -> one.middle().distSqr(found.atY(one.middle().getY())))).orElseThrow();
			System.out.println("PLAYTHROUGH measured: locate from " + from.toShortString() + " says " + found.toShortString() + " for the Colory at " + colory.middle().toShortString() + " after " + taken + " ms");
			check(found.getX() == colory.middle().getX() && found.getZ() == colory.middle().getZ(), "It says another place");
		}
	}

	/** From anywhere, each time as if the world had just been opened. */
	private void search(String seed) {
		Random random = new Random(seed.hashCode());
		List<Colories.Search> searches = new ArrayList<>();

		for (int i = 0; i < 30; i++) {
			BlockPos from = new BlockPos(random.nextInt(-20000, 20000), 70, random.nextInt(-20000, 20000));
			Colories.Search search = onServer(level -> Colories.search(Colories.fresh(level), from, chunk -> null));
			searches.add(search);
			check(search.start() != null, "The command finds none from " + from.toShortString());
			check(onServer(level -> Colories.describe(level, search.start()).equals(Colories.describe(level, Colories.at(Caves.world(level), search.start().getChunkPos())))), "The one from " + from.toShortString() + " is another one");
		}

		System.out.println("PLAYTHROUGH measured: the command found one from " + searches.size() + " places. It worked out " + searches.stream().map(search -> search.times().size()).sorted().toList()
				+ " chunks for that, which took " + searches.stream().map(Colories.Search::time).sorted().toList() + " ms");
	}

	/** From the cave, from above, and from inside. */
	private void photographSome(String seed) {
		for (int i = 0; i < 4; i++) {
			ColoryPiece colory = colories.get(i + 1);
			goTo(Level.OVERWORLD, colory.middle().getX(), colory.middle().getY() + 3, colory.middle().getZ());
			server(level -> player().addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20000, 0, false, false)));
			String name = "colory-" + seed + "-" + i;
			view(colory, Colories.front(colory, 12.0, 4.0, 3.0), Colories.front(colory, 0.0, 0.0, 2.0));
			photograph(name + "-near");
			view(colory, Colories.front(colory, 17.0, -6.0, 7.0), Colories.front(colory, 2.0, 0.0, 1.0));
			photograph(name + "-far");
			command("tick freeze");
			Vec3[] inside = onServer(level -> bestInside(level, colory));
			view(colory, inside[0], inside[1]);
			photograph(name + "-inside");
			command("tick unfreeze");
		}
	}

	/** Puts the eyes there, or as near as they can be to that place without being in the rock. */
	private void view(ColoryPiece colory, Vec3 eyes, Vec3 target) {
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			Vec3 front = Colories.front(colory, 7.0, 0.0, 2.5);
			Vec3 open = colory.isHollow(BlockPos.containing(eyes)) ? eyes : Colories.look(level, front, eyes).getLocation().lerp(front, 0.25);
			player().teleportTo(open.x, open.y - Colories.EYES, open.z);
		});
		context.waitTicks(5);
		lookAt(target);
		context.waitTicks(3);
	}

	/** From where one sees most of those who live there at once, and where one looks for that. */
	static Vec3[] bestInside(ServerLevel level, ColoryPiece colory) {
		List<Vec3> all = new ArrayList<>();

		for (Mob mob : Colories.all(level, colory)) {
			Vec3 middle = mob.getBoundingBox().getCenter();
			double half = mob.getBbWidth() / 2.0;
			all.addAll(List.of(middle.add(half, 0.0, half), middle.add(-half, 0.0, -half), middle.add(half, 0.0, -half), middle.add(-half, 0.0, half)));
		}

		Vec3 best = Vec3.atCenterOf(colory.middle());
		Vec3 target = best;
		double most = -Double.MAX_VALUE;

		for (BlockPos pos : BlockPos.betweenClosed(colory.middle().offset(-6, 1, -6), colory.middle().offset(6, 4, 6))) {
			Vec3 eyes = Vec3.atCenterOf(pos);

			if (!colory.isHollow(pos) || all.isEmpty()) {
				continue;
			}

			// In the middle between those that are furthest apart.
			List<Vec3> ways = all.stream().map(one -> one.subtract(eyes).normalize()).toList();
			Vec3 ahead = ways.stream().reduce(Vec3.ZERO, Vec3::add).normalize();
			double widest = ways.stream().mapToDouble(way -> way.dot(ahead)).min().orElseThrow();
			double nearest = all.stream().mapToDouble(eyes::distanceTo).min().orElseThrow();
			long seen = all.stream().filter(one -> Colories.look(level, eyes, one).getLocation().distanceTo(one) < 0.01).count();
			// Nothing of the wall right before the eyes.
			Vec3 side = ahead.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
			Vec3 up = side.cross(ahead);
			double open = IntStream.range(0, 15).mapToObj(i -> ahead.add(side.scale((i % 5 - 2) * 0.6)).add(up.scale((i / 5 - 1) * 0.7)).normalize()).mapToDouble(way -> Colories.look(level, eyes, eyes.add(way.scale(3.0))).getLocation().distanceTo(eyes)).min().orElseThrow();
			double good = 0.5 * seen + 4.0 * Math.min(widest, 0.8) + Math.min(nearest, 2.5) + 2.0 * Math.min(open, 1.5);

			if (good > most) {
				most = good;
				best = eyes;
				target = eyes.add(ahead.scale(4.0));
			}
		}

		return new Vec3[] {best, target};
	}

	/** Whether all who live there are in the picture, with nothing in between. */
	static boolean seesAll(ServerLevel level, ColoryPiece colory, Vec3[] inside) {
		Vec3 ahead = inside[1].subtract(inside[0]).normalize();
		return Colories.all(level, colory).stream().allMatch(mob -> {
			Vec3 middle = mob.getBoundingBox().getCenter();
			return middle.subtract(inside[0]).normalize().dot(ahead) > 0.85 && Colories.look(level, inside[0], middle).getLocation().distanceTo(middle) < 0.01
					&& Colories.all(level, colory).stream().noneMatch(other -> other != mob && other.getBoundingBox().inflate(0.2).clip(inside[0], middle).isPresent());
		});
	}

	/** How long the game takes for new land, and how much of that is for them. */
	private void measure() {
		Colories.Found found = onServer(level -> Colories.far(Caves.world(level), 12));
		int chunks = onServer(level -> Structures.placement(level, "colories").spacing());
		double search = found.time() / 1e6 / found.asked() / chunks / chunks;
		long time = onServer(level -> {
			long start = System.nanoTime();
			ChunkPos.rangeClosed(new ChunkPos(-400, 400), 8).forEach(chunk -> level.getChunk(chunk.x(), chunk.z()));
			return System.nanoTime() - start;
		});
		double build = onServer(level -> Colories.buildAgain(level, colories.getLast(), RADIUS)) / chunks / chunks;
		System.out.println("PLAYTHROUGH measured: " + found.time() / 1000000 / found.asked() + " ms to look for one, which is %.2f ms for each chunk, and %.3f ms to build it, of %.1f ms that a chunk takes".formatted(search, build, time / 1e6 / 289.0));

		for (int y : new int[] {-58, -20, 15}) {
			System.out.println("PLAYTHROUGH measured: 10000 blocks between the heights " + y + " and " + (y + 5) + " have " + onServer(level -> Colories.ores(level, new BoundingBox(-400 * 16 - 100, y, 400 * 16 - 100, -400 * 16 + 100, y + 5, 400 * 16 + 100))));
		}
	}

	/** Nobody is there for a while, and then somebody comes near, goes away and comes back. */
	private void leave() {
		for (ColoryPiece colory : colories.stream().limit(1).toList()) {
			BlockPos middle = colory.middle();
			goTo(Level.OVERWORLD, middle.getX() + 200.0, 150.0, middle.getZ());
			context.waitTicks(200);

			for (double far : new double[] {60.0, 200.0, 100.0, 14.0}) {
				goTo(Level.OVERWORLD, middle.getX() + far, middle.getY() + far / 4.0, middle.getZ());
				context.waitTicks(200);
			}

			problems.addAll(onServer(level -> Colories.wrongInside(level, colory, false)));
		}

		report();
		ColoryPiece last = colories.getFirst();
		goTo(Level.OVERWORLD, last.middle().getX() + 9, last.middle().getY() + 3, last.middle().getZ());
	}

	private void comeBack() {
		ColoryPiece first = colories.getFirst();
		goTo(Level.OVERWORLD, first.middle().getX() + 20.0, first.middle().getY(), first.middle().getZ());

		// A whole day, in which nobody is near enough to keep them there.
		for (int hour = 0; hour < 24; hour++) {
			server(level -> {
				player().teleportTo(first.middle().getX() + 300.0, 200.0, first.middle().getZ());

				for (int tick = 0; tick < 1000; tick++) {
					Colories.all(level, first).forEach(mob -> {
						mob.checkDespawn();
						mob.tick();
					});
				}

				player().teleportTo(first.middle().getX() + 20.0, first.middle().getY(), first.middle().getZ());
			});
		}

		problems.addAll(onServer(level -> Colories.wrongInside(level, first, false)));

		for (ColoryPiece colory : colories.stream().skip(1).limit(8).toList()) {
			goTo(Level.OVERWORLD, colory.middle().getX() + 20.0, colory.middle().getY(), colory.middle().getZ());
			problems.addAll(onServer(level -> Colories.wrongInside(level, colory, false)));
		}

		report();
	}
}
