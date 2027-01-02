package qualityoflife.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.building.BuildingPiece;
import qualityoflife.building.BuildingSearch;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.shroom.MushroomHutPiece;
import qualityoflife.shroom.Shroomlord;
import qualityoflife.shroom.Shrooms;

/** Finds the hut of a mushroom island, looks at everything in it, and puts a cap on the spore heart. */
public class MushroomHutPlaythroughTest extends Playthrough {
	private StructureStart start;
	/** The middle of the floor. */
	private BlockPos middle;
	private Direction door;
	/** To the right of whoever walks out. */
	private Direction side;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("mushroom hut")) {
			return;
		}

		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("mushrooms");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setDifficulty(Difficulty.NORMAL);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			// Or the answers to all the commands would cover the pictures.
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			context.waitTicks(5);
			step("typing the command", this::typeCommand);
			step("the command at the spawn", this::useCommandAtSpawn);
			step("finding an island and its hut", this::findHut);
			step("one hut on the island", this::countHuts);
			step("the hut stands", this::checkHut);
			step("around the hut", this::photographOutside);
			step("walking in", this::walkIn);
			step("inside the hut", this::photographInside);
			step("opening a chest", this::openChest);
			step("the spore heart", this::filmHeart);
			step("a stem is missing", this::tryWithoutStem);
			step("in adventure mode", this::tryAsAdventurer);
			step("a cap from the other hand, sneaking", this::useCapSneaking);
			step("a cap on the heart", this::useCap);
			step("he awakens, from the side", this::filmAwakening);
			step("the command in the nether", this::useCommandInNether);
		}

		finish();
	}

	private static Structure hut(ServerLevel level) {
		return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(ResourceKey.create(Registries.STRUCTURE, QualityOfLife.id("mushroom_hut"))).value();
	}

	private static boolean isIsland(ServerLevel level, ChunkPos chunk) {
		return level.getUncachedNoiseBiome(QuartPos.fromBlock(chunk.getMiddleBlockX()), QuartPos.fromBlock(level.getSeaLevel()), QuartPos.fromBlock(chunk.getMiddleBlockZ())).is(Biomes.MUSHROOM_FIELDS);
	}

	// The command that leads to it

	private void typeCommand() {
		context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.FULL));

		try {
			context.getInput().pressKey(options -> options.keyCommand);
			context.waitForScreen(ChatScreen.class);
			context.getInput().typeChars("teleport mush");
			context.waitTicks(5);
			photographWithHud("shroom-hut-command-while-typing");

			for (String text : List.of("teleport ", "teleport mush", "tp ", "tp mush")) {
				check(context.computeOnClient(client -> {
					ClientPacketListener connection = client.player.connection;
					return connection.getCommands().getCompletionSuggestions(connection.getCommands().parse(text, connection.getSuggestionsProvider())).join().getList().stream()
							.anyMatch(suggestion -> suggestion.getText().equals("mushroom_hut"));
				}), "The game does not suggest the hut after /" + text);
			}
		} finally {
			context.setScreen(() -> null);
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
		}
	}

	private void useCommandAtSpawn() {
		useCommand("teleport mushroom_hut", BlockPos.containing(onServer(level -> player().position())), "shroom-hut-command-from-the-spawn");
	}

	private void useCommandInNether() {
		// On its roof, where nothing is in the way.
		goTo(Level.NETHER, 200.5, 128.0, -150.5);
		// A portal there would lead to a place with 8 times these numbers.
		useCommand("tp mushroom_hut", new BlockPos(1604, 128, -1204), "shroom-hut-command-from-the-nether");
	}

	/** As if somebody had typed it. Then they should stand in front of the nearest hut and look at it. */
	private void useCommand(String command, BlockPos from, String picture) {
		command("time set noon");
		command("weather clear");
		server(level -> {
			player().getInventory().clearContent();
			player().setGameMode(GameType.SURVIVAL);
		});
		BlockPos goal = onServer(level -> {
			long time = System.nanoTime();
			BuildingSearch.Result result = BuildingSearch.in(level.getServer().overworld(), Shrooms.HUT.key()).find(from, hut -> true);
			System.out.println("PLAYTHROUGH measured: the search from " + from.toShortString() + " took " + (System.nanoTime() - time) / 1000000 + " ms");
			return result.start() == null ? null : BuildingPiece.of(result.start()).middle();
		});
		check(goal != null, "No hut anywhere around " + from);
		context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.FULL));

		try {
			long time = System.nanoTime();
			context.runOnClient(client -> client.player.connection.sendCommand(command));
			waitUntil(level -> player().level().dimension() == Level.OVERWORLD && player().position().distanceTo(Vec3.atCenterOf(goal)) < 60.0, 200, "/" + command + " did not lead to " + goal);
			System.out.println("PLAYTHROUGH measured: with the hut at " + goal.toShortString() + " the whole command took " + (System.nanoTime() - time) / 1000000 + " ms");
			Vec3 arrival = onServer(level -> player().position());
			// Whoever arrives in the air would fall meanwhile.
			context.waitTicks(40);
			world.getConnection().waitForChunksRender();
			photographWithHud(picture + "-message");
			checkArrival(goal, arrival);
		} finally {
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
		}

		photograph(picture);
	}

	private void checkArrival(BlockPos goal, Vec3 arrival) {
		server(ignored -> {
			ServerLevel level = here();
			Vec3 feet = player().position();
			StructureStart hut = level.structureManager().getStructureAt(goal.above(3), hut(level));
			check(hut.isValid() && BuildingPiece.of(hut).middle().equals(goal) && level.getBlockState(goal.above(2)).is(Shrooms.SPORE_HEART), "There is no hut at " + goal);
			Direction exit = hut.getPieces().getFirst().getRotation().rotate(Direction.SOUTH);
			Vec3 way = feet.subtract(Vec3.atBottomCenterOf(goal.above()));
			double along = way.x * exit.getStepX() + way.z * exit.getStepZ();
			BoundingBox box = hut.getBoundingBox();
			double outside = Math.max(Math.max(box.minX() - feet.x, feet.x - box.maxX() - 1), Math.max(box.minZ() - feet.z, feet.z - box.maxZ() - 1));
			BlockPos ground = player().getOnPos();
			System.out.println("PLAYTHROUGH measured: the player arrived at " + feet + ", " + way + " from the middle of the hut, whose door is in the " + exit + ", on " + level.getBlockState(ground));
			check(feet.distanceTo(arrival) < 0.5 && player().onGround(), "The player fell or was pushed from " + arrival + " to " + feet);
			check(along > 9.5 && outside < 25.0, "The player is at " + feet + ", and the hut is at " + box);
			check(level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP), "The player stands on " + level.getBlockState(ground));
			check(level.noCollision(player()) && !level.containsAnyLiquid(player().getBoundingBox()), "The player is stuck or wet at " + feet);
			Vec3 entrance = Vec3.atBottomCenterOf(goal.above()).relative(exit, 9.0).add(0.0, 2.0, 0.0);
			double angle = Math.toDegrees(Math.acos(Math.min(1.0, player().getLookAngle().dot(entrance.subtract(player().getEyePosition()).normalize()))));
			check(angle < 20.0, "The player looks " + angle + " degrees past the door");
		});
	}

	// Finding it, as a player would

	private void findHut() {
		BlockPos island = onServer(level -> {
			for (int radius : new int[] {6400, 16000}) {
				var found = level.findClosestBiome3d(biome -> biome.is(Biomes.MUSHROOM_FIELDS), new BlockPos(0, 64, 0), radius, 64, 64);

				if (found != null) {
					return found.getFirst();
				}
			}

			return null;
		});
		check(island != null, "No mushroom island in this world");
		long time = System.nanoTime();
		BlockPos found = onServer(level -> level.findNearestMapStructure(HolderSet.direct(List.of(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).wrapAsHolder(hut(level)))), island, 100, false));
		check(found != null, "No hut near the island at " + island);
		System.out.println("PLAYTHROUGH measured: an island at " + island + ", the nearest hut at " + found + ", after " + (System.nanoTime() - time) / 1000000 + " ms");

		// The command tells how far away it is.
		int distance = onServer(level -> {
			try {
				return level.getServer().getCommands().getDispatcher().execute("locate structure quality_of_life:mushroom_hut",
						level.getServer().createCommandSourceStack().withLevel(level).withPosition(Vec3.atCenterOf(island)).withSuppressedOutput());
			} catch (CommandSyntaxException problem) {
				throw new AssertionError("The command does not find it: " + problem.getMessage());
			}
		});
		int expected = (int) Math.hypot(found.getX() - island.getX(), found.getZ() - island.getZ());
		check(Math.abs(distance - expected) <= 2, "The command finds one " + distance + " blocks away instead of " + expected);

		goTo(Level.OVERWORLD, found.getX() + 0.5, 130.0, found.getZ() + 0.5);
		server(level -> {
			start = level.getChunk(found).getStartForStructure(hut(level));
			check(start != null && start.isValid(), "No hut starts at " + found);
			MushroomHutPiece piece = (MushroomHutPiece) start.getPieces().getFirst();
			middle = piece.middle();
			door = piece.getRotation().rotate(Direction.SOUTH);
			side = door.getClockWise();
		});
		System.out.println("PLAYTHROUGH measured: the middle of the floor is at " + middle + ", the door is in the " + door);
		// Whatever is far away from where the search ended.
		goTo(Level.OVERWORLD, middle.getX() + 0.5, 130.0, middle.getZ() + 0.5);
	}

	/** Asks the game about every chunk of the island, without building all of them. */
	private void countHuts() {
		server(level -> {
			Set<ChunkPos> island = new HashSet<>();
			ArrayDeque<ChunkPos> waiting = new ArrayDeque<>(List.of(ChunkPos.containing(middle)));
			island.add(ChunkPos.containing(middle));

			while (!waiting.isEmpty() && island.size() < 20000) {
				ChunkPos.rangeClosed(waiting.poll(), 1).filter(next -> !island.contains(next) && isIsland(level, next)).forEach(next -> {
					island.add(next);
					waiting.add(next);
				});
			}

			List<ChunkPos> huts = island.stream().filter(chunk -> {
				StructureStart start = level.getChunk(chunk.x(), chunk.z(), ChunkStatus.STRUCTURE_STARTS).getStartForStructure(hut(level));
				return start != null && start.isValid();
			}).toList();
			System.out.println("PLAYTHROUGH measured: the island has " + island.size() + " chunks, and huts start in " + huts);
			check(huts.equals(List.of(start.getChunkPos())), "The island has huts in " + huts);
		});
	}

	private void checkHut() {
		server(level -> {
			check(level.getBlockState(middle.above(2)).is(Shrooms.SPORE_HEART), "No heart, but " + level.getBlockState(middle.above(2)));

			for (BlockPos pos : List.of(middle.above(1), middle.above(2).relative(side), middle.above(2).relative(side, -1))) {
				check(level.getBlockState(pos).is(Blocks.MUSHROOM_STEM), "No stem, but " + level.getBlockState(pos));
			}

			check(chests(level).size() == 3, chests(level).size() + " chests");
			check(level.structureManager().getStructureAt(middle.above(3), hut(level)).isValid(), "The game does not know that this is the hut");

			for (int up = 3; up <= 10; up++) {
				check(level.getBlockState(middle.above(up)).isAir(), level.getBlockState(middle.above(up)) + " above the heart");
			}

			int hanging = 0;
			StringBuilder ground = new StringBuilder();

			for (BlockPos floor : BlockPos.betweenClosed(middle.offset(-11, 0, -11), middle.offset(11, 0, 11))) {
				if (floor.distSqr(middle) <= 121 && level.getBlockState(floor.below()).getCollisionShape(level, floor.below()).isEmpty()) {
					hanging++;
				}
			}

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				BlockPos pos = middle.relative(direction, 16);
				ground.append(' ').append(direction).append(' ').append(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) - 1 - middle.getY());
			}

			int darkest = 15;
			int places = 0;
			int light = 0;

			for (BlockPos floor : BlockPos.betweenClosed(middle.offset(-7, 0, -7), middle.offset(7, 0, 7))) {
				BlockPos pos = floor.above();

				if (floor.distSqr(middle) <= 49 && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
					int here = level.getBrightness(LightLayer.BLOCK, pos);
					darkest = Math.min(darkest, here);
					light += here;
					places++;
				}
			}

			System.out.println("PLAYTHROUGH measured: light on the floor at least " + darkest + ", on average " + (float) light / places);
			// About 7 is expected. Monsters would only come at 0, but it should also look cozy.
			check(darkest >= 5, "Too dark in the hut: " + darkest);
			System.out.println("PLAYTHROUGH measured: the ground around the hut, compared with its floor:" + ground);
			check(hanging == 0, hanging + " blocks of the floor hang in the air");

			// Nothing grew into the room or the doorway.
			for (int along = 0; along <= 12; along++) {
				for (int across = -1; across <= 1; across++) {
					for (int up = 3; up <= 4; up++) {
						BlockPos pos = middle.relative(door, along).relative(side, across).above(up);
						check(level.getBlockState(pos).getCollisionShape(level, pos).isEmpty(), level.getBlockState(pos) + " in the way");
					}
				}
			}
		});
	}

	private List<ChestBlockEntity> chests(ServerLevel level) {
		List<ChestBlockEntity> chests = new ArrayList<>();
		BlockPos.betweenClosed(middle.offset(-9, 0, -9), middle.offset(9, 8, 9)).forEach(pos -> {
			if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
				chests.add(chest);
			}
		});
		return chests;
	}

	// Looking at it

	/** A place in the hut: this many blocks towards the door, to its right as seen from inside, and above the floor. */
	private Vec3 at(double along, double across, double up) {
		return Vec3.atBottomCenterOf(middle.above()).add(door.getStepX() * along + side.getStepX() * across, up, door.getStepZ() * along + side.getStepZ() * across);
	}

	/** Nobody sees this one, and walls are no obstacle. */
	private void watchFrom(Vec3 eyes, Vec3 target) {
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(eyes.x, eyes.y - player().getEyeHeight(), eyes.z);
		});
		context.waitTicks(5);
		lookAt(target);
		context.waitTicks(5);
	}

	private void stand(GameType mode, Vec3 feet, Vec3 target, ItemStack main, ItemStack off) {
		server(level -> {
			player().getInventory().clearContent();
			player().setGameMode(mode);
			player().getAbilities().flying = false;
			player().onUpdateAbilities();
			player().removeAllEffects();
			player().setHealth(player().getMaxHealth());
			player().teleportTo(feet.x, feet.y, feet.z);
			player().setItemInHand(InteractionHand.MAIN_HAND, main);
			player().setItemInHand(InteractionHand.OFF_HAND, off);
		});
		context.waitTicks(8);
		lookAt(target);
		context.waitTicks(5);
	}

	private void filmWithoutHud(String name, int ticks, int picturesPerTick) {
		context.getInput().pressKey(InputConstants.KEY_F1);
		film(name, ticks, picturesPerTick);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	private void photographOutside() {
		command("time set noon");
		command("weather clear");
		watchFrom(at(24.0, 10.0, 7.0), at(0.0, 0.0, 6.0));
		photograph("shroom-hut-front");
		watchFrom(at(-14.0, 26.0, 12.0), at(0.0, 0.0, 6.0));
		photograph("shroom-hut-side");
		watchFrom(at(-24.0, -12.0, 9.0), at(0.0, 0.0, 6.0));
		photograph("shroom-hut-back");
		watchFrom(at(50.0, -40.0, 40.0), at(0.0, 0.0, 4.0));
		photograph("shroom-hut-from-far-above");
		watchFrom(at(19.0, 1.0, 1.7), at(0.0, 0.0, 4.0));
		photograph("shroom-hut-from-the-ground");
		command("time set midnight");
		watchFrom(at(22.0, 7.0, 4.0), at(0.0, 0.0, 5.0));
		photograph("shroom-hut-night");
		watchFrom(at(-14.0, 22.0, 10.0), at(0.0, 0.0, 5.0));
		photograph("shroom-hut-night-side");
		command("time set noon");
	}

	private void walkIn() {
		stand(GameType.SURVIVAL, at(12.0, 0.0, 0.1), at(0.0, 0.0, 1.6), ItemStack.EMPTY, ItemStack.EMPTY);
		context.getInput().holdKey(options -> options.keyUp);

		try {
			filmWithoutHud("shroom-hut-walking-in", 44, 1);
		} finally {
			context.getInput().releaseKey(options -> options.keyUp);
		}

		context.waitTicks(3);
		Vec3 feet = onServer(level -> player().position());
		check(feet.distanceTo(at(0.0, 0.0, 0.0)) < 5.0 && Math.abs(feet.y - at(0.0, 0.0, 0.0).y) < 0.1, "The player stands at " + feet + " instead of in the middle, " + middle);
	}

	private void photographInside() {
		watchFrom(at(7.0, 0.5, 1.6), at(-6.0, 0.0, 2.2));
		photograph("shroom-hut-inside");
		watchFrom(at(4.0, -4.5, 1.6), at(-4.0, 4.0, 2.0));
		photograph("shroom-hut-inside-left");
		watchFrom(at(-4.0, 4.5, 1.6), at(4.0, -5.0, 2.0));
		photograph("shroom-hut-inside-right");
		watchFrom(at(4.0, 3.0, 0.8), at(-1.0, -1.0, 12.0));
		photograph("shroom-hut-ceiling");
		command("time set midnight");
		watchFrom(at(7.0, 0.5, 1.6), at(-6.0, 0.0, 2.2));
		photograph("shroom-hut-inside-at-night");
		command("time set noon");
		List<BlockPos> shelves = onServer(level -> BlockPos.betweenClosedStream(middle.offset(-9, 0, -9), middle.offset(9, 8, 9)).filter(pos -> level.getBlockEntity(pos) instanceof ShelfBlockEntity).map(BlockPos::immutable).toList());

		for (int i = 0; i < shelves.size(); i++) {
			BlockPos shelf = shelves.get(i);
			Direction front = onServer(level -> level.getBlockState(shelf).getValue(ShelfBlock.FACING));
			watchFrom(Vec3.atCenterOf(shelf).add(front.getStepX() * 1.1, 0.2, front.getStepZ() * 1.1), Vec3.atCenterOf(shelf));
			photograph("shroom-hut-shelf-" + (i + 1));
		}
	}

	private void openChest() {
		List<BlockPos> places = onServer(level -> chests(level).stream().map(BlockEntity::getBlockPos).toList());

		for (int i = 0; i < places.size(); i++) {
			BlockPos chest = places.get(i);
			Direction front = onServer(level -> level.getBlockState(chest).getValue(ChestBlock.FACING));
			stand(GameType.SURVIVAL, Vec3.atBottomCenterOf(chest).add(front.getStepX() * 1.6, 0.1, front.getStepZ() * 1.6), Vec3.atCenterOf(chest), ItemStack.EMPTY, ItemStack.EMPTY);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(12);
			check(onServer(level -> player().containerMenu instanceof ChestMenu), "Chest " + i + " did not open");
			photographWithHud("shroom-hut-chest-" + (i + 1));
			List<ItemStack> loot = onServer(level -> player().containerMenu.getItems().subList(0, 27).stream().filter(stack -> !stack.isEmpty()).map(ItemStack::copy).toList());
			System.out.println("PLAYTHROUGH measured: in chest " + (i + 1) + " " + loot);
			check(loot.stream().map(ItemStack::getItem).toList().containsAll(List.of(Mushrooms.SPORE_BALLS.get(MushroomType.BROWN), Mushrooms.SPORE_BALLS.get(MushroomType.RED))), "Not both kinds of spore balls: " + loot);
			server(level -> player().closeContainer());
			context.waitTicks(5);
		}
	}

	// The heart

	private void filmHeart() {
		watchFrom(at(2.6, 1.2, 2.4), at(0.0, 0.0, 1.5));
		photograph("shroom-hut-heart");
		filmWithoutHud("shroom-hut-heart-beats", 50, 1);
		watchFrom(at(3.5, 0.0, 4.5), at(0.0, 0.0, 1.5));
		filmWithoutHud("shroom-hut-heart-beats-from-above", 50, 1);
		stand(GameType.SURVIVAL, at(3.5, 0.0, 0.1), at(0.0, 0.0, 1.5), new ItemStack(Shrooms.SPORE_HEART_ITEM), ItemStack.EMPTY);
		photographWithHud("shroom-hut-heart-in-the-hand");
	}

	private List<Shroomlord> bosses(ServerLevel level) {
		return level.getEntitiesOfClass(Shroomlord.class, AABB.ofSize(at(0.0, 0.0, 2.0), 40.0, 30.0, 40.0));
	}

	private boolean isWhole(ServerLevel level) {
		return level.getBlockState(middle.above(2)).is(Shrooms.SPORE_HEART) && level.getBlockState(middle.above()).is(Blocks.MUSHROOM_STEM);
	}

	/** Puts the four blocks back, and removes whoever came. */
	private void rebuild() {
		server(level -> {
			bosses(level).forEach(Shroomlord::discard);

			for (BlockPos pos : List.of(middle.above(1), middle.above(2).relative(side), middle.above(2).relative(side, -1))) {
				level.setBlockAndUpdate(pos, Blocks.MUSHROOM_STEM.defaultBlockState());
			}

			level.setBlockAndUpdate(middle.above(2), Shrooms.SPORE_HEART.defaultBlockState());
		});
		context.waitTicks(5);
	}

	private ItemStack cap(MushroomType type) {
		return new ItemStack(Mushrooms.CAPS.get(type));
	}

	private void checkNotWorn() {
		check(onServer(level -> player().getItemBySlot(EquipmentSlot.HEAD).isEmpty()), "The cap is on the head");
	}

	private void tryWithoutStem() {
		rebuild();
		server(level -> level.setBlockAndUpdate(middle.above(2).relative(side), Blocks.AIR.defaultBlockState()));
		stand(GameType.SURVIVAL, at(3.0, 0.0, 0.1), at(0.0, 0.0, 1.5), cap(MushroomType.WARPED), ItemStack.EMPTY);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		photographWithHud("shroom-hut-heart-without-a-stem");
		check(onServer(level -> player().getMainHandItem().is(Mushrooms.CAPS.get(MushroomType.WARPED)) && isWhole(level) && bosses(level).isEmpty()), "Something happened without a stem");
		checkNotWorn();
		rebuild();
	}

	private void tryAsAdventurer() {
		rebuild();
		stand(GameType.ADVENTURE, at(3.0, 0.0, 0.1), at(0.0, 0.0, 1.5), cap(MushroomType.BROWN), ItemStack.EMPTY);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		check(onServer(level -> player().getMainHandItem().is(Mushrooms.CAPS.get(MushroomType.BROWN)) && isWhole(level) && bosses(level).isEmpty()), "Something happened in adventure mode");
		checkNotWorn();
	}

	private void useCapSneaking() {
		rebuild();
		stand(GameType.SURVIVAL, at(3.0, 0.0, 0.1), at(0.0, 0.0, 1.5), ItemStack.EMPTY, cap(MushroomType.BROWN));
		context.getInput().holdKey(options -> options.keyShift);

		try {
			context.waitTicks(6);
			// The eyes are lower now.
			lookAt(at(0.0, 0.0, 1.5));
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyUse);
			waitUntil(level -> bosses(level).size() == 1, 20, "He did not come");
		} finally {
			context.getInput().releaseKey(options -> options.keyShift);
		}

		check(onServer(level -> player().getOffhandItem().isEmpty()), "The cap is still there");
		checkNotWorn();
	}

	private void useCap() {
		rebuild();
		stand(GameType.SURVIVAL, at(4.0, 0.0, 0.1), at(0.0, 0.0, 1.5), cap(MushroomType.RED), ItemStack.EMPTY);
		context.getInput().pressKey(options -> options.keyUse);
		film("shroom-hut-awakening-through-your-eyes", 50, 2);
		List<Shroomlord> bosses = onServer(this::bosses);
		check(bosses.size() == 1, bosses.size() + " came");
		check(bosses.getFirst().position().distanceTo(at(0.0, 0.0, 0.0)) < 3.0, "He is at " + bosses.getFirst().position());
		check(onServer(level -> !isWhole(level) && player().getMainHandItem().isEmpty()), "The blocks or the cap are still there");
		checkNotWorn();
	}

	private void filmAwakening() {
		rebuild();
		// Free of walls and mushrooms, whichever way the hut is turned.
		watchFrom(at(4.2, -4.2, 2.4), at(0.0, 0.0, 1.8));
		server(level -> {
			// Somebody else clicks, so that the camera can stay here.
			player().setGameMode(GameType.CREATIVE);
			player().getAbilities().flying = true;
			player().onUpdateAbilities();
			ItemStack cap = cap(MushroomType.CRIMSON);
			player().setItemInHand(InteractionHand.MAIN_HAND, cap);
			BlockPos heart = middle.above(2);
			player().gameMode.useItemOn(player(), level, cap, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(heart), Direction.UP, heart, false));
			player().getInventory().clearContent();
			player().setGameMode(GameType.SPECTATOR);
		});
		filmWithoutHud("shroom-hut-awakening-from-the-side", 60, 2);
		check(onServer(level -> bosses(level).size()) == 1, "He did not come");
		rebuild();
	}
}
