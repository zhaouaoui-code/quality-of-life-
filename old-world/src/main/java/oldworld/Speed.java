package oldworld;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;

/** How long both versions take for the same work: making land, and keeping the world going. */
final class Speed {
	private static final String TIMES = "times.txt";
	private static final String SITES = "sites.txt";
	/** Two places for each kind of building or cave that only the new version has. */
	private static final String BUILDINGS = "buildings.txt";
	private static final int LAND_RADIUS = 9;
	private static final int SEARCH = 6400;
	/** Single chunks are made in a row of this length, in so many rows. */
	private static final int ROW = 20;
	private static final int ROWS = 5;
	private static final BlockPos MIDDLE = new BlockPos(0, 64, 0);
	/** So many chunks away from the middle of other land. */
	private static final int WALK_START = LAND_RADIUS + 14;
	/** Behind the name of land in which the chunks are made one by one. */
	private static final String WALK = "_walk";
	/** In blocks. Land that is measured is at least so far away from other land that is measured. */
	private static final int FAR = 1200;
	/** To finish a chunk, the game begins with the chunks around it. */
	private static final int TOUCHED_AROUND = 10;
	/** Land that is at least begun. Measured again it would only be read. */
	private static final Set<ChunkPos> TOUCHED = new HashSet<>();
	/** As in server.properties. In all chunks that are at most so far away from a player, creatures move and plants grow. */
	private static final int VIEW = 8;
	/** These don't tick without the land around them. */
	private static final int LOADED = VIEW + 2;
	/** For so long the world goes on around each site before it is saved. Until then creatures have come. */
	private static final int SETTLING_TICKS = 1500;
	private static final int WARM_UP_TICKS = 200;
	private static final int TICKS = 1000;
	private static final int TEN = 10;
	private static final int LEFT_CHUNKS = 100;

	/** Where somebody stands. */
	private record Site(String name, double x, double y, double z) {
		static Site parse(String line) {
			String[] words = line.split(" ");
			return new Site(words[0], Double.parseDouble(words[1]), Double.parseDouble(words[2]), Double.parseDouble(words[3]));
		}

		@Override
		public String toString() {
			return this.name + " " + this.x + " " + this.y + " " + this.z;
		}
	}

	private Speed() {
	}

	private static String version() {
		String name = System.getProperty("oldworld.name");
		return name != null ? name : FabricLoader.getInstance().getModContainer(Goods.MOD).orElseThrow().getMetadata().getVersion().getFriendlyString();
	}

