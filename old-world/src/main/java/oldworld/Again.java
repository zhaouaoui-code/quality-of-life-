package oldworld;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;

/** Opens the world once more after the new version has saved it, with the new version or by mistake with the old one. */
final class Again {
	private Again() {
	}

	private static List<Differences.Difference> open(MinecraftServer server, String what) {
		Snapshot left = Snapshot.read(OldWorld.FILES.resolve(Opening.LEFT));
		Snapshot now = Snapshot.empty();

		switch (what) {
			case "land" -> {
				List<Land.Place> places = Land.read(OldWorld.FILES.resolve(Opening.NEW_PLACES));
				places.forEach(place -> Land.hold(place.level(server), place.chunks()));
				Fill.addLand(server, places, now);
				return left.compareChunks(now);
			}
			case "creatures" -> {
				Fill.addLand(server, Land.read(OldWorld.FILES.resolve(Opening.NEW_PLACES)), now);
				return left.compareEntities(now);
			}
			default -> {
				left.part("players").keySet().forEach(name -> now.addPlayer(name, People.join(server, name)));
				People.leaveAll(server);
				return left.comparePlayers(now);
			}
		}
	}

	/** The game itself does that, whatever mods there are. Water and lava begin to flow when a chunk is loaded, and it isn't saved once more only because something in it waits for its next tick. */
	private static boolean isUsual(Differences.Difference difference) {
		boolean isGame = !(difference.before() + difference.after()).contains(Goods.MOD);

		try {
			return difference.kind().endsWith("_ticks[].t") || isGame && difference.kind().endsWith("_ticks[]") || Files.readAllLines(OldWorld.FILES.resolve(Opening.USUAL)).contains(difference.kind());
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	private static final List<String> PARTS = List.of("land", "creatures", "players");

	static void start(MinecraftServer server, Steps steps) {
		PARTS.forEach(part -> steps.then(part, () -> {
			Map<Boolean, List<Differences.Difference>> differences = open(server, part).stream().collect(Collectors.partitioningBy(Again::isUsual));
			Report.differences(part + " when the new version opens it again", differences.get(false), true);
			Report.differences(part + " when the new version opens it again, as with the old version", differences.get(true), false);
		}));
		steps.then("go", () -> server.tickRateManager().setFrozen(false));
		steps.idle(200);
	}

	/** Nobody promises that this works. It only shows what someone would lose. */
	static void goBack(MinecraftServer server, Steps steps) {
		PARTS.forEach(part -> steps.then(part, () -> {
			List<Differences.Difference> others = new ArrayList<>();
			Set<String> lost = new TreeSet<>();
			int count = 0;

			for (Differences.Difference difference : open(server, part)) {
				Set<String> unknown = unknown(difference.before());

				if (unknown.isEmpty()) {
					others.add(difference);
				} else {
					lost.addAll(unknown);
					count++;
				}
			}

			Report.measured(part + " when the old version opens it: " + count + " things are lost because it doesn't know them, of " + lost.size() + " kinds");
			Report.differences(part + ", everything else", others, false);
		}));
		steps.then("go", () -> server.tickRateManager().setFrozen(false));
		steps.idle(200);
	}

	/** The names in it that no block, item or creature of this version has. */
	private static Set<String> unknown(String text) {
		Set<String> unknown = new TreeSet<>();
		java.util.regex.Matcher names = Snapshot.NAME.matcher(text);

		while (names.find()) {
			net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.parse(names.group());

			if (!BuiltInRegistries.BLOCK.containsKey(id) && !BuiltInRegistries.ITEM.containsKey(id) && !BuiltInRegistries.ENTITY_TYPE.containsKey(id) && !BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(id)) {
				unknown.add(id.toString());
			}
		}

		return unknown;
	}
}
