package qualityoflife.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.gremlin.Gremlin;
import qualityoflife.gremlin.GremlinGlowBlock;
import qualityoflife.gremlin.GremlinHome;
import qualityoflife.gremlin.GremlinSpawner;
import qualityoflife.gremlin.GremlinType;
import qualityoflife.gremlin.Gremlins;

/** Looks at all gremlins, and for them: in the caves, a geode and the Nether of a normal world. */
public class GremlinPlaythroughTest implements FabricClientGameTest {
	/** High up in the air, where nothing is in the way. */
	private static final int FLOOR = 220;
	private static final AABB ARENA = new AABB(-20, FLOOR - 5, -20, 20, FLOOR + 20, 20);

	private final List<String> failures = new ArrayList<>();
	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	private interface Step {
		void run() throws Exception;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("gremlins")) {
			return;
		}

		this.context = context;
		TestWorldSave save;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("mushrooms");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setDifficulty(Difficulty.NORMAL);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			save = singleplayer.getWorldSave();
			context.getInput().resizeWindow(1280, 720);
			context.waitTicks(5);
			step("gremlin items", this::photographItems);
			step("gremlins picture", this::photographGremlins);
			step("gremlins in the dark", this::filmInTheDark);
			step("light stays with them", this::watchLight);
			step("killing one by hand", this::killByHand);
			step("gremlins spawn in caves", this::spawnInCaves);
			step("gremlins love structures", this::spawnInStructures);
			step("gremlins love landscapes", this::spawnInLandscapes);
			step("gremlins spawn by themselves", this::waitInCave);
			step("gremlins spawn around a geode", this::spawnAroundGeode);
			step("gremlins spawn in the nether", this::spawnInNether);
			step("getting ready to leave", this::prepareToLeave);
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			step("coming back", this::comeBack);
		}

		if (!this.failures.isEmpty()) {
			throw new AssertionError("Gremlin problems:\n" + String.join("\n", this.failures));
		}
	}

	private void step(String name, Step step) {
		try {
			step.run();
			System.out.println("PLAYTHROUGH ok: " + name);
		} catch (Throwable problem) {
			System.out.println("PLAYTHROUGH wrong: " + name + ": " + problem);
			StackTraceElement[] trace = problem.getStackTrace();

			for (int i = 0; i < Math.min(trace.length, 12); i++) {
				System.out.println("PLAYTHROUGH wrong at " + trace[i]);
			}

			this.failures.add(name + ": " + problem);
			context.takeScreenshot("problem-" + name.replaceAll("[^a-z]+", "-"));
			context.setScreen(() -> null);
		}
	}

	// What they look like

	/** A stone floor in the sky. */
	private void arena() {
		context.setScreen(() -> null);
		command("time set noon");
		command("weather clear");
		fly(0.5, FLOOR + 1.0, 0.5, 0.0F);
		context.waitTicks(20);
		server(level -> arenaGremlins(level).forEach(Entity::discard));
		command("kill @e[type=item]");
		command("fill -12 " + FLOOR + " -12 12 " + (FLOOR + 9) + " 12 air");
		command("fill -12 " + (FLOOR - 1) + " -12 12 " + (FLOOR - 1) + " 12 smooth_stone");
		server(level -> player().getInventory().clearContent());
		context.waitTicks(10);
	}

	private static List<Gremlin> arenaGremlins(ServerLevel level) {
		return level.getEntitiesOfClass(Gremlin.class, ARENA);
	}

	private static Gremlin put(ServerLevel level, GremlinType type, double x, double z, float yaw) {
		Gremlin gremlin = spawn(level, Gremlins.TYPES.get(type), new Vec3(x, FLOOR, z), yaw);
		gremlin.setPersistenceRequired();
		return gremlin;
	}

	private void photographItems() {
		arena();
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);
			int i = 0;

			for (GremlinType type : GremlinType.values()) {
				container.setItem(i++, new ItemStack(Gremlins.SPAWN_EGGS.get(type)));
			}

			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Gremlins")));
		});
		context.waitTicks(10);
		photographWithHud("gremlin-eggs");
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	private void photographGremlins() {
		arena();
		server(level -> {
			for (GremlinType type : GremlinType.values()) {
				put(level, type, 2.6 - type.ordinal() % 4 * 1.4, 5.4 - type.ordinal() / 4 * 1.7, 180.0F).setNoAi(true);
			}
		});
		fly(0.5, FLOOR + 0.2, -0.8, 18.0F);
		photograph("gremlins");

		for (GremlinType type : GremlinType.values()) {
			for (boolean deepslate : new boolean[] {false, true}) {
				if (deepslate && !type.canBeDeepslate()) {
					continue;
				}

				command("fill -12 " + (FLOOR - 1) + " -12 12 " + (FLOOR - 1) + " 12 " + (deepslate ? "deepslate" : type.home == GremlinType.Home.NETHER ? "netherrack" : "stone"));
				Gremlin gremlin = onServer(level -> {
					arenaGremlins(level).forEach(Entity::discard);
					Gremlin made = put(level, type, 0.5, 1.9, 205.0F);
					made.finalizeSpawn(level, level.getCurrentDifficultyAt(made.blockPosition()), EntitySpawnReason.SPAWN_ITEM_USE, null);
					made.setNoAi(true);
					return made;
				});
				check(gremlin.isDeepslate() == deepslate, type + " looks wrong");
				fly(0.5, FLOOR - 0.6, 0.3, 24.0F);
				photograph("gremlin-" + type.id() + (deepslate ? "-deepslate" : ""));
			}
		}
	}

	/** A closed room without any other light. */
	private void darkRoom() {
		arena();
		command("fill -9 " + (FLOOR - 1) + " -9 9 " + (FLOOR + 5) + " 9 stone hollow");
		fly(0.5, FLOOR + 0.8, -6.5, 14.0F);
		context.waitTicks(20);
	}

	private void filmInTheDark() {
		darkRoom();
		photograph("dark-room-without-gremlins");
		server(level -> {
			for (GremlinType type : GremlinType.values()) {
				put(level, type, 4.5 - type.ordinal() % 4 * 2.6, 6.0 - type.ordinal() / 4 * 3.0, 180.0F).setNoAi(true);
			}
		});
		context.waitTicks(20);
		photograph("gremlins-in-the-dark");
		int light = onServer(level -> level.getBrightness(LightLayer.BLOCK, arenaGremlins(level).getFirst().blockPosition()));
		check(light == GremlinGlowBlock.LIGHT, "The light at a gremlin is " + light);
		server(level -> arenaGremlins(level).forEach(gremlin -> gremlin.setNoAi(false)));
		film("gremlins-walking", 100, 1);
	}

	private static long countLights(ServerLevel level) {
		return BlockPos.betweenClosedStream(-8, FLOOR, -8, 8, FLOOR + 4, 8).filter(pos -> level.getBlockState(pos).is(Gremlins.GLOW)).count();
	}

	private void watchLight() {
		darkRoom();
		server(level -> {
			for (GremlinType type : GremlinType.values()) {
				put(level, type, 4.5 - type.ordinal() % 4 * 2.6, 6.0 - type.ordinal() / 4 * 3.0, 180.0F);
			}
		});
		long most = 0;

		for (int i = 0; i < 600; i++) {
			context.waitTick();
			int tick = i;
			most = Math.max(most, onServer(level -> {
				List<Gremlin> gremlins = arenaGremlins(level);
				check(gremlins.size() == GremlinType.values().length, "Only " + gremlins.size() + " gremlins are left after " + tick + " ticks");
				check(tick < 5 || gremlins.stream().allMatch(gremlin -> level.getBlockState(gremlin.glowPos()).is(Gremlins.GLOW)), "One has no light after " + tick + " ticks");
				return countLights(level);
			}));
		}

		System.out.println("PLAYTHROUGH measured: 12 gremlins had up to " + most + " lights at a time");
		check(most <= 30, "There were " + most + " lights");
		server(level -> arenaGremlins(level).forEach(Entity::discard));
		context.waitTicks(20);
		long left = onServer(GremlinPlaythroughTest::countLights);
		int light = onServer(level -> level.getBrightness(LightLayer.BLOCK, new BlockPos(0, FLOOR, 0)));
		check(left == 0 && light == 0, left + " lights stayed, and it is " + light + " bright");
	}

	/** With a sword and real clicks. */
	private void killByHand() {
		arena();
		server(level -> {
			put(level, GremlinType.COPPER, 0.5, 2.2, 180.0F).setNoAi(true);
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(0.5, FLOOR, 0.5);
			player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		});
		context.waitTicks(20);
		int hits = 0;

		while (hits < 6 && onServer(level -> !arenaGremlins(level).isEmpty() && arenaGremlins(level).getFirst().isAlive())) {
			lookAt(new Vec3(0.5, FLOOR + 0.5, 2.2));
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyAttack);
			hits++;
			context.waitTicks(20);
		}

		context.waitTicks(20);
		server(level -> {
			level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, ARENA).forEach(item -> item.teleportTo(0.5, FLOOR, 0.5));
		});
		context.waitTicks(30);
		int copper = onServer(level -> player().getInventory().countItem(Items.RAW_COPPER));
		check(hits == 2 && copper == 2, "It took " + hits + " hits, and gave " + copper + " raw copper");
		check(onServer(level -> player().totalExperience > 0), "It gave no experience");
		server(level -> player().setGameMode(GameType.CREATIVE));
	}

	// Where they live

	private ServerLevel here() {
		return player().level();
	}

	private void goTo(ResourceKey<Level> dimension, double x, double y, double z) {
		server(level -> player().setGameMode(GameType.SPECTATOR));
		command("execute in " + dimension.identifier() + " run tp @p " + x + " " + y + " " + z);
		context.waitTicks(40);
		world.getConnection().waitForChunksRender();
	}

	private static final class Found {
		private Gremlin first;
		private int count;
		private final Map<GremlinType, Integer> kinds = new EnumMap<>(GremlinType.class);
	}

	/** Lets many spawn, one after another, and checks their places. */
	private Found spawnMany(int rounds) {
		Found found = new Found();

		for (int i = 0; i < rounds; i++) {
			server(level -> {
				ServerLevel there = here();
				near(there).forEach(Entity::discard);
				Gremlin gremlin = GremlinSpawner.spawnNear(there, player().blockPosition());

				if (gremlin != null) {
					BlockPos pos = gremlin.blockPosition();
					found.count++;
					found.kinds.merge(gremlin.ore, 1, Integer::sum);
					check(there.getBrightness(LightLayer.SKY, pos) == 0 && !gremlin.isInWall(), gremlin.ore + " at a wrong place: " + pos);
					GremlinHome home = GremlinHome.landscape(there, pos);
					check(gremlin.ore.amountAt(pos.getY()) > 0 || home != null && home.favorite == gremlin.ore, gremlin.ore + " at the wrong height: " + pos);
					check(gremlin.distanceTo(player()) >= 12.0F, gremlin.ore + " appeared in front of the player");
					check(!gremlin.isDeepslate() || there.getBlockState(pos.below()).is(net.minecraft.tags.BlockTags.DEEPSLATE_ORE_REPLACEABLES), gremlin.ore + " looks wrong");
				}
			});

			if (i % 10 == 9) {
				context.waitTick();
			}
		}

		return found;
	}

	private List<Gremlin> near(ServerLevel level) {
		return level.getEntitiesOfClass(Gremlin.class, new AABB(player().blockPosition()).inflate(64.0));
	}

	/** All around the player but those of geodes, which have a limit of their own. */
	private List<String> others() {
		return near(here()).stream().filter(gremlin -> gremlin.ore != GremlinType.AMETHYST).map(gremlin -> gremlin.ore + " at " + gremlin.blockPosition().toShortString()
				+ ", " + (int) gremlin.distanceTo(player()) + " blocks away, sky light " + here().getBrightness(LightLayer.SKY, gremlin.blockPosition())).toList();
	}

	/** Takes a picture of one that appeared by itself. */
	private void photographWild(Gremlin gremlin, String name) {
		server(level -> gremlin.setNoAi(true));
		Vec3 eyes = onServer(level -> {
			// From the most open side.
			Vec3 best = gremlin.position().add(0.0, 1.0, 0.0);

			for (int i = 0; i < 16; i++) {
				Vec3 way = Vec3.directionFromRotation(0.0F, i * 22.5F);

				for (double far = 1.0; far <= 3.2; far += 0.2) {
					Vec3 pos = gremlin.position().add(way.scale(far)).add(0.0, 1.0, 0.0);

					if (!gremlin.level().isEmptyBlock(BlockPos.containing(pos))) {
						break;
					}

					if (far > best.distanceTo(gremlin.position().add(0.0, 1.0, 0.0))) {
						best = pos;
					}
				}
			}

			float yaw = (float) Math.toDegrees(Math.atan2(-(best.x - gremlin.getX()), best.z - gremlin.getZ()));
			gremlin.snapTo(gremlin.getX(), gremlin.getY(), gremlin.getZ(), yaw, 0.0F);
			gremlin.setYHeadRot(yaw);
			gremlin.setYBodyRot(yaw);
			player().teleportTo(best.x, best.y - player().getEyeHeight(), best.z);
			return best;
		});
		context.waitTicks(10);
		lookAt(gremlin.position().add(0.0, 0.4, 0.0));
		context.waitTicks(10);
		photograph(name);
	}

	private void spawnInCaves() {
		Map<Integer, Found> found = new java.util.TreeMap<>();

		for (int y : new int[] {-52, -20, 12, 40}) {
			Found all = new Found();

			for (int place = 0; place < 6; place++) {
				goTo(Level.OVERWORLD, 200 + place * 96, y, -150 + place % 2 * 200);
				Found some = spawnMany(60);
				all.count += some.count;
				some.kinds.forEach((type, count) -> all.kinds.merge(type, count, Integer::sum));
			}

			found.put(y, all);
			System.out.println("PLAYTHROUGH measured: at " + y + " of 360 tries " + all.count + " worked: " + all.kinds);
			Gremlin[] wild = {null};

			for (int place = 0; place < 6 && wild[0] == null; place++) {
				goTo(Level.OVERWORLD, 200 + place * 96, y, -150 + place % 2 * 200);

				for (int i = 0; i < 40 && wild[0] == null; i++) {
					wild[0] = onServer(level -> GremlinSpawner.spawnNear(here(), player().blockPosition()));
				}
			}

			check(wild[0] != null, "No gremlin around " + y);
			photographWild(wild[0], "wild-gremlin-at-" + y);
		}

		check(found.values().stream().allMatch(all -> all.count > 30), "There are too few places for them");
	}

	/** Lets one appear again and again, and looks at each. */
	private Found spawnMany(int rounds, BiFunction<ServerLevel, BlockPos, Gremlin> spawner, BiConsumer<ServerLevel, Gremlin> look) {
		Found found = new Found();

		for (int i = 0; i < rounds; i++) {
			server(level -> {
				near(here()).forEach(Entity::discard);
				// They don't care about spectators.
				player().setGameMode(GameType.CREATIVE);
				Gremlin gremlin = spawner.apply(here(), player().blockPosition());
				player().setGameMode(GameType.SPECTATOR);

				if (gremlin != null) {
					found.count++;
					found.kinds.merge(gremlin.ore, 1, Integer::sum);
					check(!gremlin.isInWall(), gremlin.ore + " in a wall");
					check(gremlin.distanceTo(player()) >= 12.0F, gremlin.ore + " appeared in front of the player");
					look.accept(here(), gremlin);
				}
			});

			if (i % 10 == 9) {
				context.waitTick();
			}
		}

		return found;
	}

	/** Lets one of this kind appear and takes a picture. */
	private void photographOne(GremlinType kind, BiFunction<ServerLevel, BlockPos, Gremlin> spawner, String name) {
		Gremlin wild = onServer(level -> {
			for (int i = 0; i < 400; i++) {
				near(here()).forEach(Entity::discard);
				Gremlin gremlin = spawner.apply(here(), player().blockPosition());

				if (gremlin != null && gremlin.ore == kind) {
					return gremlin;
				}
			}

			return null;
		});
		check(wild != null, "No " + kind + " came");
		photographWild(wild, name);
		server(level -> near(here()).forEach(Entity::discard));
	}

	private void spawnInStructures() {
		List<String> problems = new ArrayList<>();

		for (GremlinHome home : List.of(GremlinHome.MINESHAFT, GremlinHome.TRIAL_CHAMBERS, GremlinHome.ANCIENT_CITY, GremlinHome.FORTRESS, GremlinHome.BASTION)) {
			ResourceKey<Level> dimension = home.favorite.home == GremlinType.Home.NETHER ? Level.NETHER : Level.OVERWORLD;
			BlockPos start = onServer(level -> level.getServer().getLevel(dimension).findNearestMapStructure(home.structures, new BlockPos(200, 0, 0), 200, false));
			check(start != null, "No " + home + " found");
			goTo(dimension, start.getX(), dimension == Level.NETHER ? 70 : 0, start.getZ());
			// Three of its parts, one after another.
			List<BlockPos> parts = onServer(ignored -> {
				ServerLevel level = here();
				List<BlockPos> centers = new ArrayList<>();
				level.structureManager().getAllStructuresAt(start).forEach((structure, starts) -> {
					if (GremlinHome.ofStructure(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).wrapAsHolder(structure)) == home) {
						level.structureManager().fillStartsForStructure(structure, starts, one -> one.getPieces().forEach(piece -> centers.add(piece.getBoundingBox().getCenter())));
					}
				});
				return centers;
			});
			check(!parts.isEmpty(), "No parts of " + home + " at " + start);
			Found all = new Found();

			for (int i = 0; i < 3; i++) {
				BlockPos part = parts.get(parts.size() * (i * 2 + 1) / 6);
				goTo(dimension, part.getX() + 0.5, part.getY(), part.getZ() + 0.5);
				long[] time = {0};
				Found inside = new Found();
				Found some = spawnMany(60, (level, pos) -> {
					long before = System.nanoTime();
					Gremlin gremlin = GremlinSpawner.spawnInStructure(level, pos);
					time[0] += System.nanoTime() - before;
					return gremlin;
				}, (level, gremlin) -> {
					// There may be a mineshaft right beside an ancient city.
					check(level.structureManager().getStructureWithPieceAt(gremlin.blockPosition(), structure -> GremlinHome.ofStructure(structure) != null).isValid(), gremlin.ore + " is nowhere at home: " + gremlin.blockPosition());

					if (level.structureManager().getStructureWithPieceAt(gremlin.blockPosition(), home.structures).isValid()) {
						inside.count++;
						inside.kinds.merge(gremlin.ore, 1, Integer::sum);
					}

					check(level.getBrightness(LightLayer.SKY, gremlin.blockPosition()) == 0, gremlin.ore + " under the sky");
				});
				all.count += inside.count;
				inside.kinds.forEach((type, count) -> all.kinds.merge(type, count, Integer::sum));
				System.out.println("PLAYTHROUGH measured: " + home + " " + part + " of 60 tries " + some.count + " worked, " + inside.count + " inside, each took " + time[0] / 60000 + " microseconds: " + inside.kinds);

				if (some.count > 5 && all.count >= 30 && i == 1 || i == 2) {
					photographOne(home.favorite, GremlinSpawner::spawnInStructure, "home-" + home.name().toLowerCase(java.util.Locale.ROOT));
					i = 3;
				}
			}

			// The one in bastions is too rare to count on it.
			if (all.count < 30 || home != GremlinHome.BASTION && all.kinds.getOrDefault(home.favorite, 0) < all.count * home.share / 2) {
				problems.add(home + " of 180 or less tries " + all.count + ": " + all.kinds);
			}
		}

		check(problems.isEmpty(), "Too few at home: " + problems);
	}

	private void spawnInLandscapes() {
		// The last structure was in the Nether.
		goTo(Level.OVERWORLD, 0, 200, 0);
		command("time set noon");
		Map<GremlinHome, List<ResourceKey<Biome>>> places = Map.of(GremlinHome.MESA, List.of(Biomes.BADLANDS, Biomes.ERODED_BADLANDS), GremlinHome.MOUNTAIN, List.of(Biomes.JAGGED_PEAKS, Biomes.STONY_PEAKS, Biomes.FROZEN_PEAKS));

		places.forEach((home, biomes) -> {
			var closest = onServer(level -> level.findClosestBiome3d(biome -> biomes.stream().anyMatch(biome::is), new BlockPos(0, 100, 0), 12800, 32, 64));
			check(closest != null, "No " + home + " found");
			BlockPos place = closest.getFirst();
			goTo(Level.OVERWORLD, place.getX(), 200, place.getZ());
			int top = onServer(level -> level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, place.getX(), place.getZ()));
			goTo(Level.OVERWORLD, place.getX(), top + 5, place.getZ());
			Found above = spawnMany(100, GremlinSpawner::spawnOnTop, (level, gremlin) -> {
				BlockPos pos = gremlin.blockPosition();
				check(gremlin.ore == home.onTop && home.isHighEnough(pos.getY()) && level.getBrightness(LightLayer.SKY, pos) > 0, gremlin.ore + " at a wrong place on top: " + pos);
			});
			System.out.println("PLAYTHROUGH measured: on top of " + home + " " + place + " at " + top + " of 100 tries " + above.count + " worked: " + above.kinds);
			check(above.count > 30, "Only " + above.count + " on top of " + home);
			int most = onServer(level -> {
				near(here()).forEach(Entity::discard);

				for (int i = 0; i < 100; i++) {
					GremlinSpawner.spawnOnTop(here(), player().blockPosition());
				}

				return near(here()).size();
			});
			check(most == 2, most + " on top at a time");
			photographOne(home.onTop, GremlinSpawner::spawnOnTop, "home-on-top-of-" + home.name().toLowerCase(java.util.Locale.ROOT));
			Found below = new Found();

			for (int y : new int[] {40, 10, -20}) {
				goTo(Level.OVERWORLD, place.getX(), y, place.getZ());
				spawnMany(100, GremlinSpawner::spawnNear, (level, gremlin) -> {
					// The place is at the edge.
					if (GremlinHome.landscape(level, gremlin.blockPosition()) == home) {
						below.count++;
						below.kinds.merge(gremlin.ore, 1, Integer::sum);
					}
				});
			}

			System.out.println("PLAYTHROUGH measured: below " + home + " of 300 tries " + below.count + " worked and were below it: " + below.kinds);
			check(below.count > 40 && below.kinds.getOrDefault(home.favorite, 0) > below.count * home.share / 3, "Too few at home below " + home + ": " + below.kinds);
		});
	}

	/** Nobody helps here. The player waits in a cell of glass in a cave. */
	private void waitInCave() {
		int best = 0;
		int most = 0;

		for (int place = 0; place < 6 && most < 26; place++) {
			goTo(Level.OVERWORLD, 200 + place * 96, -20, -150 + place % 2 * 200);
			int count = spawnMany(30).count;

			if (count > most) {
				best = place;
				most = count;
			}
		}

		check(most > 15, "No good cave found, only " + most + " of 30 worked");
		goTo(Level.OVERWORLD, 200 + best * 96, -20, -150 + best % 2 * 200);
		server(level -> {
			near(here()).forEach(Entity::discard);
			BlockPos cell = player().blockPosition();
			BlockPos.betweenClosed(cell.offset(-1, -1, -1), cell.offset(1, 2, 1)).forEach(pos -> here().setBlockAndUpdate(pos, Blocks.GLASS.defaultBlockState()));
			BlockPos.betweenClosed(cell, cell.above()).forEach(pos -> here().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
			player().teleportTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
			player().setGameMode(GameType.CREATIVE);
		});
		int first = 0;

		// One try every 800 ticks.
		while (first < 8000 && onServer(level -> others().isEmpty())) {
			context.waitTicks(20);
			first += 20;
		}

		System.out.println("PLAYTHROUGH measured: in a cave where " + most + " of 30 tries worked, the first gremlin came after " + first + " ticks");
		check(first < 8000, "No gremlin came");
		server(level -> {
			for (int i = 0; i < 200; i++) {
				GremlinSpawner.spawnNear(here(), player().blockPosition());
			}

			check(others().size() == 3, "At a time there are " + others());
			// Those that someone keeps don't stop the others from coming.
			near(here()).forEach(Gremlin::setPersistenceRequired);

			for (int i = 0; i < 200; i++) {
				GremlinSpawner.spawnNear(here(), player().blockPosition());
			}

			check(others().size() == 6, "With three that someone keeps there are " + others());
			near(here()).forEach(Entity::discard);
		});
	}

	private BlockPos findBud(int size) {
		return onServer(level -> {
			ServerLevel there = here();
			SectionPos middle = SectionPos.of(player().blockPosition());

			for (int x = -size; x <= size; x++) {
				for (int z = -size; z <= size; z++) {
					LevelChunk chunk = there.getChunk(middle.x() + x, middle.z() + z);

					for (int i = 0; i < chunk.getSectionsCount(); i++) {
						LevelChunkSection section = chunk.getSection(i);

						if (section.maybeHas(state -> state.is(Blocks.BUDDING_AMETHYST))) {
							for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 15, 15, 15)) {
								if (section.getBlockState(pos.getX(), pos.getY(), pos.getZ()).is(Blocks.BUDDING_AMETHYST)) {
									return SectionPos.of(middle.x() + x, there.getSectionYFromSectionIndex(i), middle.z() + z).origin().offset(pos);
								}
							}
						}
					}
				}
			}

			return null;
		});
	}

	private void spawnAroundGeode() {
		goTo(Level.OVERWORLD, 0, 60, 0);
		BlockPos bud = findBud(6);
		check(bud != null, "No geode found");
		goTo(Level.OVERWORLD, bud.getX() + 18, bud.getY(), bud.getZ() + 8);
		int[] count = {0};
		long[] time = {0};
		Gremlin[] last = {null};

		for (int i = 0; i < 100; i++) {
			server(level -> {
				near(here()).forEach(Entity::discard);
				long start = System.nanoTime();
				Gremlin gremlin = GremlinSpawner.spawnAroundGeode(here(), player().blockPosition());
				time[0] += System.nanoTime() - start;

				if (gremlin != null) {
					count[0]++;
					last[0] = gremlin;
					check(gremlin.ore == GremlinType.AMETHYST && !gremlin.isInWall(), "Wrong gremlin at a geode");
					check(BlockPos.betweenClosedStream(gremlin.blockPosition().offset(-18, -18, -18), gremlin.blockPosition().offset(18, 18, 18))
							.anyMatch(pos -> here().getBlockState(pos).is(Blocks.BUDDING_AMETHYST)), "No geode at " + gremlin.blockPosition());
				}
			});

			if (i % 10 == 9) {
				context.waitTick();
			}
		}

		System.out.println("PLAYTHROUGH measured: at a geode " + bud + " of 100 tries " + count[0] + " worked, each took " + time[0] / 100000 + " microseconds");
		check(count[0] > 20, "Only " + count[0] + " amethyst gremlins appeared");
		int most = onServer(level -> {
			near(here()).forEach(Entity::discard);

			for (int i = 0; i < 50; i++) {
				GremlinSpawner.spawnAroundGeode(here(), player().blockPosition());
			}

			return near(here()).size();
		});
		check(most == 2, most + " amethyst gremlins at a time");
		Gremlin one = onServer(level -> near(here()).getFirst());
		photographWild(one, "wild-gremlin-geode");
		server(level -> near(here()).forEach(Entity::discard));
		// Where no geode is.
		goTo(Level.OVERWORLD, bud.getX(), 200, bud.getZ());
		server(level -> check(GremlinSpawner.spawnAroundGeode(here(), player().blockPosition()) == null, "An amethyst gremlin in the sky"));
	}

	private void spawnInNether() {
		Found all = new Found();

		for (int place = 0; place < 6; place++) {
			goTo(Level.NETHER, place * 96, place % 2 == 0 ? 24 : 60, 40);
			Found some = spawnMany(80);
			all.count += some.count;
			some.kinds.forEach((type, count) -> all.kinds.merge(type, count, Integer::sum));
		}

		System.out.println("PLAYTHROUGH measured: in the Nether of 480 tries " + all.count + " worked: " + all.kinds);
		check(all.count > 60, "Only " + all.count + " worked");
		check(all.kinds.keySet().stream().allMatch(type -> type.home == GremlinType.Home.NETHER), "Wrong gremlins in the Nether");

		for (GremlinType type : List.of(GremlinType.NETHER_GOLD, GremlinType.NETHER_QUARTZ, GremlinType.ANCIENT_DEBRIS)) {
			Gremlin wild = onServer(level -> {
				near(here()).forEach(Entity::discard);

				for (int i = 0; i < 40; i++) {
					Gremlin gremlin = GremlinSpawner.spawnNear(here(), player().blockPosition());

					if (gremlin != null) {
						Vec3 pos = gremlin.position();
						gremlin.discard();
						// The rare one would take hours.
						return spawn(here(), Gremlins.TYPES.get(type), pos, 0.0F);
					}
				}

				return null;
			});
			check(wild != null, "No place for " + type);
			photographWild(wild, "wild-gremlin-" + type.id());
			goTo(Level.NETHER, type.ordinal() * 96, 60, 40);
		}

		goTo(Level.OVERWORLD, 0.5, FLOOR, 0.5);
	}

	// Leaving and coming back

	private void prepareToLeave() {
		darkRoom();
		server(level -> {
			Gremlin stays = put(level, GremlinType.DIAMOND, 2.5, 2.5, 180.0F);
			level.setBlockAndUpdate(new BlockPos(2, FLOOR - 1, 2), Blocks.DEEPSLATE.defaultBlockState());
			stays.finalizeSpawn(level, level.getCurrentDifficultyAt(stays.blockPosition()), EntitySpawnReason.SPAWN_ITEM_USE, null);
			stays.setCustomName(Component.literal("Sparkle"));
			stays.setNoAi(true);
			put(level, GremlinType.GOLD, -2.5, 2.5, 180.0F).setNoAi(true);
		});
		context.waitTicks(10);
		// Its light is still there when the world is saved, because no time passes.
		command("tick freeze");
		context.waitTicks(3);
		server(level -> arenaGremlins(level).stream().filter(gremlin -> gremlin.ore == GremlinType.GOLD).forEach(Entity::discard));
		context.waitTicks(10);
		long lights = onServer(GremlinPlaythroughTest::countLights);
		check(lights == 2, lights + " lights are saved");
	}

	private void comeBack() {
		command("tick unfreeze");
		context.waitTicks(40);
		server(level -> {
			List<Gremlin> gremlins = arenaGremlins(level);
			check(gremlins.size() == 1 && gremlins.getFirst().ore == GremlinType.DIAMOND && gremlins.getFirst().isDeepslate(), "Not the same gremlin: " + gremlins);
			check(countLights(level) == 1 && level.getBlockState(gremlins.getFirst().glowPos()).is(Gremlins.GLOW), countLights(level) + " lights after coming back");
		});
		fly(2.5, FLOOR + 0.2, 0.2, 20.0F);
		photograph("gremlin-after-coming-back");
	}

	// Helpers

	private void lookAt(Vec3 target) {
		float[] angles = context.computeOnClient(client -> {
			Vec3 way = target.subtract(client.player.getEyePosition());
			return new float[] {(float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()))};
		});
		context.getInput().lookAt(angles[0], angles[1]);
	}

	private void fly(double x, double y, double z, float pitch) {
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(x, y, z);
		});
		context.waitTicks(3);
		context.getInput().lookAt(0.0F, pitch);
		context.waitTicks(3);
	}

	private void film(String name, int ticks, int picturesPerTick) {
		film(name, ticks, picturesPerTick, level -> false);
	}

	/** Films a clip at the real speed until something happens or the time is over. The build puts the pictures together on one sheet. */
	private void film(String name, int ticks, int picturesPerTick, Predicate<ServerLevel> end) {
		AtomicInteger unsaved = new AtomicInteger();

		for (int tick = 0; tick < ticks && !onServer(end::test); tick++) {
			for (int i = 0; i < picturesPerTick; i++) {
				String file = "clip-%s-%03d.png".formatted(name, tick * picturesPerTick + i);
				float partialTick = (float) i / picturesPerTick;
				unsaved.incrementAndGet();
				context.runOnClient(client -> photographNow(client, file, partialTick, unsaved));
			}

			context.waitTick();
		}

		context.waitFor(client -> unsaved.get() == 0);
	}

	/** Without waiting for the next tick, unlike the pictures of the test framework. */
	private static void photographNow(Minecraft client, String file, float partialTick, AtomicInteger unsaved) {
		DeltaTracker time = new DeltaTracker() {
			@Override
			public float getGameTimeDeltaTicks() {
				return 1.0F;
			}

			@Override
			public float getGameTimeDeltaPartialTick(boolean ignoreFrozenGame) {
				return partialTick;
			}

			@Override
			public float getRealtimeDeltaTicks() {
				return 1.0F;
			}
		};
		client.gameRenderer.update(time);
		client.gameRenderer.extract(time, true);
		client.gameRenderer.render();
		RenderSystem.getDevice().createCommandEncoder().submit();
		Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
			try (image) {
				Path folder = FabricLoader.getInstance().getGameDir().resolve("screenshots");
				Files.createDirectories(folder);
				image.writeToFile(folder.resolve(file));
			} catch (java.io.IOException problem) {
				throw new java.io.UncheckedIOException(problem);
			} finally {
				unsaved.decrementAndGet();
			}
		});
	}

	private void photographWithHud(String name) {
		context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix());
	}

	private void photograph(String name) {
		context.waitTicks(5);
		world.getConnection().waitForChunksRender();
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
		photographWithHud(name);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
	}

	private void waitUntil(Predicate<ServerLevel> condition, int ticks, String problem) {
		for (int i = 0; i < ticks; i++) {
			if (onServer(condition::test)) {
				return;
			}

			context.waitTick();
		}

		throw new AssertionError(problem);
	}

	private static <T extends Entity> T spawn(ServerLevel level, EntityType<T> type, Vec3 pos, float yaw) {
		T entity = type.create(level, EntitySpawnReason.COMMAND);
		entity.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		entity.setYHeadRot(yaw);
		entity.setYBodyRot(yaw);
		level.addFreshEntity(entity);
		return entity;
	}

	private ServerPlayer player() {
		return world.getConnection().getServerPlayer();
	}

	private void server(Consumer<ServerLevel> action) {
		world.getServer().runOnServer(server -> action.accept(world.getConnection().getServerLevel()));
	}

	private <T> T onServer(Function<ServerLevel, T> action) {
		return world.getServer().computeOnServer(server -> action.apply(world.getConnection().getServerLevel()));
	}

	private void command(String command) {
		world.getServer().runCommand(command);
	}

	private static void check(boolean condition, String problem) {
		if (!condition) {
			throw new AssertionError(problem);
		}
	}
}
