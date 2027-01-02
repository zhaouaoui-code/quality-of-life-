package oldworld;

import java.nio.file.Path;

import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;

/** Does one part of the job "old world" on a real server. Which one is said by "-Doldworld.do=<part>". */
public final class OldWorld implements DedicatedServerModInitializer {
	/** Where the parts leave something for each other. */
	static final Path FILES = Path.of(System.getProperty("oldworld.files", "."));

	@Override
	public void onInitializeServer() {
		String part = System.getProperty("oldworld.do", "");
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			People.initialize();
			String version = FabricLoader.getInstance().getModContainer(Goods.MOD).orElseThrow().getMetadata().getVersion().getFriendlyString();
			Report.note("part \"" + part + "\" with version " + version + " of the mod, data version " + SharedConstants.getCurrentVersion().dataVersion().version()
					+ (FabricLoader.getInstance().isModLoaded("villagers_and_buckets") ? ", with the villager buckets" : ""));
			Steps steps = new Steps(server);

			// Before anything moves, so that what is compared is really what was saved.
			if (!part.equals("settle") && !part.equals("ticks")) {
				server.tickRateManager().setFrozen(true);
			}

			switch (part) {
				case "scout" -> Borders.scout(server, steps);
				case "fill" -> new Fill(server, steps).start();
				case "control", "open" -> new Opening(server, steps, part).start();
				case "again" -> Again.start(server, steps);
				case "back" -> Again.goBack(server, steps);
				case "sites" -> Speed.findSites(server, steps);
				case "land" -> Speed.land(server, steps);
				case "settle" -> Speed.settle(server, steps);
				case "ticks" -> Speed.ticks(server, steps);
				default -> throw new IllegalArgumentException("There is no part \"" + part + "\"");
			}
		});
	}
}
