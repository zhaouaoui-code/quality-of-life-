package qualityoflife.measure;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Only for looking things up: counts ores in a new world. */
public final class OreCount {
	private static final int SIZE = 12;

	public static void initialize() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			try {
				count(server, "plain", server.overworld(), new BlockPos(0, 64, 0));
				count(server, "plain2", server.overworld(), new BlockPos(3000, 64, 3000));
				var mountain = server.overworld().findClosestBiome3d(biome -> biome.is(BiomeTags.IS_MOUNTAIN), new BlockPos(0, 100, 0), 6400, 32, 64);
				System.out.println("ORES mountain at " + (mountain == null ? null : mountain.getFirst() + " " + mountain.getSecond().getRegisteredName()));

				if (mountain != null) {
					count(server, "mountain", server.overworld(), mountain.getFirst());
				}

				count(server, "nether", server.getLevel(Level.NETHER), new BlockPos(0, 64, 0));
				count(server, "nether2", server.getLevel(Level.NETHER), new BlockPos(1500, 64, 1500));
			} catch (Throwable problem) {
				problem.printStackTrace(System.out);
			}

			System.out.println("ORES done");
			server.halt(false);
		});
	}

	private static void count(MinecraftServer server, String name, ServerLevel level, BlockPos middle) {
		Map<String, int[]> counts = new LinkedHashMap<>();
		long start = System.nanoTime();

		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				LevelChunk chunk = level.getChunk((middle.getX() >> 4) + x - SIZE / 2, (middle.getZ() >> 4) + z - SIZE / 2);

				for (int i = 0; i < chunk.getSectionsCount(); i++) {
					LevelChunkSection section = chunk.getSection(i);

					for (int cell = 0; cell < 4096 && !section.hasOnlyAir(); cell++) {
						BlockState state = section.getBlockState(cell & 15, cell >> 8, cell >> 4 & 15);
						String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();

						if (id.endsWith("_ore") || id.equals("ancient_debris") || id.equals("budding_amethyst") || id.startsWith("raw_") || id.equals("cave_air")) {
							counts.computeIfAbsent(id.replace("deepslate_", ""), key -> new int[chunk.getSectionsCount()])[i]++;
						}
					}
				}
			}
		}

		System.out.println("ORES " + name + " " + SIZE * SIZE + " chunks in " + (System.nanoTime() - start) / 1000000000L + " s, lowest section starts at " + level.getMinY());
		counts.forEach((id, bands) -> System.out.println("ORES " + name + " " + id + " " + Arrays.stream(bands).sum() + " " + Arrays.toString(bands).replace(" ", "")));
	}
}
