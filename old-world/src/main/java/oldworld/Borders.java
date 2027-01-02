package oldworld;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * Where old land ends and new land begins. A world with the same seed that only the new version knows shows where its buildings and caves
 * will be, so the old version can make land up to there, and right through the place where they would be.
 */
final class Borders {
	static final String SCOUTED = "scouted.nbt";
	/** When a chunk is finished, the game has decided about all buildings that begin this many chunks away. */
	private static final int DECIDED = 11;
	private static final int RADIUS = 6;
	/** How far away from their beginning buildings can be, in chunks. */
	private static final int REACH = 8;
	/** In blocks. */
	private static final int MARGIN = 24;
	/** Far away from the other old land, which is around the middle of the world. */
	private static final List<BlockPos> ORIGINS = List.of(new BlockPos(-3000, 64, -3000), new BlockPos(2500, 64, 2500));
	private static final List<String> SIDES = List.of("beside", "through");

	private Borders() {
	}

	private static List<Holder.Reference<Structure>> structures(MinecraftServer server) {
		return server.registryAccess().lookupOrThrow(Registries.STRUCTURE).listElements()
				.filter(structure -> Goods.isOurs(structure.key().identifier()) && !structure.key().identifier().getPath().equals("mushroom_hut")).toList();
	}

	static void scout(MinecraftServer server, Steps steps) {
		ServerLevel level = server.overworld();
		List<Land.Place> places = new ArrayList<>();
		CompoundTag scouted = new CompoundTag();

		for (Holder.Reference<Structure> structure : structures(server)) {
			String name = structure.key().identifier().getPath();

			for (int i = 0; i < SIDES.size(); i++) {
				String side = SIDES.get(i);
				BlockPos origin = ORIGINS.get(i);
				steps.then("find " + name, () -> {
					long begin = System.nanoTime();
					BlockPos pos = level.findNearestMapStructure(HolderSet.direct(structure), origin, 100, false);
					StructureStart start = pos == null ? null : startAround(level, pos, structure.value());

					if (start == null) {
						Report.wrong("there is no " + name + " around " + origin);
						return;
					}

					BoundingBox box = start.getBoundingBox();
					Set<ChunkPos> chunks = Land.chunksOf(box);
					Report.note(name + " at " + box + " begins in " + start.getChunkPos() + ", found in " + (System.nanoTime() - begin) / 1_000_000 + " ms, " + chunks.size() + " chunks");
					Land.hold(level, chunks);
					Snapshot snapshot = Snapshot.empty();
					chunks.forEach(chunk -> snapshot.addChunk(level, chunk));
					CompoundTag tag = snapshot.all();
					tag.putInt("x", start.getChunkPos().x());
					tag.putInt("z", start.getChunkPos().z());
					tag.putString("structure", structure.key().identifier().toString());
					String title = "border_" + name + "_" + side;
					scouted.put(title, tag);
					int edge = side.equals("beside") ? start.getChunkPos().x() - DECIDED - 1 : ChunkPos.containing(box.getCenter()).x();
					int middle = ChunkPos.containing(box.getCenter()).z();
					places.add(new Land.Place(title, "overworld", edge - RADIUS, middle - RADIUS, edge, middle + RADIUS));
				});
			}
		}

		steps.then("write", () -> {
			// The second time in another new world. Chunks that are made at the same time also reach into each other in another order.
			if (Files.exists(OldWorld.FILES.resolve(SCOUTED))) {
				CompoundTag first = Snapshot.read(OldWorld.FILES.resolve(SCOUTED)).all();
				first.keySet().forEach(title -> Report.note("\"" + title + "\": " + describe(new Snapshot(first.getCompoundOrEmpty(title)).compareBlocks(new Snapshot(scouted.getCompoundOrEmpty(title))))
						+ " between two worlds that are both only new"));
				return;
			}

			Land.write(OldWorld.FILES.resolve(Fill.BORDERS), places);
			new Snapshot(scouted).write(OldWorld.FILES.resolve(SCOUTED));
		});
	}

	/** From the edge of the old land to where the new thing is. */
	static Land.Place between(Land.Place place) {
		int middle = (place.minZ() + place.maxZ()) / 2;
		return new Land.Place(place.name(), place.dimension(), place.maxX() - 3, middle - RADIUS, place.maxX() + DECIDED + RADIUS, middle + RADIUS);
	}

	static StructureStart start(ServerLevel level, ChunkPos pos, Structure structure) {
		StructureStart start = level.getChunk(pos.x(), pos.z(), ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure);
		return start == null || !start.isValid() ? null : start;
	}

	/** What stands at this place. Some are found by their middle, which is not in the chunk in which they begin. */
	static StructureStart startAround(ServerLevel level, BlockPos pos, Structure structure) {
		ChunkPos middle = ChunkPos.containing(pos);
		return Land.Place.around("", "overworld", middle, REACH).chunks().stream().map(chunk -> start(level, chunk, structure))
				.filter(start -> start != null && start.getBoundingBox().inflatedBy(MARGIN).isInside(pos.atY(start.getBoundingBox().getCenter().getY())))
				.min(java.util.Comparator.comparingInt(start -> start.getChunkPos().getChessboardDistance(middle))).orElse(null);
	}

