package qualityoflife.test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import qualityoflife.building.BuildingPiece;
import qualityoflife.building.BuildingSearch;
import qualityoflife.building.TeleportCommand;
import qualityoflife.coffee.Barista;
import qualityoflife.coffee.Cafe;
import qualityoflife.coffee.CafePiece;
import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.PanBlockEntity;
import qualityoflife.coffee.Roast;

/** Cafés in real savannas: whether they stand well, and what one can do there. */
public class CafePlaythroughTest extends Playthrough {
	private static final List<String> SEEDS = List.of("cafe", "savanna", "mushrooms");
	private static final int CAFES = 7;
	/** Where to look at one from. The best place is the one without trees in between. */
	private static final List<Vec3> FRONT = List.of(new Vec3(9.0, 5.5, 15.0), new Vec3(-7.0, 5.5, 15.0), new Vec3(1.0, 5.5, 16.0), new Vec3(6.5, 4.0, 11.0), new Vec3(-5.0, 4.0, 11.0), new Vec3(1.0, 3.5, 11.0));

	private int frames;
	/** The one in the films. */
	private CafePiece cafe;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("cafe")) {
			return;
		}

		this.context = context;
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
				command("weather clear");
				command("time set noon");
				context.waitTicks(5);
				step("cafes in the world " + seed, this::lookAtMany);

				if (seed.equals(SEEDS.getLast())) {
					step("typing the command", this::typeCommand);
					step("the commands find it", this::useCommands);
					step("walking there", this::walkThere);
					step("around it", this::photographOutside);
					step("trading through the window", this::trade);
					step("going in to a chest", this::openChest);
					step("inside", this::photographInside);
					step("a night with monsters", this::stayForTheNight);
					step("leaving", this::leave);
				}
			}
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			step("coming back days later", this::comeBack);
		}

		finish();
	}

	// Many of them

	private static StructureStart findNext(ServerLevel level, BlockPos from, List<CafePiece> known) {
		return BuildingSearch.in(level, Cafe.BUILDING.key()).find(from, start -> known.stream().noneMatch(cafe -> cafe.middle().equals(BuildingPiece.of(start).middle())) && TeleportCommand.isBuilt(level, start)).start();
	}

	private static List<ChunkPos> around(CafePiece cafe) {
		return ChunkPos.rangeClosed(ChunkPos.containing(cafe.middle()), 1).toList();
	}

	/** Builds the land around the nearest ones and looks at it. The nicest is for the films. */
	private void lookAtMany() {
		BlockPos spawn = onServer(level -> player().blockPosition());
		List<CafePiece> cafes = new ArrayList<>();
		List<String> problems = new ArrayList<>();

		for (int i = 0; i < CAFES; i++) {
			cafes.add(onServer(level -> {
				StructureStart start = findNext(level, spawn, cafes);
				check(start != null, "There are only " + cafes.size() + " cafés");
				CafePiece found = (CafePiece) BuildingPiece.of(start);
				long time = System.nanoTime();
				around(found).forEach(chunk -> {
					level.getChunk(chunk.x(), chunk.z());
					level.setChunkForced(chunk.x(), chunk.z(), true);
				});
				System.out.println("PLAYTHROUGH measured: a café at " + found.middle().toShortString() + " with the door in the " + found.doorSide() + ", 9 chunks in " + (System.nanoTime() - time) / 1000000 + " ms");
				return found;
			}));
		}

		context.waitTicks(40);
		server(level -> cafes.forEach(each -> problems.addAll(inspect(level, each))));

		for (int i = 0; i < cafes.size(); i++) {
			CafePiece each = cafes.get(i);
			this.cafe = each;
			String name = "cafe-in-the-world-" + onServer(level -> Long.toHexString(level.getSeed() & 0xffff)) + "-" + (i + 1);
			Vec3 eyes = onServer(level -> Collections.max(FRONT, Comparator.comparingInt(place -> countVisible(level, place))));
			watch(eyes.x, eyes.y, eyes.z, 0.5, 2.0, 2.0);
			context.waitTicks(40);
			world.getConnection().waitForChunksRender();
			photograph(name);
			// From behind and above one sees what is left of trees all around it.
			watch(0.5, 24.0, -17.0, 0.5, 0.0, 0.0);
			photograph(name + "-from-above");
		}

		this.cafe = onServer(level -> cafes.stream().min(Comparator.comparingInt(each -> bumps(level, each))).orElseThrow());
		server(level -> cafes.forEach(each -> around(each).forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false))));
		check(problems.isEmpty(), String.join("; ", problems));
	}

	/** How many parts of it one sees from there. */
	private int countVisible(ServerLevel level, Vec3 eyes) {
		// The sign, the door, the window, the upper corners and the pans.
		return (int) Stream.of(at(0.5, 4.6, 4.2), at(1.5, 1.8, 4.2), at(-1.0, 2.5, 4.2), at(-3.2, 4.5, 4.2), at(4.2, 4.5, 4.2), at(5.5, 2.5, 1.6))
				.filter(part -> level.clip(new ClipContext(at(eyes.x, eyes.y, eyes.z), part, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS).count();
	}

	/** How much there is in the way in front of it, and how even the land is there and around it. */
	private static int bumps(ServerLevel level, CafePiece cafe) {
		int bumps = 0;

		for (int x = -12; x <= 13; x++) {
			for (int z = -6; z <= 24; z++) {
				if (z < 7 && x >= -4 && x <= 5) {
					continue;
				}

				BlockPos pos = at(cafe, x, 0, z);
				int ground = ground(level, pos);
				boolean isTree = z >= 7 && level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) != ground;
				// Nobody can walk up there.
				boolean isHole = x >= -1 && x <= 5 && z > 7 && Math.abs(ground - ground(level, at(cafe, x, 0, z - 1))) > 1;
				bumps += Math.abs(ground - 1 - pos.getY()) + (isTree ? 20 : 0) + (isHole ? 200 : 0);
			}
		}

		return bumps;
	}

	private static List<String> inspect(ServerLevel level, CafePiece cafe) {
		List<String> problems = new ArrayList<>();
		BlockPos middle = cafe.middle();
		String where = " at the café at " + middle.toShortString();

		for (Block block : BuiltInRegistries.BLOCK) {
			for (var info : cafe.template().filterBlocks(cafe.templatePosition(), cafe.placeSettings(), block)) {
				BlockState state = level.getBlockState(info.pos());
				// Grass of the chunks next to it grows up to its walls, and not below a block.
				boolean isOutside = !AABB.encapsulatingFullBlocks(at(cafe, -3, 0, -2), at(cafe, 3, 8, 5)).contains(Vec3.atCenterOf(info.pos()));
				boolean isNature = info.state().isAir() && state.getCollisionShape(level, info.pos()).isEmpty() || info.state().is(Blocks.GRASS_BLOCK) && state.is(Blocks.DIRT);

				if (state != info.state() && !(isOutside && isNature)) {
					problems.add(state + " instead of " + info.state() + " at " + info.pos().subtract(middle) + where);
				}
			}
		}

		int highest = Integer.MIN_VALUE;
		int lowest = Integer.MAX_VALUE;
		int open = 0;

		for (int x = -6; x <= 7; x++) {
			for (int z = -5; z <= 8; z++) {
				BlockPos ground = at(cafe, x, 0, z);

				if (x == -6 || x == 7 || z == -5 || z == 8) {
					int height = level.getHeight(Heightmap.Types.OCEAN_FLOOR, ground.getX(), ground.getZ()) - 1;
					highest = Math.max(highest, height - middle.getY());
					lowest = Math.min(lowest, height - middle.getY());
				}

				if (x >= -3 && x <= 3 && z >= -2 && z <= 6) {
					open += level.getBlockState(ground.below()).isCollisionShapeFullBlock(level, ground.below()) ? 0 : 1;
				}
			}
		}

		if (open > 0) {
			problems.add(open + " blocks of the floor hang in the air" + where);
		}

		for (BlockPos pos : BlockPos.betweenClosed(at(cafe, -8, -1, -7), at(cafe, 9, 14, 10))) {
			BlockState state = level.getBlockState(pos);

			if (!level.getFluidState(pos).isEmpty()) {
				problems.add(state + " at " + pos.subtract(middle) + where);
			}
		}

		for (int z = 6; z < 9; z++) {
			int step = ground(level, at(cafe, 1, 0, z + 1)) - ground(level, at(cafe, 1, 0, z));

			if (Math.abs(step) > 1) {
				problems.add("a step of " + step + " blocks in front of the door" + where);
			}
		}

		for (String remains : Structures.remains(level, middle.offset(-16, -8, -16), middle.offset(16, 40, 16), cafe.getBoundingBox())) {
			problems.add(remains + where);
		}

		for (String loose : CafeTreesTest.loose(level, middle.offset(0, -8, 0), 16)) {
			problems.add(loose + where);
		}

		List<Villager> baristas = baristas(level, cafe);

		if (baristas.size() != 1 || !baristas.getFirst().getVillagerData().profession().is(Barista.PROFESSION)) {
			problems.add(baristas.size() + " baristas" + where);
		}

		System.out.println("PLAYTHROUGH measured: the ground" + where + " goes from " + lowest + " to " + highest + " around its floor, " + problems.size() + " problems");
		return problems;
	}

	private static int ground(ServerLevel level, BlockPos pos) {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
	}

	private static List<Villager> baristas(ServerLevel level, CafePiece cafe) {
		return level.getEntitiesOfClass(Villager.class, AABB.of(cafe.getBoundingBox()).inflate(12.0));
	}

	// Places in it, as in src/main/structures/cafe.json with the door in the south

	private static BlockPos at(CafePiece cafe, int x, int y, int z) {
		return cafe.at(new BlockPos(x, y, z - 1));
	}

	private Vec3 at(double x, double y, double z) {
		double east = x - 0.5;
		double south = z - 1.5;
		Direction door = this.cafe.doorSide();
		Direction left = door.getCounterClockWise();
		return Vec3.atBottomCenterOf(this.cafe.middle()).add(left.getStepX() * east + door.getStepX() * south, y, left.getStepZ() * east + door.getStepZ() * south);
	}

	private void watch(double x, double y, double z, double toX, double toY, double toZ) {
		Vec3 eyes = at(x, y, z);
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(eyes.x, eyes.y - 1.62, eyes.z);
		});
		context.waitTicks(5);
		lookAt(at(toX, toY, toZ));
		context.waitTicks(5);
	}

	/** In survival mode, with these in the first places of the hotbar. */
	private void stand(double x, double y, double z, Vec3 target, ItemStack... hotbar) {
		Vec3 feet = at(x, y, z);
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(feet.x, feet.y, feet.z);
			player().getInventory().clearContent();

			for (int i = 0; i < hotbar.length; i++) {
				player().getInventory().setItem(i, hotbar[i]);
			}
		});
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(8);
		lookAt(target);
		context.waitTicks(5);
	}

	/** The next pictures of a clip that began with a 0. */
	private void roll(String name, int ticks) {
		for (int i = 0; i < ticks; i++) {
			clearToasts();
			filmOne(name, this.frames++);
			context.waitTick();
		}
	}

	/** On foot, and it goes on filming. */
	private void walk(String clip, double x, double z, double eyes, int ticks) {
		Vec3 goal = at(x, 0.0, z);
		Vec3 way = goal.subtract(onServer(level -> player().position())).multiply(1.0, 0.0, 1.0);
		Vec3 beyond = goal.add(way.normalize().scale(5.0));
		context.getInput().holdKey(options -> options.keyUp);

		try {
			for (int i = 0; i < ticks && onServer(level -> player().position().subtract(goal).horizontalDistance()) > 0.3; i++) {
				lookAt(new Vec3(beyond.x, context.computeOnClient(client -> client.player.getEyeY()) + eyes, beyond.z));
				roll(clip, 1);
			}
		} finally {
			context.getInput().releaseKey(options -> options.keyUp);
		}

		double rest = onServer(level -> player().position().subtract(goal).horizontalDistance());
		check(rest < 1.0, "They are stuck " + rest + " blocks away from " + x + ", " + z);
	}

	// The commands

	private void typeCommand() {
		context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.FULL));

		try {
			context.getInput().pressKey(options -> options.keyCommand);
			context.waitForScreen(ChatScreen.class);
			context.getInput().typeChars("teleport caf");
			context.waitTicks(5);
			photographWithHud("cafe-command-while-typing");

			for (String text : List.of("teleport ", "teleport caf", "tp ", "tp caf")) {
				check(context.computeOnClient(client -> {
					ClientPacketListener connection = client.player.connection;
					return connection.getCommands().getCompletionSuggestions(connection.getCommands().parse(text, connection.getSuggestionsProvider())).join().getList().stream()
							.anyMatch(suggestion -> suggestion.getText().endsWith("cafe"));
				}), "The game does not suggest the café after /" + text);
			}
		} finally {
			context.setScreen(() -> null);
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
		}
	}

	/** From a place nobody was at before. */
	private void useCommands() {
		BlockPos from = this.cafe.middle().offset(1500, 0, 1500);
		goTo(Level.OVERWORLD, from.getX(), 200.0, from.getZ());
		int distance = onServer(level -> {
			try {
				long time = System.nanoTime();
				int found = level.getServer().getCommands().getDispatcher().execute("locate structure quality_of_life:cafe",
						level.getServer().createCommandSourceStack().withLevel(level).withPosition(Vec3.atCenterOf(from)).withSuppressedOutput());
				System.out.println("PLAYTHROUGH measured: /locate finds one " + found + " blocks away after " + (System.nanoTime() - time) / 1000000 + " ms");
				return found;
			} catch (CommandSyntaxException problem) {
				throw new AssertionError("The command does not find it: " + problem.getMessage());
			}
		});
		BlockPos goal = onServer(level -> {
			StructureStart start = findNext(level, from, List.of());
			check(start != null, "There is no café around " + from);
			return BuildingPiece.of(start).middle();
		});
		check(distance < 3000, "The nearest one is " + distance + " blocks away");
		server(level -> {
			player().getInventory().clearContent();
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(from.getX(), 300.0, from.getZ());
		});
		context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.FULL));

		try {
			long time = System.nanoTime();
			context.runOnClient(client -> client.player.connection.sendCommand("teleport cafe"));
			waitUntil(level -> player().position().distanceTo(Vec3.atCenterOf(goal)) < 40.0, 200, "/teleport cafe did not lead to " + goal);
			System.out.println("PLAYTHROUGH measured: with the café at " + goal.toShortString() + " /teleport took " + (System.nanoTime() - time) / 1000000 + " ms");
			context.waitTicks(40);
			world.getConnection().waitForChunksRender();
			photographWithHud("cafe-command");
		} finally {
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
		}

		server(level -> {
			check(player().onGround() && player().getHealth() == player().getMaxHealth() && level.noCollision(player()), "The player fell or is stuck at " + player().position());
			Vec3 way = Vec3.atCenterOf(goal.above(2)).subtract(player().getEyePosition());
			check(way.length() < 22.0 && player().getLookAngle().dot(way.normalize()) > 0.9, "The player does not see the café, which is " + way + " away");

			try {
				long time = System.nanoTime();
				level.getServer().getCommands().getDispatcher().execute("teleport cafe", player().createCommandSourceStack());
				System.out.println("PLAYTHROUGH measured: the second time the server stood still for " + (System.nanoTime() - time) / 1000000 + " ms");
			} catch (CommandSyntaxException problem) {
				throw new AssertionError("The command does not find it a second time: " + problem.getMessage());
			}
		});
	}

	// Looking at it

	private void walkThere() {
		goTo(Level.OVERWORLD, this.cafe.middle().getX() + 0.5, 130.0, this.cafe.middle().getZ() + 0.5);
		command("time set noon");
		BlockPos start = at(this.cafe, 2, 0, 17);
		stand(2.5, onServer(level -> ground(level, start)) - this.cafe.middle().getY(), 17.0, at(0.0, 3.0, 3.0));
		this.frames = 0;
		context.getInput().pressKey(InputConstants.KEY_F1);

		try {
			roll("cafe-walking-there", 8);
			walk("cafe-walking-there", 0.3, 7.5, 0.3, 120);
			lookAt(at(-0.5, 2.5, 3.0));
			roll("cafe-walking-there", 16);
		} finally {
			context.getInput().pressKey(InputConstants.KEY_F1);
		}
	}

	private void photographOutside() {
		command("time set noon");
		watch(8.0, 4.4, 14.5, 0.8, 2.9, 2.0);
		// The smoke needs a while to rise.
		context.waitTicks(200);
		photograph("cafe-1-front");
		watch(-4.5, 2.9, 11.0, 0.9, 2.9, 2.5);
		photograph("cafe-2-from-the-left");
		watch(-0.3, 2.62, 7.2, -0.6, 2.3, 2.0);
		photograph("cafe-3-serving-window");
		watch(0.5, 5.0, 8.5, 0.5, 4.6, 4.0);
		photograph("cafe-4-sign");
		watch(10.5, 3.6, 5.5, 3.0, 2.0, 0.5);
		photograph("cafe-5-pans");
		watch(-9.0, 6.5, -9.0, 0.5, 2.5, 1.0);
		photograph("cafe-6-from-behind");
		BlockPos away = at(this.cafe, 18, 0, 46);
		watch(18.0, Math.max(12.0, onServer(level -> ground(level, away)) - away.getY() + 8.0), 46.0, 0.5, 6.5, 1.0);
		context.waitTicks(100);
		photograph("cafe-7-from-far-away");
		this.frames = 0;
		context.getInput().pressKey(InputConstants.KEY_F1);

		for (int i = 0; i < 96; i++) {
			double angle = Math.toRadians(-60.0 + 120.0 * i / 95);
			Vec3 eyes = at(0.5 + Math.sin(angle) * 12.0, 4.2, 1.5 + Math.cos(angle) * 12.0);
			server(level -> player().teleportTo(eyes.x, eyes.y - 1.62, eyes.z));
			context.waitTicks(2);
			lookAt(at(0.5, 2.8, 1.5));
			context.waitTick();
			filmOne("cafe-around", this.frames++);
			context.waitTick();
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	private void photographInside() {
		command("time set noon");
		watch(2.7, 3.3, 2.75, -1.4, 1.3, -0.6);
		photograph("cafe-8-inside");
		watch(1.3, 2.7, 2.6, 0.2, 2.0, -1.0);
		photograph("cafe-9-counter");
		watch(0.2, 2.6, -0.9, -0.8, 1.5, 1.5);
		photograph("cafe-10-chests");
		watch(1.0, 2.9, -0.6, 2.2, 1.6, 3.0);
		photograph("cafe-11-the-door-from-inside");
	}

	// What one can do there

	/** Looks at the barista through the window, as far as a hand reaches. */
	private boolean aimAtBarista() {
		Villager barista = onServer(level -> baristas(level, this.cafe).getFirst());

		for (double height : new double[] {1.5, 1.85, 1.2, 1.7}) {
			for (double side : new double[] {0.0, 0.2, -0.2}) {
				lookAt(onServer(level -> barista.position()).add(at(side, height, 0.0).subtract(at(0.0, 0.0, 0.0))));
				context.waitTicks(2);

				if (context.computeOnClient(client -> client.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Villager)) {
					return true;
				}
			}
		}

		return false;
	}

	private void click(String clip, double x, double y) {
		pointAt(x, y);
		roll(clip, 4);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		roll(clip, 7);
	}

	private void trade() {
		command("time set 3000");
		stand(-0.5, 1.0, 5.4, at(-0.8, 2.5, 2.5), new ItemStack(Coffee.BEANS.get(Roast.BERRY), 24), new ItemStack(Items.EMERALD, 3));
		this.frames = 0;
		String clip = "cafe-trading";
		roll(clip, 10);
		boolean reaches = false;

		for (int i = 0; i < 40 && !reaches; i++) {
			reaches = aimAtBarista();
		}

		check(reaches, "The barista is out of reach at " + onServer(level -> baristas(level, this.cafe).getFirst().position()));
		photographWithHud("cafe-at-the-window");
		roll(clip, 8);
		openTrades();
		Villager barista = onServer(level -> baristas(level, this.cafe).getFirst());
		int coffee = onServer(level -> barista.getOffers().stream().map(offer -> offer.getResult().getItem()).toList().indexOf(Coffee.DRINKS.get(Roast.LIGHT)));
		roll(clip, 8);

		// 24 berries are 2 emeralds, and with the 3 that is enough for 2 coffees.
		for (int offer : new int[] {1 - coffee, coffee}) {
			click(clip, 40.0, 28.0 + 20.0 * offer);
			click(clip, 228.0, 45.0);
			click(clip, 228.0, 45.0);
			// The first places of the inventory.
			click(clip, offer == coffee ? 134.0 : 116.0, 92.0);
		}

		closeTrades();
		roll(clip, 10);
		server(level -> check(player().getInventory().countItem(Coffee.DRINKS.get(Roast.LIGHT)) == 2, "They bought " + player().getInventory().countItem(Coffee.DRINKS.get(Roast.LIGHT)) + " coffees"));
	}

	private void openChest() {
		command("time set noon");
		stand(1.5, 1.0, 5.6, at(1.5, 2.2, 3.5));
		this.frames = 0;
		String clip = "cafe-going-in";
		roll(clip, 8);
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 8);
		walk(clip, 1.5, 0.5, -0.1, 60);
		lookAt(at(0.5, 1.6, 0.5));
		roll(clip, 6);
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 8);
		walk(clip, -0.4, 0.5, -0.3, 40);
		lookAt(at(-0.5, 1.5, 1.2));
		roll(clip, 8);
		photographWithHud("cafe-in-front-of-the-chest");
		context.getInput().pressKey(options -> options.keyUse);
		context.waitForScreen(ContainerScreen.class);
		context.getInput().setCursorPos(5.0, 5.0);
		roll(clip, 24);
		photographWithHud("cafe-chest");
		int berries = onServer(level -> player().containerMenu.slots.stream().limit(27).filter(slot -> slot.getItem().is(Coffee.BEANS.get(Roast.BERRY))).mapToInt(slot -> slot.getItem().getCount()).sum());
		server(level -> player().closeContainer());
		context.waitTicks(5);
		roll(clip, 10);
		check(berries >= 4, "There are " + berries + " berries in the chest");
	}

	// Life there

	private void stayForTheNight() {
		command("time set 18000");
		command("gamerule spawn_mobs true");
		watch(8.0, 3.6, 13.0, 0.5, 2.6, 1.5);
		photograph("cafe-12-night");
		BlockPos away = at(this.cafe, 0, 0, 40);
		server(level -> {
			// Nothing spawns around spectators.
			player().setGameMode(GameType.CREATIVE);
			player().teleportTo(away.getX() + 0.5, ground(level, away), away.getZ() + 0.5);
		});
		int most = 0;

		for (int i = 0; i < 120; i++) {
			context.waitTicks(5);
			most = Math.max(most, onServer(level -> level.getEntitiesOfClass(Monster.class, AABB.of(this.cafe.getBoundingBox()).inflate(60.0), monster -> level.canSeeSky(monster.blockPosition())).size()));
			List<String> inside = onServer(level -> level.getEntitiesOfClass(Monster.class, AABB.encapsulatingFullBlocks(at(this.cafe, -2, 1, -1), at(this.cafe, 2, 3, 2))).stream().map(Object::toString).toList());
			check(inside.isEmpty(), "There are monsters in the café: " + inside);
		}

		System.out.println("PLAYTHROUGH measured: at night there were up to " + most + " monsters around the café, and none in it");
		check(most > 0, "There were no monsters that night");
		command("gamerule spawn_mobs false");
		List<Zombie> zombies = onServer(level -> {
			level.getEntitiesOfClass(Monster.class, AABB.of(this.cafe.getBoundingBox()).inflate(100.0)).forEach(Monster::discard);
			List<Zombie> coming = new ArrayList<>();

			for (Vec3 place : List.of(at(-3.0, 1.0, 8.0), at(-0.5, 1.0, 7.5), at(3.0, 1.0, 8.5), at(1.5, 1.0, 1.5), at(1.5, 1.0, 5.5))) {
				coming.add(spawn(level, EntityTypes.ZOMBIE, place, 180.0F));
			}

			coming.get(2).setBaby(true);
			coming.forEach(Zombie::setPersistenceRequired);
			return coming;
		});
		watch(3.2, 3.4, 9.5, -0.6, 1.9, 2.5);
		this.frames = 0;
		context.getInput().pressKey(InputConstants.KEY_F1);
		roll("cafe-zombies-at-the-window", 100);
		context.getInput().pressKey(InputConstants.KEY_F1);

		for (int i = 0; i < 100; i++) {
			context.waitTicks(10);
			server(level -> {
				Villager barista = baristas(level, this.cafe).getFirst();
				check(barista.getHealth() == barista.getMaxHealth(), "The barista was hit");
			});
		}

		check(onServer(level -> zombies.stream().anyMatch(Zombie::isAlive)), "The zombies are gone");
		server(level -> zombies.forEach(Zombie::discard));
	}

	/** Far away, for three days. */
	private void leave() {
		goTo(Level.OVERWORLD, this.cafe.middle().getX() + 1200.0, 200.0, this.cafe.middle().getZ());
		command("time add 72000");
		context.waitTicks(200);
	}

	private void comeBack() {
		server(level -> check(!level.isLoaded(this.cafe.middle()), "The café was there all the time"));
		goTo(Level.OVERWORLD, this.cafe.middle().getX() + 0.5, 130.0, this.cafe.middle().getZ() + 0.5);
		command("time set noon");
		context.waitTicks(100);
		server(level -> {
			List<Villager> baristas = baristas(level, this.cafe);
			check(baristas.size() == 1, "There are " + baristas.size() + " baristas");
			check(BuildingPiece.of(findNext(level, this.cafe.middle(), List.of())).middle().equals(this.cafe.middle()), "The command doesn't find the café in the saved world");
			check(AABB.encapsulatingFullBlocks(at(this.cafe, -2, 1, 2), at(this.cafe, -1, 3, 2)).contains(baristas.getFirst().position()), "The barista is at " + baristas.getFirst().position());
			PanBlockEntity pan = (PanBlockEntity) level.getBlockEntity(at(this.cafe, 5, 2, 1));
			System.out.println("PLAYTHROUGH measured: after three days the berries of the café are " + pan.get(0));
			check(pan.get(0) != Roast.BERRY, "The berries didn't dry");
		});
		watch(8.0, 4.4, 14.5, 0.8, 2.9, 2.0);
		photograph("cafe-13-days-later");
	}
}
