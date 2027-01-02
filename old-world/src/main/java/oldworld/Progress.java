package oldworld;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** The statistics and the advancements of all players, which the game keeps in files of their own. It writes them when somebody leaves. */
final class Progress {
	private static final List<LevelResource> FOLDERS = List.of(LevelResource.PLAYER_STATS_DIR, LevelResource.PLAYER_ADVANCEMENTS_DIR);

	private Progress() {
	}

	static CompoundTag read(MinecraftServer server) {
		CompoundTag all = new CompoundTag();

		for (LevelResource folder : FOLDERS) {
			try (Stream<Path> files = Files.list(server.getWorldPath(folder))) {
				for (Path file : files.toList()) {
					all.put(folder.id() + " " + file.getFileName(), JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, JsonParser.parseString(Files.readString(file))));
				}
			} catch (IOException problem) {
				throw new UncheckedIOException(problem);
			}
		}

		return all;
	}

	/** What is missing, and numbers that are smaller than before. More of everything is right. */
	static List<Differences.Difference> findLost(CompoundTag before, CompoundTag after) {
		List<Differences.Difference> lost = new ArrayList<>();

		for (String file : before.keySet()) {
			for (Differences.Difference difference : Differences.between(file, file.substring(0, file.indexOf(' ')), before.get(file), after.get(file))) {
				if (!difference.before().equals("nothing") && !isMore(difference)) {
					lost.add(difference);
				}
			}
		}

		return lost;
	}

	private static boolean isMore(Differences.Difference difference) {
		String number = "-?\\d+[bsL]?";
		return difference.before().matches(number) && difference.after().matches(number) && value(difference.after()) >= value(difference.before());
	}

	private static long value(String number) {
		return Long.parseLong(number.replaceAll("[bsL]", ""));
	}

	static String describe(CompoundTag all) {
		long entries = all.keySet().stream().filter(file -> file.startsWith(LevelResource.PLAYER_STATS_DIR.id())).map(all::getCompoundOrEmpty).map(file -> file.getCompoundOrEmpty("stats"))
				.flatMap(stats -> stats.keySet().stream().map(stats::getCompoundOrEmpty)).mapToLong(CompoundTag::size).sum();
		long advancements = all.keySet().stream().filter(file -> file.startsWith(LevelResource.PLAYER_ADVANCEMENTS_DIR.id())).map(all::getCompoundOrEmpty).mapToLong(CompoundTag::size).sum();
		return entries + " statistics and " + advancements + " advancements in " + all.size() + " files";
	}
}
