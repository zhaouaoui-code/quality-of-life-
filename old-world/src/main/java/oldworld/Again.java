package oldworld;

import java.util.List;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;

/** Opens the world once more after the new version has saved it, with the new version or by mistake with the old one. */
final class Again {
	private Again() {
	}

	private static Snapshot open(MinecraftServer server) {
		Fill.freeze(server);
		List<Land.Place> places = Land.read(OldWorld.FILES.resolve(Opening.NEW_PLACES));
		places.forEach(place -> Land.hold(place.level(server), place.chunks()));
		Snapshot now = Snapshot.empty();
		Fill.addLand(server, places, now);
		Snapshot.read(OldWorld.FILES.resolve(Opening.LEFT)).part("players").keySet().forEach(name -> now.addPlayer(name, People.join(server, name)));
		return now;
	}

	private static void compare(MinecraftServer server, boolean isWrong) {
		Snapshot now = open(server);
		Snapshot left = Snapshot.read(OldWorld.FILES.resolve(Opening.LEFT));
		Report.differences("land", left.compareChunks(now), isWrong);
		Report.differences("creatures", left.compareEntities(now), isWrong);
		Report.differences("players", left.comparePlayers(now), isWrong);
		People.leaveAll(server);
	}

	static void start(MinecraftServer server, Steps steps) {
		steps.then("open it again", () -> compare(server, true));
		steps.then("go", () -> server.tickRateManager().setFrozen(false));
		steps.idle(200);
	}

	/** Nobody promises that this works. It only shows what someone would lose. */
	static void goBack(MinecraftServer server, Steps steps) {
		steps.then("open it with the old version", () -> compare(server, false));
		steps.then("go", () -> server.tickRateManager().setFrozen(false));
		steps.idle(200);
	}
}