	/** One line for each thing that was measured. They are put together when all servers are done. */
	private static void write(String what, String where, double value) {
		try {
			Files.writeString(OldWorld.FILES.resolve(TIMES), String.format(Locale.ROOT, "%s %s %s %.3f%n", version(), what, where, value), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	/** From when until when something was measured, for who looks at what the server did meanwhile. */
	private static void writeSpan(String name, long start) {
		try {
			Files.writeString(OldWorld.FILES.resolve("spans.txt"), name + " " + start + " " + System.currentTimeMillis() + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	private static BlockPos find(ServerLevel level, BlockPos around, Predicate<Holder<Biome>> isRight) {
		return level.findClosestBiome3d(isRight, around, SEARCH, 32, 64).getFirst();
	}

	static void land(MinecraftServer server, Steps steps) {
		ServerLevel level = server.overworld();
		steps.then("what there is", () -> Report.note("structures of the mod in this world: " + level.getChunkSource().getGeneratorState().possibleStructureSets().stream()
				.flatMap(set -> set.value().structures().stream()).map(entry -> entry.structure().unwrapKey().orElseThrow().identifier()).filter(Goods::isOurs).map(Identifier::getPath).sorted().toList()));
		// The first chunks are always slow.
		steps.then("warm up", () -> Land.hold(level, Land.Place.around("warm", "overworld", new ChunkPos(-400, -400), LAND_RADIUS).chunks()));
		land(steps, level, "cherry_grove", biome -> biome.is(Biomes.CHERRY_GROVE));
		land(steps, level, "savanna", biome -> biome.is(BiomeTags.IS_SAVANNA));
		land(steps, level, "plains", biome -> biome.is(Biomes.PLAINS));
		land(steps, level, "ocean", biome -> biome.is(BiomeTags.IS_OCEAN));

		// The same land is made by both versions, and only the new one puts something into it.
		for (Site site : read(BUILDINGS)) {
			ChunkPos middle = ChunkPos.containing(BlockPos.containing(site.x, site.y, site.z));

			if (site.name.endsWith(WALK)) {
				steps.then("walk through " + site.name, () -> oneByOne(level, site.name, middle.x() - ROW / 2, middle.z() - ROWS / 2));
			} else {
				steps.then("land " + site.name, () -> atOnce(level, site.name, middle));
			}
		}
	}

	private static void land(Steps steps, ServerLevel level, String name, Predicate<Holder<Biome>> isRight) {
		steps.then("land " + name, () -> {
			// The buildings are looked for in the other direction.
			ChunkPos middle = Stream.iterate(0, i -> i - 1).map(i -> ChunkPos.containing(find(level, MIDDLE.offset(i * FAR, 0, 0), isRight)))
					.filter(pos -> Collections.disjoint(new Land.Place(name, "overworld", pos.x() - LAND_RADIUS, pos.z() - LAND_RADIUS, pos.x() + WALK_START + ROW, pos.z() + LAND_RADIUS).chunks(), TOUCHED))
					.findFirst().orElseThrow();
			atOnce(level, name, middle);
			oneByOne(level, name + WALK, middle.x() + WALK_START, middle.z() - ROWS / 2);
		});
	}

	private static void atOnce(ServerLevel level, String name, ChunkPos middle) {
		Land.Place place = Land.Place.around(name, "overworld", middle, LAND_RADIUS);
		long date = System.currentTimeMillis();
		long start = System.nanoTime();
		Land.hold(level, place.chunks());
		write("land", name, (System.nanoTime() - start) / 1.0E6);
		writeSpan(name, date);
		reportLand(level, place);
		Land.release(level, place.chunks());
	}

	/** As if somebody walked there: one chunk after the other. */
	private static void oneByOne(ServerLevel level, String name, int minX, int minZ) {
		double[] times = new double[ROW * ROWS];
		long date = System.currentTimeMillis();

		for (int i = 0; i < times.length; i++) {
			long before = System.nanoTime();
			level.getChunk(minX + i % ROW, minZ + i / ROW);
			times[i] = (System.nanoTime() - before) / 1.0E6;
		}

		write("one_by_one", name, Arrays.stream(times).sum());
		writeSpan(name, date);
		Arrays.sort(times);
		write("slowest_chunk", name, times[times.length - 1]);
		write("tenth_slowest_chunk", name, times[times.length - 10]);
		reportLand(level, new Land.Place(name, "overworld", minX, minZ, minX + ROW - 1, minZ + ROWS - 1));
	}

	/** Which buildings and caves of the mod reach into the land that was measured, and what of them is there. */
	private static void reportLand(ServerLevel level, Land.Place place) {
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Set<ChunkPos> chunks = place.chunks();
		Set<String> starts = new TreeSet<>();
		Map<String, Integer> blocks = new TreeMap<>();

		for (ChunkPos pos : chunks) {
			LevelChunk chunk = level.getChunk(pos.x(), pos.z());
			chunk.getAllReferences().forEach((structure, references) -> {
				if (Goods.isOurs(structures.getKey(structure))) {
					references.forEach(start -> starts.add(structures.getKey(structure).getPath() + " at " + describe(level, chunks, Borders.start(level, ChunkPos.unpack(start), structure))));
				}
			});
			Borders.count(chunk).forEach((block, count) -> blocks.merge(block, count, Integer::sum));
		}

		Report.note("in the measured land \"" + place.name() + "\" (" + chunks.size() + " chunks) with version " + version() + ": " + starts + ", blocks of the mod: " + blocks);
		Report.check(Collections.disjoint(chunks, TOUCHED), "nobody has been in \"" + place.name() + "\" before", "some of it was already there");
		TOUCHED.addAll(place.bigger(TOUCHED_AROUND));
	}

	/** The walls of a Colory are smooth basalt, which the game has as well. */
	private static String describe(ServerLevel level, Set<ChunkPos> chunks, StructureStart start) {
		BoundingBox box = start.getBoundingBox();
		long count = BlockPos.betweenClosedStream(box).filter(pos -> chunks.contains(ChunkPos.containing(pos))).map(level::getBlockState)
				.filter(state -> state.is(Blocks.SMOOTH_BASALT) || Goods.isOurs(BuiltInRegistries.BLOCK.getKey(state.getBlock()))).count();
		return box.getCenter().toShortString() + " with " + count + " blocks";
	}

	/** Where somebody may live, and where the new version has something new. Both versions then stand at the same places. */
	static void findSites(MinecraftServer server, Steps steps) {
		ServerLevel level = server.overworld();
		steps.then("sites", () -> {
			List<Site> sites = new ArrayList<>();
			List<Site> buildings = new ArrayList<>();
			sites.add(site(level, "village", level.findNearestMapStructure(HolderSet.direct(server.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_PLAINS)), BlockPos.ZERO, 100, false)));
			sites.add(site(level, "plains", find(level, MIDDLE, biome -> biome.is(Biomes.PLAINS))));
			sites.add(site(level, "ocean", find(level, MIDDLE, biome -> biome.is(BiomeTags.IS_OCEAN))));
			sites.add(site(level, "jungle", find(level, MIDDLE, biome -> biome.is(BiomeTags.IS_JUNGLE))));
			sites.add(site(level, "savanna", find(level, MIDDLE, biome -> biome.is(BiomeTags.IS_SAVANNA))));
			sites.add(site(level, "cherry_grove", find(level, MIDDLE, biome -> biome.is(Biomes.CHERRY_GROVE))));
			sites.add(new Site("deep_cave", 8.5, -40.0, 8.5));

			server.registryAccess().lookupOrThrow(Registries.STRUCTURE).listElements().filter(structure -> Goods.isOurs(structure.key().identifier())).forEach(structure -> {
				String name = structure.key().identifier().getPath();
				BlockPos middle = findMiddle(level, structure, BlockPos.ZERO);
				sites.add(new Site(name, middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5));

				if (!name.equals("mushroom_hut")) {
					for (String building : List.of(name, name + WALK)) {
						Site place = Stream.iterate(1, i -> i + 1).map(i -> findMiddle(level, structure, new BlockPos(i * FAR, 0, 0))).map(pos -> new Site(building, pos.getX(), pos.getY(), pos.getZ()))
								.filter(site -> Stream.concat(sites.stream(), buildings.stream()).allMatch(other -> Math.max(Math.abs(site.x - other.x), Math.abs(site.z - other.z)) > FAR)).findFirst().orElseThrow();
						buildings.add(place);
					}
				}
			});
			write(SITES, sites);
			write(BUILDINGS, buildings);
		});
	}

	private static BlockPos findMiddle(ServerLevel level, Holder<Structure> structure, BlockPos around) {
		return Borders.startAround(level, level.findNearestMapStructure(HolderSet.direct(structure), around, 100, false), structure.value()).getBoundingBox().getCenter();
	}

	private static List<Site> read(String file) {
		try {
			return Files.readAllLines(OldWorld.FILES.resolve(file)).stream().map(Site::parse).toList();
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	private static void write(String file, List<Site> sites) {
		try {
			Files.write(OldWorld.FILES.resolve(file), sites.stream().map(Site::toString).toList());
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	private static Site site(ServerLevel level, String name, BlockPos pos) {
		level.getChunk(pos);
		return new Site(name, pos.getX() + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) + 1.0, pos.getZ() + 0.5);
	}

	/** Makes the land around all sites and lets creatures come. It is saved like that, so that what is measured later begins with the same land and the same creatures. */
	static void settle(MinecraftServer server, Steps steps) {
		for (Site site : read(SITES)) {
			stay(server, steps, site.name, List.of(site), () -> sprint(steps, server, SETTLING_TICKS, 0));
		}
	}

	/** One player at a time at each site, and then ten at once. */
	static void ticks(MinecraftServer server, Steps steps) {
		List<Site> sites = read(SITES);
		TickTimes times = new TickTimes();
		// The first one is always slow.
		stay(server, steps, "warm up", List.of(sites.getFirst()), () -> sprint(steps, server, TICKS, 0));

		for (Site site : sites) {
			stay(server, steps, site.name, List.of(site), () -> measure(steps, server, times, site.name));
		}

		// To see how much of a difference only comes from being the first.
		stay(server, steps, sites.getFirst().name + " again", List.of(sites.getFirst()), () -> measure(steps, server, times, sites.getFirst().name + "_again"));
		stay(server, steps, "ten players", sites.subList(0, TEN), () -> measure(steps, server, times, "ten_players"));
	}

	/** Somebody comes to each of these sites, and leaves when everything is done. It only begins when all the land around them is there and moves, or whoever makes it more slowly would have less to do. */
	private static void stay(MinecraftServer server, Steps steps, String name, List<Site> sites, Runnable addSteps) {
		ServerLevel level = server.overworld();
		steps.then("go to " + name, () -> {
			sites.forEach(site -> Land.hold(level, around(site, LOADED)));
			sites.forEach(site -> join(server, "Idler" + sites.indexOf(site), site));
		});
		steps.until("all land around " + name + " moves", 400, () -> sites.stream().allMatch(site -> around(site, VIEW).stream().allMatch(level::areEntitiesActuallyLoadedAndTicking)));
		addSteps.run();
		steps.then("leave " + name, () -> {
			People.leaveAll(server);
			sites.forEach(site -> Land.release(level, around(site, LOADED)));
		});
		// The next ones shall not have that in memory as well. In a sprint the game has no time for it.
		steps.until("the land around " + name + " is gone", 1200, () -> level.getChunkSource().getLoadedChunksCount() < LEFT_CHUNKS);
	}

	private static Set<ChunkPos> around(Site site, int radius) {
		return Land.Place.around(site.name, "overworld", ChunkPos.containing(BlockPos.containing(site.x, site.y, site.z)), radius).chunks();
	}

	private static void join(MinecraftServer server, String name, Site site) {
		ServerPlayer player = People.join(server, name, server.overworld(), new Vec3(site.x, site.y, site.z));
		player.setGameMode(GameType.CREATIVE);
		player.setNoGravity(true);
	}

	/** Waits for some ticks. In these and the next ones the server goes as fast as it can, which doesn't change how long one tick takes. */
	private static void sprint(Steps steps, MinecraftServer server, int ticks, int next) {
		steps.then("sprint", () -> server.tickRateManager().requestGameToSprint(ticks + next + 20));
		steps.idle(ticks);
	}

	private static void measure(Steps steps, MinecraftServer server, TickTimes times, String name) {
		sprint(steps, server, WARM_UP_TICKS, TICKS);
		long[] date = new long[1];
		int[] creatures = new int[1];
		steps.then("begin", () -> {
			times.begin();
			date[0] = System.currentTimeMillis();
			creatures[0] = countCreatures(server);
		});
		steps.idle(TICKS);
		steps.then("end", () -> {
			double[] sorted = times.end();
			writeSpan(name, date[0]);
			write("tick_average", name, Arrays.stream(sorted).average().orElseThrow());
			write("tick_95_percent", name, sorted[sorted.length * 95 / 100]);
			write("tick_slowest", name, sorted[sorted.length - 1]);
			// That both had the same to do.
			write("with_moving_chunks", name, countMoving(server));
			write("with_loaded_chunks", name, server.overworld().getChunkSource().getLoadedChunksCount());
			write("with_creatures", name, (creatures[0] + countCreatures(server)) / 2.0);
		});
	}

	private static int countCreatures(MinecraftServer server) {
		int count = 0;

		for (Entity entity : server.overworld().getAllEntities()) {
			count += entity instanceof LivingEntity && !(entity instanceof Player) ? 1 : 0;
		}

		return count;
	}

	private static long countMoving(MinecraftServer server) {
		return server.getPlayerList().getPlayers().stream().flatMap(player -> Land.Place.around("", "overworld", player.chunkPosition(), VIEW).chunks().stream()).distinct()
				.filter(server.overworld()::areEntitiesActuallyLoadedAndTicking).count();
	}

	private static final class TickTimes {
		private final List<Double> times = new ArrayList<>();
		private boolean isMeasuring;
		private long start;

		TickTimes() {
			ServerTickEvents.START_SERVER_TICK.register(server -> this.start = System.nanoTime());
			ServerTickEvents.END_SERVER_TICK.register(server -> {
				if (this.isMeasuring) {
					this.times.add((System.nanoTime() - this.start) / 1.0E6);
				}
			});
		}

		void begin() {
			this.times.clear();
			this.isMeasuring = true;
		}

		double[] end() {
			this.isMeasuring = false;
			return this.times.stream().mapToDouble(Double::doubleValue).sorted().toArray();
		}
	}
}
