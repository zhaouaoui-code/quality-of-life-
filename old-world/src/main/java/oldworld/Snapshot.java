package oldworld;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.impl.attachment.AttachmentTargetImpl;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.storage.TagValueOutput;

/** Everything that the game would save about some chunks, the creatures in them and the players, at one moment. */
record Snapshot(CompoundTag all) {
	private static final String CHUNKS = "chunks";
	private static final String ENTITIES = "entities";
	private static final String PLAYERS = "players";
	/** What players have done. Only there for those who read it. */
	static final String PROGRESS = "progress";
	/** What time does to a chunk, and what the game works out again. */
	private static final List<String> IGNORED_IN_CHUNKS = List.of("LastUpdate", "InhabitedTime", SerializableChunkData.HEIGHTMAPS_TAG, SerializableChunkData.IS_LIGHT_ON_TAG);
	private static final int SECTION = 4096;
	/** Names of the mod, also in the middle of a text. */
	static final Pattern NAME = Pattern.compile("\\b(" + Goods.MOD + "|villagers_and_buckets):[a-z0-9_/.-]+");

	static Snapshot empty() {
		CompoundTag all = new CompoundTag();
		List.of(CHUNKS, ENTITIES, PLAYERS).forEach(part -> all.put(part, new CompoundTag()));
		return new Snapshot(all);
	}

