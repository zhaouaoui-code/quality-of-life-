package oldworld;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Pieces of land that one version makes and another one finds. */
final class Land {
	/** Keeps chunks in memory without letting anything in them move. */
	private static final TicketType HELD = new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING);

	/**
	 * A rectangle of chunks.
	 *
	 * @param name what is there, one word
	 * @param dimension such as "overworld"
	 */
	record Place(String name, String dimension, int minX, int minZ, int maxX, int maxZ) {
		static Place around(String name, String dimension, ChunkPos middle, int radius) {
			return new Place(name, dimension, middle.x() - radius, middle.z() - radius, middle.x() + radius, middle.z() + radius);
		}

		Set<ChunkPos> chunks() {
			return bigger(0);
		}

		/** With everything around it. */
		Set<ChunkPos> bigger(int by) {
			Set<ChunkPos> chunks = new LinkedHashSet<>();

			for (int x = this.minX - by; x <= this.maxX + by; x++) {
				for (int z = this.minZ - by; z <= this.maxZ + by; z++) {
					chunks.add(new ChunkPos(x, z));
				}
			}

			return chunks;
		}

		ServerLevel level(MinecraftServer server) {
			return server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace(this.dimension)));
		}

		@Override
		public String toString() {
			return this.name + " " + this.dimension + " " + this.minX + " " + this.minZ + " " + this.maxX + " " + this.maxZ;
		}

		static Place parse(String line) {
			String[] words = line.split(" ");
			return new Place(words[0], words[1], Integer.parseInt(words[2]), Integer.parseInt(words[3]), Integer.parseInt(words[4]), Integer.parseInt(words[5]));
		}
	}

	private Land() {
	}

	static List<Place> read(Path file) {
		try {
			return Files.exists(file) ? Files.readAllLines(file).stream().map(Place::parse).toList() : List.of();
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	static void write(Path file, List<Place> places) {
		try {
			Files.write(file, places.stream().map(Place::toString).toList());
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	/** Makes or loads all of these chunks and keeps them. */
	static void hold(ServerLevel level, Collection<ChunkPos> chunks) {
		List<ChunkPos> missing = new ArrayList<>(chunks);
		chunks.forEach(pos -> level.getChunkSource().addTicketWithRadius(HELD, pos, 0));
		level.getServer().managedBlock(() -> {
			while (!missing.isEmpty() && level.getChunkSource().getChunkNow(missing.getLast().x(), missing.getLast().z()) != null) {
				missing.removeLast();
			}

			return missing.isEmpty();
		});
		chunks.forEach(pos -> level.waitForEntities(pos, 0));
	}

	static void release(ServerLevel level, Collection<ChunkPos> chunks) {
		chunks.forEach(pos -> level.getChunkSource().removeTicketWithRadius(HELD, pos, 0));
	}

	static Set<ChunkPos> chunksOf(BoundingBox box) {
		Set<ChunkPos> chunks = new LinkedHashSet<>();
		box.intersectingChunks().forEach(chunks::add);
		return chunks;
	}
}