	/** In the old world: what would have been cut is not there at all, and what begins far enough away is whole. Returns where that is. */
	static List<Land.Place> check(MinecraftServer server, List<Land.Place> places) {
		List<Land.Place> whole = new ArrayList<>();
		ServerLevel level = server.overworld();
		CompoundTag scouted = Snapshot.read(OldWorld.FILES.resolve(SCOUTED)).all();

		for (Land.Place place : places) {
			if (!scouted.contains(place.name())) {
				continue;
			}

			CompoundTag found = scouted.getCompoundOrEmpty(place.name());
			Structure structure = server.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(Identifier.parse(found.getStringOr("structure", "")));
			Snapshot fresh = new Snapshot(found);
			Set<ChunkPos> chunks = new TreeSet<>(java.util.Comparator.comparingLong(ChunkPos::pack));
			fresh.part("chunks").keySet().forEach(key -> chunks.add(chunk(key)));
			Land.hold(level, chunks);
			StructureStart start = start(level, new ChunkPos(found.getIntOr("x", 0), found.getIntOr("z", 0)), structure);
			Snapshot mixed = Snapshot.empty();
			chunks.forEach(pos -> mixed.addChunk(level, pos));
			List<Differences.Difference> blocks = fresh.compareBlocks(mixed);
			long ours = blocks.stream().filter(difference -> difference.before().contains(Goods.MOD)).count();
			Set<ChunkPos> old = place.chunks();

			if (place.name().endsWith("beside")) {
				ChunkPos begin = new ChunkPos(found.getIntOr("x", 0), found.getIntOr("z", 0));
				List<String> near = places.stream().filter(other -> other.bigger(DECIDED).contains(begin)).map(Land.Place::name).toList();
				Report.check(start != null, "\"" + place.name() + "\" is there, " + (DECIDED + 1) + " chunks away from old land", "it is missing, and this old land is too near: " + near);
				Report.check(ours == 0, "\"" + place.name() + "\" has all its blocks", ours + " of them are different");
				Report.note("\"" + place.name() + "\": " + describe(blocks) + " to a world that is only new");
				whole.add(new Land.Place("new_" + place.name(), place.dimension(), chunks.stream().mapToInt(ChunkPos::x).min().orElseThrow(), chunks.stream().mapToInt(ChunkPos::z).min().orElseThrow(),
						chunks.stream().mapToInt(ChunkPos::x).max().orElseThrow(), chunks.stream().mapToInt(ChunkPos::z).max().orElseThrow()));
			} else {
				int left = chunks.stream().mapToInt(pos -> count(level.getChunk(pos.x(), pos.z())).values().stream().mapToInt(Integer::intValue).sum()).sum();
				Report.check(start == null, "\"" + place.name() + "\" is not there", "it begins in old land");
				Report.note("\"" + place.name() + "\": " + chunks.stream().filter(old::contains).count() + " of its " + chunks.size() + " chunks are old, and " + left + " blocks of the mod are in them");
			}
		}

		return whole;
	}

	private static String describe(List<Differences.Difference> blocks) {
		Map<String, Long> kinds = blocks.stream().map(difference -> difference.before().replaceAll(".*\"(minecraft:\\w+)\".*", "$1")).collect(Collectors.groupingBy(name -> name, Collectors.counting()));
		return blocks.size() + " different blocks, before " + kinds.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(6).toList();
	}

	private static ChunkPos chunk(String key) {
		String[] words = key.split(" ");
		return new ChunkPos(Integer.parseInt(words[1]), Integer.parseInt(words[2]));
	}

	/** The blocks of the mod in this chunk, and how many there are of each. */
	static Map<String, Integer> count(ChunkAccess chunk) {
		Map<String, Integer> counts = new TreeMap<>();

		for (LevelChunkSection section : chunk.getSections()) {
			if (section.maybeHas(state -> Goods.isOurs(id(state)))) {
				for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 15, 15, 15)) {
					Identifier id = id(section.getBlockState(pos.getX(), pos.getY(), pos.getZ()));

					if (Goods.isOurs(id)) {
						counts.merge(id.getPath(), 1, Integer::sum);
					}
				}
			}
		}

		return counts;
	}

	private static Identifier id(BlockState state) {
		return BuiltInRegistries.BLOCK.getKey(state.getBlock());
	}

	/** Everything that begins around this place has to be whole: each chunk that it reaches into knows about it, and none of them is old. */
	static void checkPieces(ServerLevel level, Land.Place place, int newLand, Set<ChunkPos> old, Map<String, Integer> counts) {
		for (ChunkPos pos : place.bigger(newLand + DECIDED)) {
			for (StructureStart start : level.getChunk(pos.x(), pos.z(), ChunkStatus.STRUCTURE_STARTS).getAllStarts().values()) {
				Identifier id = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());

				if (!start.isValid() || !Goods.isOurs(id) || old.contains(pos)) {
					continue;
				}

				counts.merge(id.getPath(), 1, Integer::sum);

				for (StructurePiece piece : start.getPieces()) {
					for (ChunkPos reached : Land.chunksOf(piece.getBoundingBox())) {
						boolean knows = level.getChunk(reached.x(), reached.z(), ChunkStatus.STRUCTURE_REFERENCES).getReferencesForStructure(start.getStructure()).contains(pos.pack());

						if (old.contains(reached) || !knows) {
							Report.wrong(id.getPath() + " of chunk " + pos + " is cut off in chunk " + reached + (old.contains(reached) ? ", which is old" : ""));
						}
					}
				}
			}
		}
	}
}