	static Snapshot read(Path file) {
		try {
			return new Snapshot(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()));
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	void write(Path file) {
		try {
			NbtIo.writeCompressed(this.all, file);
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	CompoundTag part(String name) {
		return this.all.getCompoundOrEmpty(name);
	}

	void addChunk(ServerLevel level, ChunkPos pos) {
		part(CHUNKS).put(level.dimension().identifier().getPath() + " " + pos.x() + " " + pos.z(), save(level, level.getChunk(pos.x(), pos.z())));
	}

	static CompoundTag save(ServerLevel level, ChunkAccess chunk) {
		CompoundTag tag = SerializableChunkData.copyOf(level, chunk).write();
		IGNORED_IN_CHUNKS.forEach(tag::remove);
		ListTag sections = tag.getListOrEmpty(SerializableChunkData.SECTIONS_TAG);

		for (int i = 0; i < sections.size(); i++) {
			CompoundTag section = sections.getCompoundOrEmpty(i);
			section.remove(SerializableChunkData.BLOCK_LIGHT_TAG);
			section.remove(SerializableChunkData.SKY_LIGHT_TAG);
		}

		// The sections with only light in them.
		sections.removeIf(section -> !((CompoundTag) section).contains("block_states"));
		return tag;
	}

	/** Everybody in these chunks except for players. */
	void addEntities(ServerLevel level, Set<ChunkPos> chunks) {
		for (Entity entity : level.getAllEntities()) {
			if (!(entity instanceof Player) && chunks.contains(entity.chunkPosition()) && entity.getType().canSerialize()) {
				part(ENTITIES).put(entity.getStringUUID(), save(entity));
			}
		}
	}

	/** What is attached to a dimension itself and not to a chunk. It is compared together with the creatures. */
	void addLevel(ServerLevel level) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		((AttachmentTargetImpl) level).fabric_writeAttachmentsToNbt(output);
		CompoundTag tag = output.buildResult();
		tag.putString("id", level.dimension().identifier().toString());
		part(ENTITIES).put(level.dimension().identifier().toString(), tag);
	}

	void addPlayer(String name, Player player) {
		CompoundTag tag = save(player);
		// The game throws dice for it whenever somebody without one joins.
		tag.remove("XpSeed");
		part(PLAYERS).put(name, tag);
	}

	static CompoundTag save(Entity entity) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
		entity.saveWithoutId(output);
		CompoundTag tag = output.buildResult();
		tag.putString("id", net.minecraft.world.entity.EntityType.getKey(entity.getType()).toString());
		return tag;
	}

	/** Says how much of what a version has is in here, and what is not. */
	void reportNames(CompoundTag ids) {
		Set<String> saved = new TreeSet<>();
		collectNames(this.all, saved);
		Set<String> others = new TreeSet<>(saved);
		List<String> nowhere = new ArrayList<>();

		for (String registry : ids.keySet()) {
			Set<String> names = new TreeSet<>(ids.getCompoundOrEmpty(registry).keySet());
			int count = names.size();
			others.removeAll(names);

			if (registry.equals(Goods.ATTACHMENTS)) {
				continue;
			}

			names.removeAll(saved);

			if (names.size() == count) {
				nowhere.add(registry);
			} else {
				Report.measured("saved: " + (count - names.size()) + " of " + count + " in " + registry + (names.isEmpty() ? "" : ", but not " + names));
			}
		}

		Report.note("saved: nothing of " + nowhere + ", but also " + others);
	}

	/** Whether all of this is attached to somebody or something. The names alone can't tell, because an effect is called the same. */
	void reportAttachments(Set<String> names) {
		Set<String> attached = new TreeSet<>();
		collectAttachments(this.all, attached);
		Set<String> missing = new TreeSet<>(names);
		missing.removeAll(attached);
		Report.check(missing.isEmpty(), "everything that the mod attaches and saves is in this world: " + attached, "there is no " + missing);
	}

	private static void collectAttachments(Tag tag, Set<String> names) {
		if (tag instanceof CompoundTag compound) {
			compound.getCompoundOrEmpty(AttachmentTarget.NBT_ATTACHMENT_KEY).keySet().stream().filter(name -> NAME.matcher(name).matches()).forEach(names::add);
			compound.values().forEach(value -> collectAttachments(value, names));
		} else if (tag instanceof ListTag list) {
			list.forEach(entry -> collectAttachments(entry, names));
		}
	}

	private static void collectNames(Tag tag, Set<String> names) {
		if (tag instanceof CompoundTag compound) {
			compound.keySet().forEach(key -> collectNames(key, names));
			compound.values().forEach(value -> collectNames(value, names));
		} else if (tag instanceof ListTag list) {
			list.forEach(entry -> collectNames(entry, names));
		} else if (tag instanceof StringTag(String text)) {
			collectNames(text, names);
		}
	}

	private static void collectNames(String text, Set<String> names) {
		Matcher matcher = NAME.matcher(text);

		while (matcher.find()) {
			names.add(matcher.group());
		}
	}

	List<Differences.Difference> compareChunks(Snapshot later) {
		List<Differences.Difference> differences = new ArrayList<>();

		for (String pos : part(CHUNKS).keySet()) {
			CompoundTag before = part(CHUNKS).getCompoundOrEmpty(pos).copy();
			CompoundTag after = later.part(CHUNKS).getCompoundOrEmpty(pos).copy();
			Tag oldSections = before.remove(SerializableChunkData.SECTIONS_TAG);
			Tag newSections = after.remove(SerializableChunkData.SECTIONS_TAG);
			differences.addAll(Differences.between("chunk " + pos, "chunk", before, after));

			if (oldSections != null && !oldSections.equals(newSections)) {
				compareBlocks(pos, (ListTag) oldSections, newSections == null ? new ListTag() : (ListTag) newSections, differences);
			}
		}

		return differences;
	}

	List<Differences.Difference> compareBlocks(Snapshot later) {
		return compareChunks(later).stream().filter(difference -> difference.kind().startsWith("block ")).toList();
	}

	/** Block by block, because the same blocks can be written down in different ways. */
	private static void compareBlocks(String chunk, ListTag before, ListTag after, List<Differences.Difference> differences) {
		Map<Integer, CompoundTag> old = byHeight(before);
		Map<Integer, CompoundTag> now = byHeight(after);
		Set<Integer> heights = new TreeSet<>(old.keySet());
		heights.addAll(now.keySet());

		for (int height : heights) {
			String[] blocks = unpack(old.get(height));
			String[] others = unpack(now.get(height));

			for (int i = 0; i < SECTION; i++) {
				if (!blocks[i].equals(others[i])) {
					String place = "chunk " + chunk + " block " + (i & 15) + " " + (height * 16 + (i >> 8)) + " " + (i >> 4 & 15);
					differences.add(new Differences.Difference("block " + name(blocks[i]) + " -> " + name(others[i]), place, blocks[i], others[i]));
				}
			}

			Tag biomes = old.containsKey(height) ? old.get(height).get("biomes") : null;
			Tag otherBiomes = now.containsKey(height) ? now.get(height).get("biomes") : null;

			if (biomes != null && !biomes.equals(otherBiomes)) {
				differences.add(new Differences.Difference("biomes", "chunk " + chunk + " section " + height, biomes.toString(), String.valueOf(otherBiomes)));
			}
		}
	}

	private static Map<Integer, CompoundTag> byHeight(ListTag sections) {
		Map<Integer, CompoundTag> byHeight = new TreeMap<>();

		for (int i = 0; i < sections.size(); i++) {
			CompoundTag section = sections.getCompoundOrEmpty(i);
			byHeight.put((int) section.getByteOr("Y", (byte) 0), section);
		}

		return byHeight;
	}

	/** Only what is higher up, without the land below and what waits to be ticked there. */
	static boolean isAbove(Differences.Difference difference, int y) {
		String[] words = difference.place().split(" ");
		return words.length == 8 && Integer.parseInt(words[6]) >= y;
	}

	private static String name(String block) {
		int start = block.indexOf("Name:\"") + 6;
		return start < 6 ? block : block.substring(start, block.indexOf('"', start));
	}

	/** All blocks of a section as text, in the order in which the game saves them. */
	static String[] unpack(CompoundTag section) {
		String[] blocks = new String[SECTION];
		CompoundTag states = section == null ? new CompoundTag() : section.getCompoundOrEmpty("block_states");
		ListTag palette = states.getListOrEmpty("palette");
		long[] data = states.getLongArray("data").orElse(new long[0]);
		String[] names = palette.stream().map(Tag::toString).toArray(String[]::new);
		int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(Math.max(0, names.length - 1)));
		int each = 64 / bits;

		for (int i = 0; i < SECTION; i++) {
			blocks[i] = names.length == 0 ? "{Name:\"minecraft:air\"}" : data.length == 0 ? names[0] : names[(int) (data[i / each] >>> i % each * bits & (1L << bits) - 1)];
		}

		return blocks;
	}

	List<Differences.Difference> compareEntities(Snapshot later) {
		return compareAll(ENTITIES, later);
	}

	List<Differences.Difference> comparePlayers(Snapshot later) {
		return compareAll(PLAYERS, later);
	}

	private List<Differences.Difference> compareAll(String part, Snapshot later) {
		List<Differences.Difference> differences = new ArrayList<>();

		for (String key : part(part).keySet()) {
			CompoundTag before = part(part).getCompoundOrEmpty(key);
			String name = before.getStringOr("id", "?");
			Tag after = later.part(part).get(key);
			differences.addAll(Differences.between(name + " " + key.substring(0, Math.min(12, key.length())), after == null ? name + " is gone" : name, before, after));
		}

		for (String key : later.part(part).keySet()) {
			if (!part(part).contains(key)) {
				CompoundTag after = later.part(part).getCompoundOrEmpty(key);
				differences.add(new Differences.Difference(after.getStringOr("id", "?") + " is new", key, "nothing", after.toString()));
			}
		}

		return differences;
	}
}
