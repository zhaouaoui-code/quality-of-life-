package qualityoflife.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;

import qualityoflife.building.BuildingSearch;
import qualityoflife.building.TeleportCommand;
import qualityoflife.corn.Corn;
import qualityoflife.corn.CornCropBlock;
import qualityoflife.corn.CornMazePiece;
import qualityoflife.corn.MazeTimes;
import qualityoflife.ferrite.CaveTimes;

/** Corn mazes beside real villages: whether they stand well, and the way to the middle. */
public class CornMazePlaythroughTest extends Playthrough {
	private static final List<String> SEEDS = List.of("harvest", "villages", "corn");
	private static final int MAZES = 5;
	private static final int SIZE = Mazes.SIZE;
	private static final int HALF = Mazes.HALF;

	private record Found(CornMazePiece maze, String village, BoundingBox houses) {
	}

	private int frames;
	/** The one in the films. */
	private Found found;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("corn")) {
			return;
		}

		this.context = context;

		if (isOnlyTimes()) {
			measureTimes();
			return;
		}

		TestWorldSave save = null;

		for (String seed : SEEDS) {
			try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
				settings.setSeed(seed);
				settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
				settings.setDifficulty(Difficulty.NORMAL);
				settings.setAllowCommands(true);
			}).create()) {
				this.world = singleplayer;
				save = singleplayer.getWorldSave();
				context.getInput().resizeWindow(1280, 720);
				context.runOnClient(client -> {
					// Or the answers to all the commands would cover the pictures.
					client.options.chatVisibility().set(ChatVisiblity.HIDDEN);
					client.options.autoJump().set(true);
				});
				command("gamerule spawn_mobs false");
				command("gamerule advance_time false");
				command("weather clear");
				command("time set noon");
				context.waitTicks(5);
				step("mazes in the world " + seed, () -> lookAtMany(seed));

				if (seed.equals(SEEDS.getLast())) {
					step("the commands find it", this::useCommands);
					step("placed by hand", this::placeByHand);
					step("the village from above", this::flyAround);
					step("walking to the middle", this::walkToTheMiddle);
					step("the barrel", this::openBarrel);
					step("a field beside it", this::plantField);
				}
			}
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			step("coming back", this::comeBack);
		}

		finish();
	}

	/** While the search is made faster. */
	static boolean isOnlyTimes() {
		try {
			return Files.readString(Path.of(System.getenv("GITHUB_EVENT_PATH"))).contains("[only times]");
		} catch (IOException problem) {
			throw new UncheckedIOException(problem);
		}
	}

	private static NoiseBasedChunkGenerator land(ServerLevel level, long seed, ResourceKey<NoiseGeneratorSettings> settings) {
		return (NoiseBasedChunkGenerator) Structures.World.of(level, settings, Structures.World.overworld(level, seed).generator().getBiomeSource(), seed).generator();
	}

	private void measureTimes() {
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			this.world = singleplayer;
			context.waitTicks(100);
			server(level -> MazeTimes.order(level, land(level, 1L, NoiseGeneratorSettings.OVERWORLD)));

			for (long seed : new long[] {1L, 42L, 20261231L, -5L, 777L, 123456789L}) {
				step("land in " + seed, () -> server(level -> {
					CaveTimes.columns(level, land(level, seed, NoiseGeneratorSettings.OVERWORLD), seed, 60, "the overworld");
					CaveTimes.columns(level, land(level, seed, NoiseGeneratorSettings.AMPLIFIED), seed, 20, "amplified land");
					CaveTimes.columns(level, land(level, seed, NoiseGeneratorSettings.LARGE_BIOMES), seed, 20, "land with large biomes");
				}));
				step("mazes in " + seed, () -> server(level -> MazeTimes.compare(level, land(level, seed, NoiseGeneratorSettings.OVERWORLD), seed, 12, seed != 777L)));
				step("caves in " + seed, () -> server(level -> CaveTimes.compare(level, land(level, seed, NoiseGeneratorSettings.OVERWORLD), seed, 400, 12)));
			}
		}

		finish();
	}

	// Many of them

	private static List<ChunkPos> chunks(BoundingBox box) {
		return ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).toList();
	}

	private static StructureStart findNext(ServerLevel level, BlockPos from, List<Found> known) {
		return BuildingSearch.in(level, Mazes.KEY).find(from, start -> known.stream().noneMatch(each -> each.maze.middle().equals(CornMazePiece.of(start).middle())) && TeleportCommand.isBuilt(level, start)).start();
	}

	/** The village that the game itself has started in the same chunk. */
	private static Found find(ServerLevel level, StructureStart start) {
		CornMazePiece maze = CornMazePiece.of(start);
		var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		StructureStart village = level.getChunk(start.getChunkPos().x(), start.getChunkPos().z()).getAllStarts().values().stream().filter(other -> other.isValid() && structures.wrapAsHolder(other.getStructure()).is(StructureTags.VILLAGE))
				.findFirst().orElseThrow(() -> new AssertionError("There is no village at " + start.getChunkPos()));
		BoundingBox corn = Mazes.corn(maze);
		int distance = village.getPieces().stream().map(piece -> piece.getBoundingBox()).mapToInt(box -> Math.max(Math.max(corn.minX() - box.maxX(), box.minX() - corn.maxX()), Math.max(corn.minZ() - box.maxZ(), box.minZ() - corn.maxZ()))).min().orElseThrow();
		check(distance > 6 && distance <= 32, "The village is " + distance + " blocks away from the maze at " + maze.middle());
		String kind = structures.getKey(village.getStructure()).getPath();
		System.out.println("PLAYTHROUGH measured: a maze at " + maze.middle().toShortString() + " with the way in in the " + maze.entranceSide() + ", " + distance + " blocks beside a " + kind + " of " + village.getPieces().size() + " pieces");
		return new Found(maze, kind, village.getBoundingBox());
	}

	/** Builds the land around the nearest ones and looks at it. The nicest is for the films. */
	private void lookAtMany(String seed) {
		BlockPos spawn = onServer(level -> player().blockPosition());
		List<Found> all = new ArrayList<>();
		List<String> problems = new ArrayList<>();

		for (int i = 0; i < MAZES; i++) {
			all.add(onServer(level -> {
				StructureStart start = findNext(level, spawn, all);
				check(start != null, "There are only " + all.size() + " mazes");
				long time = System.nanoTime();
				chunks(start.getBoundingBox()).forEach(chunk -> {
					level.getChunk(chunk.x(), chunk.z());
					level.setChunkForced(chunk.x(), chunk.z(), true);
				});
				System.out.println("PLAYTHROUGH measured: " + chunks(start.getBoundingBox()).size() + " chunks in " + (System.nanoTime() - time) / 1000000 + " ms");
				return find(level, start);
			}));
		}

		context.waitTicks(20);
		server(level -> all.forEach(each -> problems.addAll(inspect(level, each))));

		for (int i = 0; i < all.size(); i++) {
			this.found = all.get(i);
			String name = "maze-in-the-world-" + seed + "-" + (i + 1);
			watch(at(HALF, 30.0, SIZE + 22.0), at(HALF, 0.0, HALF + 2.0));
			context.waitTicks(40);
			world.getConnection().waitForChunksRender();
			photograph(name + "-from-above");
			watch(at(HALF + 10.0, 7.0, SIZE + 13.0), at(HALF, 0.0, SIZE - 3.0));
			photograph(name);
			photographFromBehind(name);
		}

		this.found = onServer(level -> all.stream().filter(each -> each.village.equals("village_plains")).min(Comparator.comparingInt(each -> bumps(level, each))).orElse(all.getFirst()));
		server(level -> all.forEach(each -> chunks(each.maze.getBoundingBox()).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false))));
		check(problems.isEmpty(), String.join("; ", problems));
	}

	private void photographFromBehind(String name) {
		watch(at(-9.0, 9.0, -9.0), at(HALF - 4.0, 0.0, HALF - 6.0));
		photograph(name + "-from-behind");
	}

	/** How much the land goes up and down from the maze to the village and around both, and how many trees there are. */
	private static int bumps(ServerLevel level, Found found) {
		BoundingBox corn = Mazes.corn(found.maze);
		int bumps = 0;

		for (int x = Math.min(corn.minX(), found.houses.minX()); x <= Math.max(corn.maxX(), found.houses.maxX()); x += 4) {
			for (int z = Math.min(corn.minZ(), found.houses.minZ()); z <= Math.max(corn.maxZ(), found.houses.maxZ()); z += 4) {
				bumps += Math.abs(Structures.surface(level, x, z).getY() - found.maze.middle().getY());
			}
		}

		return bumps;
	}

	private static List<String> inspect(ServerLevel level, Found found) {
		CornMazePiece maze = found.maze;
		String where = " at the maze at " + maze.middle().toShortString();
		List<String> problems = new ArrayList<>(Mazes.inspect(level, maze).stream().limit(10).toList());
		BoundingBox corn = Mazes.corn(maze);
		Structures.remains(level, new BlockPos(corn.minX() - 4, maze.middle().getY() - 6, corn.minZ() - 4), new BlockPos(corn.maxX() + 4, maze.middle().getY() + 30, corn.maxZ() + 4), corn).stream().limit(5).forEach(problems::add);
		Map<Integer, Integer> strip = Mazes.steps(level, maze, 1, 5);
		Map<Integer, Integer> edge = Mazes.steps(level, maze, 6, 6);
		Map<Integer, Integer> land = Mazes.steps(level, maze, 7, 8);
		int lowest = Integer.MAX_VALUE;
		int highest = Integer.MIN_VALUE;
		List<String> water = new ArrayList<>();

		for (int x = -5; x < SIZE + 5; x++) {
			for (int z = -5; z < SIZE + 5; z++) {
				BlockPos ground = maze.at(x, z);

				if (Mazes.isInside(x, z)) {
					lowest = Math.min(lowest, ground.getY());
					highest = Math.max(highest, ground.getY());
				}

				ground = ground.atY(Structures.ground(level, ground));

				if (!level.getFluidState(ground.above()).isEmpty()) {
					water.add(ground.above().toShortString());
				}
			}
		}

		if (Collections.max(strip.keySet()) > 1) {
			problems.add("there are steps of " + strip + " around it, like " + Mazes.tooHigh(level, maze));
		}

		if (!water.isEmpty()) {
			problems.add("there is water at " + water);
		}

		System.out.println("PLAYTHROUGH measured: " + Mazes.walk(level, maze) + where + ", the ground goes up and down by " + (highest - lowest) + ", steps around it " + strip + ", from there to the land " + edge + ", in the land " + land + ", "
				+ problems.size() + " problems");
		return problems.stream().map(problem -> problem + where).toList();
	}

	// Places in it, as if the way in was in the south

	/** From the corner in the northwest, so that whole numbers are the middles of blocks. */
	private Vec3 at(double x, double y, double z) {
		CornMazePiece maze = this.found.maze;
		Direction out = maze.entranceSide();
		Direction left = out.getCounterClockWise();
		return Vec3.atBottomCenterOf(maze.middle().above()).add(left.getStepX() * (x - HALF) + out.getStepX() * (z - HALF), y, left.getStepZ() * (x - HALF) + out.getStepZ() * (z - HALF));
	}

	private void watch(Vec3 eyes, Vec3 target) {
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(eyes.x, eyes.y - 1.62, eyes.z);
		});
		context.waitTicks(5);
		lookAt(target);
		context.waitTicks(5);
	}

	private void hideHud() {
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	/** The next pictures of a clip that began with a 0. */
	private void roll(String name, int ticks) {
		for (int i = 0; i < ticks; i++) {
			clearToasts();
			filmLong(name, this.frames++);
			context.waitTick();
		}
	}

	// The commands

	private int execute(String command, Vec3 from) {
		return onServer(level -> {
			try {
				long time = System.nanoTime();
				int result = level.getServer().getCommands().getDispatcher().execute(command, level.getServer().createCommandSourceStack().withLevel(level).withPosition(from).withSuppressedOutput());
				System.out.println("PLAYTHROUGH measured: /" + command + " says " + result + " after " + (System.nanoTime() - time) / 1000000 + " ms");
				return result;
			} catch (CommandSyntaxException problem) {
				throw new AssertionError("/" + command + " does not work: " + problem.getMessage());
			}
		});
	}

	/** From a place nobody was at before. */
	private void useCommands() {
		Vec3 from = Vec3.atCenterOf(this.found.maze.middle().offset(1800, 0, -1500));
		goTo(Level.OVERWORLD, from.x, 200.0, from.z);
		int distance = execute("locate structure quality_of_life:corn_maze", from);
		// The game goes by the chunks where they start, and this here by where they are.
		boolean isMaze = onServer(level -> {
			List<Found> near = new ArrayList<>();

			for (int i = 0; i < 6; i++) {
				StructureStart start = findNext(level, BlockPos.containing(from), near);
				near.add(find(level, start));
			}

			System.out.println("PLAYTHROUGH measured: the nearest mazes are " + near.stream().map(each -> (int) Math.hypot(each.maze.middle().getX() - from.x, each.maze.middle().getZ() - from.z)).toList() + " blocks away");
			return near.stream().anyMatch(each -> Math.abs(Math.hypot(each.maze.middle().getX() - Math.floor(from.x), each.maze.middle().getZ() - Math.floor(from.z)) - distance) < 2.0);
		});
		check(isMaze, "/locate says " + distance + " blocks, and there is no maze");
		Found nearest = onServer(level -> find(level, findNext(level, BlockPos.containing(from), List.of())));
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(from.x, 300.0, from.z);
		});
		context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.FULL));

		try {
			long time = System.nanoTime();
			context.runOnClient(client -> client.player.connection.sendCommand("teleport corn_maze"));
			waitUntil(level -> player().position().distanceTo(Vec3.atCenterOf(nearest.maze.middle())) < 40.0, 200, "/teleport corn_maze did not lead to " + nearest.maze.middle());
			System.out.println("PLAYTHROUGH measured: /teleport took " + (System.nanoTime() - time) / 1000000 + " ms");
			context.waitTicks(40);
			world.getConnection().waitForChunksRender();
			photographWithHud("maze-command");
		} finally {
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
		}

		server(level -> {
			check(player().onGround() && player().getHealth() == player().getMaxHealth() && level.noCollision(player()), "The player fell or is stuck at " + player().position());
			CornMazePiece maze = nearest.maze;
			Vec3 gate = Vec3.atBottomCenterOf(maze.at(maze.plan().entrance(), SIZE - 1)).lerp(Vec3.atBottomCenterOf(maze.at(maze.plan().entrance() + 1, SIZE - 1)), 0.5).add(0.0, 2.3, 0.0);
			Vec3 way = gate.subtract(player().getEyePosition());
			check(way.length() < 8.0 && player().getLookAngle().dot(way.normalize()) > 0.95, "The player does not look into the maze, which is " + way + " away");
		});
	}

	/** On land where there is no village. */
	private void placeByHand() {
		BlockPos place = onServer(level -> IntStream.range(10, 100).mapToObj(i -> this.found.maze.middle().offset(64 * i, 0, 64 * i))
				.filter(pos -> Mazes.structure(level).value().biomes().contains(level.getBiome(pos.atY(level.getMaxY()))) && Structures.surface(level, pos.getX(), pos.getZ()).getY() > level.getSeaLevel() + 2).findFirst().orElseThrow());
		goTo(Level.OVERWORLD, place.getX(), 200.0, place.getZ());
		ChunkPos chunk = ChunkPos.containing(place);
		Found before = this.found;
		// The game doesn't remember what this command has built, but it always builds the same.
		this.found = onServer(level -> {
			var chunks = level.getChunkSource();
			StructureStart start = new Structures.World(level, chunks.getGenerator(), chunks.randomState(), level.getSeed(), level).ask(Mazes.structure(level), chunk, biome -> true);
			return new Found(CornMazePiece.of(start), "", null);
		});
		execute("place structure quality_of_life:corn_maze " + place.getX() + " 64 " + place.getZ(), Vec3.atCenterOf(place));
		watch(at(HALF, 32.0, SIZE + 18.0), at(HALF, 0.0, HALF + 2.0));
		context.waitTicks(40);
		photograph("maze-placed-by-hand");
		BlockPos middle = this.found.maze.middle();
		List<String> problems = onServer(level -> {
			List<String> all = new ArrayList<>(inspect(level, this.found));
			all.addAll(Structures.remains(level, middle.offset(-HALF - 12, -6, -HALF - 12), middle.offset(HALF + 12, 30, HALF + 12), Mazes.corn(this.found.maze)));
			return all;
		});
		this.found = before;
		check(problems.isEmpty(), String.join("; ", problems));
	}

	// The films

	private void flyAround() {
		goTo(Level.OVERWORLD, this.found.maze.middle().getX(), 150.0, this.found.maze.middle().getZ());
		command("time set noon");
		setRenderDistance(8);
		Vec3 village = Vec3.atBottomCenterOf(this.found.houses.getCenter());
		Vec3 maze = at(HALF, 0.0, HALF);
		// From the side, so that the village is next to the maze and not behind it.
		double side = Math.atan2(village.z - maze.z, village.x - maze.x);
		Vec3 target = maze.lerp(new Vec3(village.x, maze.y, village.z), 0.2);
		this.frames = 0;
		hideHud();

		for (int i = 0; i < 120; i++) {
			double angle = side + Math.toRadians(215.0 - 100.0 * i / 119);
			Vec3 eyes = target.add(Math.cos(angle) * 42.0, 27.0, Math.sin(angle) * 42.0);

			if (i == 0) {
				watch(eyes, target);
				context.waitTicks(700);
			}

			server(level -> player().teleportTo(eyes.x, eyes.y - 1.62, eyes.z));
			context.waitTicks(2);
			lookAt(target);
			context.waitTick();
			filmOne("maze-1-from-above", this.frames++);
			context.waitTick();
		}

		hideHud();
		setRenderDistance(5);
	}

	private void setRenderDistance(int chunks) {
		context.runOnClient(client -> {
			client.options.renderDistance().set(chunks);
			// Or the server would never send more land than before.
			client.options.broadcastOptions();
		});
		context.waitTicks(20);
	}

	/** The columns one walks over, from the path outside to the room in the middle. */
	private List<Vec3> findWay() {
		CornMazePiece maze = this.found.maze;
		record Spot(int x, int z) {
		}

		Map<Spot, Spot> before = new HashMap<>();
		// Between two columns one walks in the middle of a path, and all crossings have their middle there.
		Spot start = new Spot(maze.plan().entrance(), SIZE - 3);
		ArrayDeque<Spot> waiting = new ArrayDeque<>(List.of(start));
		before.put(start, start);
		Spot goal = null;

		while (goal == null) {
			Spot spot = waiting.poll();
			check(spot != null, "There is no way to the middle");

			if (spot.x >= 10 && spot.x <= 13 && spot.z >= 10 && spot.z <= 13) {
				goal = spot;
			}

			for (Direction side : Direction.Plane.HORIZONTAL) {
				Spot next = new Spot(spot.x + 3 * side.getStepX(), spot.z + 3 * side.getStepZ());
				// The wall between the two cells, if there is one.
				int wallX = spot.x + (side.getStepX() > 0 ? 2 : side.getStepX());
				int wallZ = spot.z + (side.getStepZ() > 0 ? 2 : side.getStepZ());

				if (Mazes.isInside(next.x, next.z) && !maze.plan().isWall(wallX, wallZ) && !before.containsKey(next)) {
					before.put(next, spot);
					waiting.add(next);
				}
			}
		}

		List<Vec3> way = new ArrayList<>();

		for (Spot spot = goal; !spot.equals(start); spot = before.get(spot)) {
			way.addFirst(at(spot.x + 0.5, 0.0, spot.z + 0.5));
		}

		way.addFirst(at(start.x + 0.5, 0.0, start.z + 0.5));
		way.addFirst(at(start.x + 0.5, 0.0, SIZE + 3.5));

		// Around the scarecrow, until one sees its face.
		if (goal.z < HALF) {
			way.add(at(goal.x < HALF ? HALF - 1.8 : HALF + 1.8, 0.0, HALF + 0.7));
		}

		way.add(at(HALF, 0.0, HALF + 1.7));
		return way;
	}

	/** On foot and with the eyes on the path ahead. */
	private void walkToTheMiddle() {
		goTo(Level.OVERWORLD, this.found.maze.middle().getX(), 150.0, this.found.maze.middle().getZ());
		command("time set noon");
		List<Vec3> way = findWay();
		Vec3 start = way.getFirst();
		server(level -> {
			player().setGameMode(GameType.CREATIVE);
			player().getAbilities().flying = false;
			player().onUpdateAbilities();
			player().getInventory().clearContent();
			BlockPos ground = BlockPos.containing(start);
			player().teleportTo(start.x, Structures.ground(level, ground) + 1.0, start.z);
		});
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();
		turnTo(way.get(1), 8.0F, 1.0F);
		context.waitTicks(10);
		this.frames = 0;
		String clip = "maze-2-walking-in";
		hideHud();
		roll(clip, 6);
		context.getInput().holdKey(options -> options.keyUp);
		int ticks = 0;

		try {
			for (int i = 1; i < way.size(); i++) {
				Vec3 goal = way.get(i);
				double reach = i >= way.size() - 2 ? 0.4 : 0.9;

				while (onServer(level -> player().position().subtract(goal).horizontalDistance()) > reach) {
					check(++ticks < 1500, "They are stuck at " + onServer(level -> player().position()) + " on the way to " + goal);
					turnTo(goal, 8.0F, 0.3F);

					if (ticks % 2 == 0) {
						filmLong(clip, this.frames++);
					}

					context.waitTick();
				}
			}
		} finally {
			context.getInput().releaseKey(options -> options.keyUp);
		}

		System.out.println("PLAYTHROUGH measured: to walk to the middle takes " + ticks + " ticks, through " + this.found.maze.plan().way() + " cells");

		Vec3 barrel = Vec3.atBottomCenterOf(barrel());

		for (int i = 0; i < 50; i++) {
			if (i < 26) {
				turnTo(at(HALF, 0.0, HALF), -18.0F, 0.2F);
			} else {
				turnTo(barrel, 8.0F, 0.2F);
			}

			filmLong(clip, this.frames++);
			context.waitTick();
		}

		hideHud();
		watch(at(HALF - 0.8, 2.0, HALF + 2.2), at(HALF + 0.2, 1.3, HALF - 0.5));
		photograph("maze-scarecrow");
		watch(at(HALF, 6.2, HALF + 3.8), at(HALF, 0.6, HALF - 0.2));
		photograph("maze-room");
	}

	private BlockPos barrel() {
		CornMazePiece maze = this.found.maze;
		return onServer(level -> maze.plan().corners().stream().map(corner -> maze.at(corner.x(), corner.z()).above(2)).filter(pos -> level.getBlockState(pos).is(Blocks.BARREL)).findFirst().orElseThrow());
	}

	private void openBarrel() {
		BlockPos barrel = barrel();
		Vec3 feet = Vec3.atBottomCenterOf(barrel.below()).lerp(at(HALF, 0.0, HALF), 0.45);
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(feet.x, barrel.getY() - 1.0, feet.z);
		});
		context.waitTicks(10);
		lookAt(Vec3.atCenterOf(barrel));
		context.waitTicks(5);
		photographWithHud("maze-in-front-of-the-barrel");
		context.getInput().pressKey(options -> options.keyUse);
		context.waitForScreen(ContainerScreen.class);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(5);
		photographWithHud("maze-barrel");
		int corn = onServer(level -> player().containerMenu.slots.stream().limit(27).filter(slot -> slot.getItem().is(Corn.CORN)).mapToInt(slot -> slot.getItem().getCount()).sum());
		server(level -> player().closeContainer());
		context.waitTicks(5);
		check(corn >= 3, "There are " + corn + " ears of corn in the barrel");
	}

	// Saved and loaded

	private BlockPos plant(int age) {
		return BlockPos.containing(at(2.0 * age, 40.0, -3.0)).atY(this.found.maze.middle().getY() + 40);
	}

	/** In the air, so that nothing is in the way. */
	private void plantField() {
		server(level -> {
			for (int age = 0; age <= CornCropBlock.MAX_AGE; age++) {
				BlockState state = Corn.CROP.defaultBlockState().setValue(CornCropBlock.AGE, age);
				level.setBlockAndUpdate(plant(age).below(), Blocks.FARMLAND.defaultBlockState());
				level.setBlock(plant(age), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);

				if (age >= CornCropBlock.TALL_AGE) {
					level.setBlock(plant(age).above(), state.setValue(CornCropBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		});
		command("gamerule random_tick_speed 0");
		context.waitTicks(5);
	}

	private void comeBack() {
		goTo(Level.OVERWORLD, this.found.maze.middle().getX(), 150.0, this.found.maze.middle().getZ());
		server(level -> {
			List<String> problems = new ArrayList<>();

			for (int age = 0; age <= CornCropBlock.MAX_AGE; age++) {
				BlockState state = level.getBlockState(plant(age));
				BlockState above = level.getBlockState(plant(age).above());
				boolean isTall = above.is(Corn.CROP) && above.getValue(CornCropBlock.HALF) == DoubleBlockHalf.UPPER && above.getValue(CornCropBlock.AGE) == age;

				if (!state.is(Corn.CROP) || state.getValue(CornCropBlock.AGE) != age || isTall != age >= CornCropBlock.TALL_AGE) {
					problems.add("the plant of the age " + age + " is " + state + " below " + above);
				}
			}

			problems.addAll(Mazes.inspect(level, this.found.maze));
			StructureStart start = findNext(level, this.found.maze.middle(), List.of());
			check(start != null && CornMazePiece.of(start).middle().equals(this.found.maze.middle()), "The command doesn't find the maze in the saved world");
			check(problems.isEmpty(), "After loading: " + String.join("; ", problems));
		});
		this.context.runOnClient(client -> client.player.connection.sendCommand("teleport corn_maze"));
		waitUntil(level -> player().position().distanceTo(at(HALF, 0.0, SIZE)) < 30.0, 200, "/teleport corn_maze did not work in the saved world");
	}
}
