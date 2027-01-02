package oldworld;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;

/** How long both versions take for the same work: making land, and keeping the world going. */
final class Speed {
	private static final String TIMES = "times.txt";
	private static final String SITES = "sites.txt";
	private static final int LAND_RADIUS = 9;
	private static final int SEARCH = 6400;
	/** Single chunks are made in a row of this length, in so many rows. */
	private static final int ROW = 20;
	private static final int ROWS = 5;
	private static final int WARM_UP_TICKS = 300;
	private static final int TICKS = 1200;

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

	private static BlockPos find(ServerLevel level, Predicate<Holder<Biome>> isRight) {
		return level.findClosestBiome3d(isRight, new BlockPos(0, 64, 0), SEARCH, 32, 64).getFirst();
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
	}

	private static void land(Steps steps, ServerLevel level, String name, Predicate<Holder<Biome>> isRight) {
		steps.then("land " + name, () -> {
			ChunkPos middle = ChunkPos.containing(find(level, isRight));
			Land.Place place = Land.Place.around(name, "overworld", middle, LAND_RADIUS);
			long date = System.currentTimeMillis();
			long start = System.nanoTime();
			Land.hold(level, place.chunks());
			write("land", name, (System.nanoTime() - start) / 1.0E6);
			writeSpan(name, date);
			Land.release(level, place.chunks());
			double[] times = new double[ROW * ROWS];
			long began = System.nanoTime();
			date = System.currentTimeMillis();

			// As if somebody walked there: one chunk after the other.
			for (int i = 0; i < times.length; i++) {
				long before = System.nanoTime();
				level.getChunk(place.maxX() + 14 + i % ROW, middle.z() - ROWS / 2 + i / ROW);
				times[i] = (System.nanoTime() - before) / 1.0E6;
			}

			write("one_by_one", name, (System.nanoTime() - began) / 1.0E6);
			writeSpan(name + "_one_by_one", date);
			Arrays.sort(times);
			write("slowest_chunk", name, times[times.length - 1]);
			write("tenth_slowest_chunk", name, times[times.length - 10]);
		});
	}

	/** Where the new version has something new, and the same kinds of land as above. Both versions then stand at the same places. */
	static void findSites(MinecraftServer server, Steps steps) {
		ServerLevel level = server.overworld();
		steps.then("sites", () -> {
			List<Site> sites = new ArrayList<>();
			sites.add(site(level, "plains", find(level, biome -> biome.is(Biomes.PLAINS))));
			sites.add(site(level, "ocean", find(level, biome -> biome.is(BiomeTags.IS_OCEAN))));
			sites.add(site(level, "jungle", find(level, biome -> biome.is(BiomeTags.IS_JUNGLE))));
			sites.add(site(level, "savanna", find(level, biome -> biome.is(BiomeTags.IS_SAVANNA))));
			sites.add(site(level, "cherry_grove", find(level, biome -> biome.is(Biomes.CHERRY_GROVE))));
			sites.add(new Site("deep_cave", 8.5, -40.0, 8.5));

			server.registryAccess().lookupOrThrow(Registries.STRUCTURE).listElements().filter(structure -> Goods.isOurs(structure.key().identifier())).forEach(structure -> {
				BlockPos pos = level.findNearestMapStructure(HolderSet.direct(structure), BlockPos.ZERO, 100, false);
				StructureStart start = pos == null ? null : Borders.startAround(level, pos, structure.value());

				if (start != null) {
					BlockPos middle = start.getBoundingBox().getCenter();
					sites.add(new Site(structure.key().identifier().getPath(), middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5));
				}
			});

			try {
				Files.write(OldWorld.FILES.resolve(SITES), sites.stream().map(Site::toString).toList());
			} catch (IOException problem) {
				throw new UncheckedIOException(problem);
			}
		});
	}

	private static Site site(ServerLevel level, String name, BlockPos pos) {
		level.getChunk(pos);
		return new Site(name, pos.getX() + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) + 1.0, pos.getZ() + 0.5);
	}

	/** One player at a time at each site, and then ten at once. */
	static void ticks(MinecraftServer server, Steps steps) {
		List<Site> sites;

		try {
			sites = Files.readAllLines(OldWorld.FILES.resolve(SITES)).stream().map(Site::parse).toList();
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}

		TickTimes times = new TickTimes();

		for (Site site : sites) {
			steps.then("go to " + site.name, () -> join(server, "Idler", site));
			measure(steps, server, times, site.name);
			steps.then("leave", () -> People.leaveAll(server));
		}

		steps.then("ten players", () -> {
			for (int i = 0; i < 10; i++) {
				join(server, "Idler" + i, sites.get(i % sites.size()));
			}
		});
		measure(steps, server, times, "ten_players");
		steps.then("leave", () -> People.leaveAll(server));
		steps.idle(100);
		measure(steps, server, times, "nobody");
	}

	private static void join(MinecraftServer server, String name, Site site) {
		ServerPlayer player = People.join(server, name, server.overworld(), new Vec3(site.x, site.y, site.z));
		player.setGameMode(GameType.CREATIVE);
		player.setNoGravity(true);
	}

	/** The server goes as fast as it can meanwhile, which doesn't change how long one tick takes. */
	private static void measure(Steps steps, MinecraftServer server, TickTimes times, String name) {
		steps.then("sprint", () -> server.tickRateManager().requestGameToSprint(WARM_UP_TICKS + TICKS + 20));
		steps.idle(WARM_UP_TICKS);
		steps.then("begin", times::begin);
		long[] date = new long[1];
		steps.then("date", () -> date[0] = System.currentTimeMillis());
		steps.idle(TICKS);
		steps.then("end", () -> {
			double[] sorted = times.end();
			writeSpan(name, date[0]);
			write("tick_average", name, Arrays.stream(sorted).average().orElseThrow());
			write("tick_95_percent", name, sorted[sorted.length * 95 / 100]);
			write("tick_slowest", name, sorted[sorted.length - 1]);
		});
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
