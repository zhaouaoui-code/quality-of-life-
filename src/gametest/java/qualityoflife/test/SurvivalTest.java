package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.obsidian.ChippedObsidianBlock;
import qualityoflife.obsidian.Obsidian;
import qualityoflife.obsidian.ObsidianShuriken;
import qualityoflife.obsidian.ShurikenPouchItem;
import qualityoflife.sapling.GrowingPlant;
import qualityoflife.sapling.Saplinger;
import qualityoflife.sapling.SaplingerType;
import qualityoflife.sapling.Saplingers;

/**
 * Plays an evening in an ordinary survival world, with hills and forests that the game generated: meets a
 * saplinger and grows trees, crafts at a table, fights at night, and comes back after saving and quitting.
 */
public class SurvivalTest implements FabricClientGameTest {
	private static final int REACH = 16;
	private static final String ATTACKED = "attacked ";

	private final List<String> failures = new ArrayList<>();
	private final Map<BlockPos, BlockState> grownTree = new HashMap<>();
	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	private BlockPos camp = BlockPos.ZERO;
	private boolean isLeaving;
	private final Set<BlockPos> battlefields = new HashSet<>();
	/** Where every thrown shuriken was last. */
	private final Map<Integer, Vec3> flights = new HashMap<>();
	private final Set<Integer> crossed = new HashSet<>();
	private final Set<Integer> struck = new HashSet<>();

	private interface Step {
		void run() throws Exception;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("survival")) {
			return;
		}

		this.context = context;
		watchSaplingers();
		TestWorldSave save;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("mushrooms");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL);
			settings.setDifficulty(Difficulty.NORMAL);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			save = singleplayer.getWorldSave();
			context.getInput().resizeWindow(1280, 720);
			context.waitTicks(5);
			step("finding a forest", this::findForest);
			step("meeting a saplinger", this::meetSaplinger);
			step("growing trees in a forest", this::growTrees);
			step("crafting a chipper", this::craftChipper);
			step("chipping obsidian", this::chip);
			step("crafting shuriken", this::craftShuriken);
			step("crafting and filling a pouch", this::craftPouch);
			step("fighting zombies", this::fightZombies);
			step("getting ready to leave", this::prepareToLeave);
		}

		for (int i = 1; i <= 4; i++) {
			try (TestSingleplayerContext singleplayer = save.open()) {
				this.world = singleplayer;
				step("looking for the saplinger again", this::findSaplingerAgain);
				step("leaving another saplinger", this::leaveSaplinger);
			}
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			step("coming back", this::comeBack);
		}

		if (!this.failures.isEmpty()) {
			throw new AssertionError("Survival problems:\n" + String.join("\n", this.failures));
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

			if (context.computeOnClient(client -> client.player.isDeadOrDying())) {
				context.runOnClient(client -> client.player.respawn());
				context.waitTicks(20);
			}

			context.setScreen(() -> null);
		}
	}

	// Saplingers

	private void findForest() {
		this.camp = onServer(level -> {
			// The game picks one of several places to start at. From here it is always the same forest, beside a hill with caves.
			BlockPos start = new BlockPos(9, 80, 0);

			for (int ring = 0; ring < 80; ring++) {
				for (int x = -ring; x <= ring; x++) {
					for (int z = -ring; z <= ring; z++) {
						BlockPos middle = start.offset(x * 40, 0, z * 40);

						if (Math.max(Math.abs(x), Math.abs(z)) == ring && isForest(level, middle) && isForest(level, middle.offset(28, 0, 28)) && isForest(level, middle.offset(-28, 0, 28))
								&& isForest(level, middle.offset(28, 0, -28)) && isForest(level, middle.offset(-28, 0, -28))) {
							BlockPos spot = openSpot(level, middle, Set.of());

							if (spot != null) {
								return spot;
							}
						}
					}
				}
			}

			throw new AssertionError("No forest");
		});
		System.out.println("PLAYTHROUGH measured: a forest at " + this.camp + ", " + onServer(level -> level.getBiome(this.camp).getRegisteredName()));
		command("time set day");
		goTo(this.camp);
		world.getConnection().waitForChunksRender();
		check(onServer(level -> !player().isCreative() && level.getDifficulty() == Difficulty.NORMAL), "This should be survival");
	}

	private static boolean isForest(ServerLevel level, BlockPos pos) {
		return level.getUncachedNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(80), QuartPos.fromBlock(pos.getZ())).is(SaplingerType.OAK.biomes);
	}

	/** A place on the ground where someone can stand and a sapling could grow. */
	private static BlockPos openSpot(ServerLevel level, BlockPos middle, Set<BlockPos> used) {
		for (int ring = 0; ring < 28; ring++) {
			for (int x = -ring; x <= ring; x++) {
				for (int z = -ring; z <= ring; z++) {
					if (Math.max(Math.abs(x), Math.abs(z)) != ring) {
						continue;
					}

					BlockPos column = middle.offset(x, 0, z);
					level.getChunk(column);
					BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
					BlockPos beside = spot.south(2);

					if (SaplingerType.OAK.canGrowAt(level, spot) && level.isEmptyBlock(spot.above()) && SaplingerType.OAK.canGrowAt(level, beside) && level.isEmptyBlock(beside.above())
							&& SaplingerType.OAK.canGrowAt(level, spot.south()) && level.isEmptyBlock(spot.south().above()) && used.stream().noneMatch(other -> other.closerThan(spot, 12.0))) {
						return spot;
					}
				}
			}
		}

		return null;
	}

	private void meetSaplinger() {
		int waited = 0;

		while (onServer(level -> near(level, Saplinger.class).isEmpty()) && waited < 3700) {
			context.waitTick();
			waited++;
		}

		check(waited < 3700, "None turned up in " + waited / 20 + " seconds");
		String kinds = onServer(level -> near(level, Saplinger.class).stream().map(saplinger -> saplinger.sapling + " " + Math.round(saplinger.distanceTo(player())) + " blocks away").toList().toString());
		System.out.println("PLAYTHROUGH measured: after " + waited + " ticks there was " + kinds);
		// Walk up to it and look at it.
		BlockPos there = onServer(level -> near(level, Saplinger.class).getFirst().blockPosition());
		goTo(there.north(3));
		lookAt(onServer(level -> near(level, Saplinger.class).getFirst().getEyePosition()));
		photograph("forest-saplinger");
	}

	/** At several places in the forest: it follows the carrot, grows a tree, and no block of the forest is lost. */
	private void growTrees() {
		countRoom();
		// The camp has to stay free of trunks and low branches, because everything else happens there.
		Set<BlockPos> used = new HashSet<>(List.of(this.camp, this.camp.offset(8, 0, 8), this.camp.offset(8, 0, -8), this.camp.offset(-8, 0, 8), this.camp.offset(-8, 0, -8)));
		int planted = 0;
		int refused = 0;

		for (int i = 0; i < 14 && planted < 6; i++) {
			BlockPos spot = onServer(level -> openSpot(level, this.camp, used));

			if (spot == null) {
				break;
			}

			used.add(spot);
			SaplingerType type = i % 2 == 0 ? SaplingerType.OAK : SaplingerType.BIRCH;
			goTo(spot);
			hold(new ItemStack(Items.CARROT, 8));
			server(level -> {
				near(level, Saplinger.class).forEach(Entity::discard);
				// They would come for the carrot too, and one of them could get it.
				near(level, Pig.class).forEach(Entity::discard);
				spawn(level, Saplingers.TYPES.get(type), Vec3.atBottomCenterOf(spot.south(2)));
			});
			// It comes for the carrot by itself.
			waitUntil(level -> near(level, Saplinger.class).getFirst().distanceTo(player()) < 2.6F, 200, "It does not come for the carrot");
			Map<BlockPos, BlockState> before = blocks(spot);
			lookAt(onServer(level -> near(level, Saplinger.class).getFirst().getBoundingBox().getCenter()));
			context.waitTicks(2);
			Saplinger fed = onServer(level -> near(level, Saplinger.class).getFirst());
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(3);
			int carrots = onServer(level -> player().getMainHandItem().getCount());
			check(carrots == 7 || carrots == 8, carrots + " carrots left");
			boolean grew = carrots == 7;
			check(onServer(level -> fed.isRemoved()) == grew, grew ? "It grew a tree but is still there" : "It is gone without a tree");

			if (!grew) {
				refused++;
				context.takeScreenshot(TestScreenshotOptions.of("forest-refused-" + refused).disableCounterPrefix());
			}

			float health = onServer(level -> player().getHealth());

			System.out.println("PLAYTHROUGH measured: " + type + " at " + spot.south(2) + ", health " + health + ", monsters: " + monsters());

			for (int tick = 0; tick < 110; tick++) {
				context.waitTick();
				String harm = findHarm(health);

				if (harm.startsWith(ATTACKED)) {
					System.out.println("PLAYTHROUGH measured: after " + tick + " ticks " + harm + ", monsters: " + monsters());
				} else {
					check(harm.isEmpty(), "The tree hurts the player after " + tick + " ticks: " + harm + ", monsters: " + monsters());
				}

				health = onServer(level -> player().getHealth());
				check(onServer(level -> near(level, Saplinger.class).stream().noneMatch(Entity::isInWall)), "The tree suffocates a saplinger");
			}

			Map<BlockPos, BlockState> after = blocks(spot);
			before.forEach((pos, state) -> {
				BlockState now = after.get(pos);
				boolean soil = isSoil(state) && now != null && isSoil(now);
				check(soil || now != null && now.getBlock() == state.getBlock(), type + " at " + spot + " replaced " + state + " at " + pos + " with " + now);
			});
			int more = after.size() - before.size();
			check(grew == more > 4, (grew ? "It took the carrot and grew " : "It kept the carrot but grew ") + more + " blocks");

			if (grew) {
				planted++;
				after.forEach((pos, state) -> {
					if (!before.containsKey(pos)) {
						this.grownTree.put(pos, state);
					}
				});
				// Up on the hill, not in a cave below it.
				goTo(onServer(level -> level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, spot.north(9))));
				lookAt(Vec3.atCenterOf(spot.above(7)));
				photograph("forest-tree-" + planted);
			}
		}

		System.out.println("PLAYTHROUGH measured: " + planted + " trees grew in the forest, at " + refused + " places there was no room");
		check(planted >= 1, "Nothing grew at " + refused + " places");
	}

	/** What takes health away from the player, or nothing. Monsters may do that, but never the tree. */
	private String findHarm(float before) {
		return onServer(level -> {
			ServerPlayer player = player();

			if (player.isInWall()) {
				return "inside " + level.getBlockState(BlockPos.containing(player.getEyePosition())) + " at " + player.position();
			}

			if (player.getHealth() >= before) {
				return "";
			}

			DamageSource source = player.getLastDamageSource();
			String cause = source == null ? "something unknown" : source.getMsgId() + " from " + source.getEntity();
			return (source != null && source.getEntity() instanceof Enemy ? ATTACKED : "") + "from " + before + " to " + player.getHealth() + " health by " + cause + " at " + player.position();
		});
	}

	private String monsters() {
		return onServer(level -> level.getEntitiesOfClass(Monster.class, player().getBoundingBox().inflate(24.0)).stream()
				.map(monster -> monster.getType().toShortString() + " " + Math.round(monster.distanceTo(player())) + " blocks away").toList().toString());
	}

	/** How often there is room between the trees of a forest. */
	private void countRoom() {
		for (SaplingerType type : List.of(SaplingerType.OAK, SaplingerType.BIRCH)) {
			String result = onServer(level -> {
				Set<BlockPos> used = new HashSet<>();
				List<String> blocked = new ArrayList<>();
				int free = 0;

				for (BlockPos spot = openSpot(level, this.camp, used); spot != null && used.size() < 30; spot = openSpot(level, this.camp, used)) {
					used.add(spot);

					if (type.plan(level, spot) != null) {
						free++;
						continue;
					}

					List<String> above = new ArrayList<>();

					for (int up = 0; up < 18; up++) {
						BlockState state = level.getBlockState(spot.above(up));

						if (!GrowingPlant.canReplace(state)) {
							above.add(up + " " + state.getBlock());
						}
					}

					blocked.add(above.toString());
				}

				return type + " fits at " + free + " of " + used.size() + " places, elsewhere there is " + blocked;
			});
			System.out.println("PLAYTHROUGH measured: " + result);
		}
	}

	private static boolean isSoil(BlockState state) {
		return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.PODZOL) || state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.COARSE_DIRT);
	}

	/** Everything but air, leaves and weak plants. */
	private Map<BlockPos, BlockState> blocks(BlockPos middle) {
		return onServer(level -> {
			Map<BlockPos, BlockState> blocks = new HashMap<>();

			for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-REACH, -4, -REACH), middle.offset(REACH, 45, REACH))) {
				BlockState state = level.getBlockState(pos);

				if (!GrowingPlant.canReplace(state)) {
					blocks.put(pos.immutable(), state);
				}
			}

			return blocks;
		});
	}

	// Obsidian

	/** Puts a crafting table in front of the player and opens it with a click. */
	private void openTable() {
		closeScreen();
		goTo(this.camp);
		BlockPos table = this.camp.south(2);
		server(level -> level.setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState()));
		context.waitTicks(3);
		context.getInput().lookAt(table);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		check(onServer(level -> player().containerMenu instanceof CraftingMenu), "The table did not open");
	}

	private void craftChipper() {
		give(Items.IRON_INGOT, 1, Items.BLAZE_ROD, 1);
		openTable();
		lay(Items.IRON_INGOT, 2);
		lay(Items.BLAZE_ROD, 5);
		context.takeScreenshot(TestScreenshotOptions.of("crafting-chipper").disableCounterPrefix());
		check(inSlot(0).is(Obsidian.CHIPPER), "The table offers " + inSlot(0));
		takeResult();
		check(count(Obsidian.CHIPPER) == 1 && count(Items.IRON_INGOT) == 0 && count(Items.BLAZE_ROD) == 0, "It should cost one ingot and one rod");
	}

	/** Four blocks of obsidian among the hills, chipped until nothing is left. */
	private void chip() {
		closeScreen();
		context.waitTicks(3);
		takeInHand(Obsidian.CHIPPER);
		goTo(this.camp);
		int blocks = 4;
		int before = 0;

		for (int i = 0; i < blocks; i++) {
			BlockPos obsidian = this.camp.south(2);
			server(level -> level.setBlockAndUpdate(obsidian, Blocks.OBSIDIAN.defaultBlockState()));
			context.waitTicks(3);
			context.getInput().lookAt(obsidian);
			context.getInput().holdKey(options -> options.keyUse);
			waitUntil(level -> level.getBlockState(obsidian).isAir(), 160, "The obsidian is still there");
			context.getInput().releaseKey(options -> options.keyUse);
			// Walk over the chips.
			context.getInput().lookAt(0.0F, 20.0F);
			context.getInput().holdKeyFor(options -> options.keyUp, 14);
			context.waitTicks(15);
			goTo(this.camp);
			int now = count(Obsidian.CHIP);
			check(now - before >= 7 && now - before <= 12, "Picked up " + (now - before) + " chips");
			before = now;
		}

		System.out.println("PLAYTHROUGH measured: " + blocks + " obsidian gave " + count(Obsidian.CHIP) + " chips to pick up");
	}

	private void craftShuriken() {
		int chips = count(Obsidian.CHIP);
		int crafts = Math.min(chips / 3, 12);
		check(crafts >= 6, "Only " + chips + " chips");
		openTable();
		click(slotWith(Obsidian.CHIP), false);
		int held = carried().getCount();

		for (int i = 0; i < crafts * 3 && i < held; i++) {
			click(1 + i % 3, true);
		}

		click(emptySlot(), false);
		check(inSlot(0).is(Obsidian.SHURIKEN), "The table offers " + inSlot(0));
		context.takeScreenshot(TestScreenshotOptions.of("crafting-shuriken").disableCounterPrefix());
		int expected = Math.min(crafts, held / 3);
		// A click with shift makes as many as possible.
		context.runOnClient(client -> client.gameMode.handleContainerInput(client.player.containerMenu.containerId, 0, 0, ContainerInput.QUICK_MOVE, client.player));
		context.waitTicks(3);
		check(count(Obsidian.SHURIKEN) == expected, "Made " + count(Obsidian.SHURIKEN) + " shuriken instead of " + expected);
		check(count(Obsidian.CHIP) == chips - expected * 3, "It should cost three chips each");
	}

	private void craftPouch() {
		int shuriken = count(Obsidian.SHURIKEN);
		int ingots = count(Items.IRON_INGOT);
		give(Items.BUNDLE, 1, Items.IRON_INGOT, 4);
		List<Item> spores = List.of(Mushrooms.SPORES.get(MushroomType.RED), Mushrooms.SPORES.get(MushroomType.BROWN), Mushrooms.SPORES.get(MushroomType.CRIMSON), Mushrooms.SPORES.get(MushroomType.WARPED));
		give(spores.get(0), 1, spores.get(1), 1);
		give(spores.get(2), 1, spores.get(3), 1);
		openTable();
		lay(Items.BUNDLE, 5);
		lay(Items.IRON_INGOT, 2, 4, 6, 8);
		lay(spores.get(0), 1);
		lay(spores.get(1), 3);
		lay(spores.get(2), 7);
		check(inSlot(0).isEmpty(), "Three kinds of spores should not be enough for " + inSlot(0));
		lay(spores.get(3), 9);
		check(inSlot(0).is(Obsidian.SHURIKEN_POUCH), "The table offers " + inSlot(0));
		context.takeScreenshot(TestScreenshotOptions.of("crafting-pouch").disableCounterPrefix());
		takeResult();
		check(count(Obsidian.SHURIKEN_POUCH) == 1 && count(Items.IRON_INGOT) == ingots && count(Items.BUNDLE) == 0 && spores.stream().allMatch(item -> count(item) == 0), "It should cost the bundle, four iron ingots and the spores");

		// Fill it in the inventory.
		closeScreen();
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		check(onServer(level -> player().containerMenu instanceof InventoryMenu), "The inventory did not open");
		click(slotWith(Obsidian.SHURIKEN_POUCH), false);

		while (count(Obsidian.SHURIKEN) > 0) {
			int before = count(Obsidian.SHURIKEN);
			click(slotWith(Obsidian.SHURIKEN), false);
			check(count(Obsidian.SHURIKEN) < before, "The pouch does not take them");
		}

		context.takeScreenshot(TestScreenshotOptions.of("filling-pouch").disableCounterPrefix());
		click(emptySlot(), false);
		closeScreen();
		context.waitTicks(3);
		int inside = onServer(level -> ShurikenPouchItem.getCount(player().getInventory().getItem(pouchSlot())));
		check(inside == Math.min(shuriken, 16), inside + " in the pouch instead of " + shuriken);
	}

	private int pouchSlot() {
		for (int i = 0; i < player().getInventory().getContainerSize(); i++) {
			if (player().getInventory().getItem(i).is(Obsidian.SHURIKEN_POUCH)) {
				return i;
			}
		}

		throw new AssertionError("There is no pouch");
	}

	/** They come from the dark on their own feet, one after the other. */
	private void fightZombies() {
		BlockPos[] line = onServer(this::clearLine);
		command("time set midnight");
		goTo(line[0]);
		int before = onServer(level -> {
			ItemStack pouch = new ItemStack(Obsidian.SHURIKEN_POUCH);
			pouch.set(Obsidian.POUCH_SHURIKEN, 16);
			// Only the zombies of this test, and none from the caves below.
			level.getGameRules().set(GameRules.SPAWN_MONSTERS, false, level.getServer());
			near(level, Monster.class).forEach(Entity::discard);
			near(level, ObsidianShuriken.class).forEach(Entity::discard);
			player().setHealth(player().getMaxHealth());
			player().getInventory().clearContent();
			player().getInventory().setItem(player().getInventory().getSelectedSlot(), pouch);
			return 16;
		});
		context.waitTicks(10);

		for (int i = 0; i < 2; i++) {
			server(level -> {
				near(level, ObsidianShuriken.class).forEach(Entity::discard);
				spawn(level, EntityTypes.ZOMBIE, Vec3.atBottomCenterOf(line[1])).setTarget(player());
			});
			int ticks = 0;
			List<String> fight = new ArrayList<>();
			this.flights.clear();
			this.crossed.clear();
			this.struck.clear();

			while (onServer(level -> player().isAlive() && !zombies(level).isEmpty()) && ticks < 400) {
				Vec3 target = onServer(level -> zombies(level).stream().filter(zombie -> zombie.distanceTo(player()) < 10.0F).findFirst().map(zombie -> findAim(level, zombie)).orElse(null));

				if (target != null) {
					lookAt(target);
					context.getInput().pressKey(options -> options.keyUse);
				}

				if (ticks % 10 == 0) {
					fight.add(onServer(level -> zombies(level).isEmpty() ? "gone" : String.format("%.1f blocks away with %.0f health", zombies(level).getFirst().distanceTo(player()), zombies(level).getFirst().getHealth())));
				}

				if (ticks == 40) {
					context.takeScreenshot(TestScreenshotOptions.of("zombie-at-night-" + (i + 1)).disableCounterPrefix());
				}

				context.waitTick();
				ticks++;
				server(this::followShuriken);
			}

			System.out.println("PLAYTHROUGH measured: the zombie was " + fight);
			System.out.println("PLAYTHROUGH measured: of " + this.flights.size() + " shuriken seen, " + this.struck.size() + " struck, " + this.crossed.size() + " crossed the zombie, and the others ended at "
					+ onServer(level -> near(level, ObsidianShuriken.class).stream().filter(shuriken -> !this.struck.contains(shuriken.getId()))
							.map(shuriken -> shuriken.position() + (shuriken.isStuck() ? " in " + level.getBlockState(shuriken.blockPosition().below()) : " flying")).toList()));
			check(this.struck.containsAll(this.crossed), "A shuriken flew through the zombie without hurting it");
			check(ticks < 400, "The zombie is still there after " + ticks + " ticks");
			System.out.println("PLAYTHROUGH measured: a zombie at " + Math.round(Math.sqrt(line[0].distSqr(line[1]))) + " blocks was gone after " + ticks + " ticks, "
					+ onServer(level -> ShurikenPouchItem.getCount(player().getMainHandItem())) + " of " + before + " shuriken left, health " + onServer(level -> player().getHealth()));
		}

		check(onServer(level -> player().isAlive()), "The player died");
		context.waitTicks(10);
		int left = onServer(level -> ShurikenPouchItem.getCount(player().getMainHandItem()));
		check(left > 0 && left < before - 4, left + " left in the pouch");
	}

	private List<Zombie> zombies(ServerLevel level) {
		return near(level, Zombie.class).stream().filter(zombie -> zombie.isAlive() && zombie.distanceTo(player()) < 40.0F).sorted(Comparator.comparingDouble(zombie -> zombie.distanceToSqr(player()))).toList();
	}

	/** The body or, behind a ledge, the head. A little higher than that, because a shuriken drops as it flies. */
	private Vec3 findAim(ServerLevel level, Zombie zombie) {
		for (double height : new double[] {0.5, 0.85}) {
			Vec3 spot = zombie.position().add(0.0, height * zombie.getBbHeight(), 0.0);
			boolean isClear = true;

			for (double margin : new double[] {-0.2, 0.2}) {
				isClear &= level.clip(new ClipContext(player().getEyePosition(), spot.add(0.0, margin, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player())).getType() == HitResult.Type.MISS;
			}

			if (isClear) {
				return spot.add(0.0, 0.3, 0.0);
			}
		}

		return null;
	}

	private void followShuriken(ServerLevel level) {
		for (ObsidianShuriken shuriken : near(level, ObsidianShuriken.class)) {
			Vec3 to = shuriken.position();
			Vec3 from = this.flights.put(shuriken.getId(), to);

			for (Zombie zombie : zombies(level)) {
				if (!to.equals(from) && zombie.getBoundingBox().inflate(0.1).clip(from == null ? player().getEyePosition() : from, to).isPresent()) {
					this.crossed.add(shuriken.getId());
				}
			}
		}
	}

	/** Two places on the ground with nothing between them. */
	private BlockPos[] clearLine(ServerLevel level) {
		for (int i = 0; i < 40; i++) {
			BlockPos from = openSpot(level, this.camp.offset(i * 7 % 50 - 25, 0, i * 11 % 50 - 25), this.battlefields);

			if (from == null) {
				continue;
			}

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				BlockPos to = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, from.relative(direction, 9));
				boolean clear = Math.abs(to.getY() - from.getY()) <= 2 && level.getFluidState(to.below()).isEmpty();

				for (double height : new double[] {0.3, 1.6}) {
					clear &= level.clip(new ClipContext(Vec3.atBottomCenterOf(from).add(0.0, height + 0.8, 0.0), Vec3.atBottomCenterOf(to).add(0.0, height + 0.8, 0.0),
							ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player())).getType() == HitResult.Type.MISS;
				}

				if (clear) {
					this.battlefields.add(from);
					return new BlockPos[] {from, to};
				}
			}
		}

		throw new AssertionError("There is no clear line in the forest");
	}

	// Saving

	private void prepareToLeave() {
		command("time set day");
		goTo(this.camp);
		server(level -> {
			near(level, Monster.class).forEach(Entity::discard);
			near(level, ObsidianShuriken.class).forEach(Entity::discard);
			near(level, ItemEntity.class).forEach(Entity::discard);
			ItemStack pouch = new ItemStack(Obsidian.SHURIKEN_POUCH);
			pouch.set(Obsidian.POUCH_SHURIKEN, 13);
			pouch.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.POWER), 4);
			player().getInventory().clearContent();
			player().getInventory().setItem(player().getInventory().getSelectedSlot(), pouch);
			// A half chipped block, and a wall for a shuriken to stay in.
			level.setBlockAndUpdate(this.camp.east(2), Obsidian.CHIPPED_OBSIDIAN.defaultBlockState().setValue(ChippedObsidianBlock.CHIPS, 5));

			for (int i = 0; i < 3; i++) {
				level.setBlockAndUpdate(this.camp.south(4).above(i), Blocks.COBBLESTONE.defaultBlockState());
				level.removeBlock(this.camp.south(2).above(i), false);
				this.grownTree.remove(this.camp.south(2).above(i));
				this.grownTree.remove(this.camp.south(4).above(i));
			}
		});
		context.waitTicks(5);

		// Until one stays whole.
		for (int i = 0; i < 12 && onServer(level -> near(level, ObsidianShuriken.class).isEmpty()); i++) {
			lookAt(Vec3.atCenterOf(this.camp.south(4).above()));
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(35);
		}

		check(onServer(level -> near(level, ObsidianShuriken.class).size() == 1 && near(level, ObsidianShuriken.class).getFirst().isStuck()), "No shuriken stuck in the wall");
		server(level -> player().getMainHandItem().set(Obsidian.POUCH_SHURIKEN, 9));
		leaveSaplinger();
	}

	/** Right before the world is closed, so that it is saved as new as it can be. */
	private void leaveSaplinger() {
		server(level -> {
			near(level, Saplinger.class).forEach(Entity::discard);
			this.isLeaving = true;

			// About one in seventy birches grows a branch through this place.
			for (BlockPos pos : List.of(this.camp.north(4), this.camp.north(4).above())) {
				level.removeBlock(pos, false);
				this.grownTree.remove(pos);
			}

			Saplinger saplinger = spawn(level, Saplingers.TYPES.get(SaplingerType.BIRCH), Vec3.atBottomCenterOf(this.camp.north(4)));
			saplinger.setNoAi(true);
		});
		context.waitTicks(5);
		check(onServer(level -> isSaplingerThere(level) && near(level, Saplinger.class).stream().allMatch(saplinger -> saplinger.getHealth() == saplinger.getMaxHealth() && !saplinger.isInWall())),
				"The saplinger is not well");
	}

	/** Tells what happens to every saplinger from the moment the player gets ready to leave. */
	private void watchSaplingers() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, isBlocked) -> strike(source));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> strike(source));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (this.isLeaving) {
				ServerLevel level = server.overworld();
				System.out.println("PLAYTHROUGH measured: when the server stops, " + level.getEntitiesOfClass(Saplinger.class, new AABB(this.camp).inflate(20.0)).size()
						+ " saplinger can still be seen, and its chunk is awake: " + level.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(this.camp)));
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> tell(entity, "loaded"));
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> tell(entity, "unloaded, " + entity.getRemovalReason()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> tell(entity, "killed by " + source.getMsgId() + " from " + source.getEntity()));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, isBlocked) -> tell(entity, "hurt by " + source.getMsgId() + " from " + source.getEntity()));
	}

	private void strike(DamageSource source) {
		if (source.getDirectEntity() instanceof ObsidianShuriken shuriken) {
			this.struck.add(shuriken.getId());
		}
	}

	private void tell(Entity entity, String event) {
		if (this.isLeaving && entity instanceof Saplinger saplinger) {
			System.out.println("PLAYTHROUGH measured: " + saplinger.sapling + " saplinger at " + entity.position() + " " + event + " at tick " + entity.level().getGameTime());
		}
	}

	private void findSaplingerAgain() {
		world.getConnection().waitForChunksRender();
		int waited = 0;

		while (!onServer(this::isSaplingerThere) && waited < 200) {
			context.waitTick();
			waited++;
		}

		System.out.println("PLAYTHROUGH measured: the saplinger was there after " + waited + " ticks more, at tick " + onServer(Level::getGameTime));
		check(onServer(this::isSaplingerThere), "The saplinger did not come back. There is " + onServer(level -> level.getBlockState(this.camp.north(4)) + " and " + level.getBlockState(this.camp.north(4).above())
				+ ", with " + level.getEntitiesOfClass(Entity.class, new AABB(this.camp.north(4)).inflate(6.0))));
		context.waitTicks(20);
	}

	private boolean isSaplingerThere(ServerLevel level) {
		return near(level, Saplinger.class).stream().anyMatch(saplinger -> saplinger.sapling == SaplingerType.BIRCH && saplinger.blockPosition().closerThan(this.camp.north(4), 2.0));
	}

	private void comeBack() {
		world.getConnection().waitForChunksRender();
		context.waitTicks(20);
		check(onServer(level -> player().getMainHandItem().is(Obsidian.SHURIKEN_POUCH) && ShurikenPouchItem.getCount(player().getMainHandItem()) == 9 && player().getMainHandItem().isEnchanted()),
				"The pouch came back as " + onServer(level -> player().getMainHandItem().getComponentsPatch()));
		check(onServer(level -> level.getBlockState(this.camp.east(2)).getValue(ChippedObsidianBlock.CHIPS)) == 5, "The chipped obsidian changed");
		// Others may have turned up by themselves.
		String saplingers = onServer(level -> near(level, Saplinger.class).stream().map(saplinger -> saplinger.sapling + " at " + saplinger.blockPosition()).toList().toString());
		System.out.println("PLAYTHROUGH measured: after coming back there is " + saplingers);
		check(onServer(this::isSaplingerThere), "The saplinger is gone: " + saplingers);
		check(onServer(level -> near(level, ObsidianShuriken.class).size() == 1 && near(level, ObsidianShuriken.class).getFirst().isStuck() && near(level, ObsidianShuriken.class).getFirst().gleams()),
				"The shuriken in the wall is gone, loose or dull");
		this.grownTree.forEach((pos, state) -> check(onServer(level -> level.getBlockState(pos).getBlock()) == state.getBlock(), "The tree lost " + state + " at " + pos));
		// It still works like a shuriken: picked up as a plain one.
		goTo(this.camp.south(3));
		context.waitTicks(15);
		check(onServer(level -> near(level, ObsidianShuriken.class).isEmpty()) && count(Obsidian.SHURIKEN) == 1, "It can't be picked up anymore");
		lookAt(Vec3.atCenterOf(this.camp.above(3)));
		photograph("back-in-the-forest");
	}

	// Helpers

	private void give(Item first, int firstCount, Item second, int secondCount) {
		server(level -> {
			player().getInventory().add(new ItemStack(first, firstCount));
			player().getInventory().add(new ItemStack(second, secondCount));
		});
		context.waitTicks(3);
	}

	private void hold(ItemStack stack) {
		server(level -> player().getInventory().setItem(player().getInventory().getSelectedSlot(), stack));
		context.waitTicks(3);
	}

	private void takeInHand(Item item) {
		server(level -> {
			for (int i = 0; i < player().getInventory().getContainerSize(); i++) {
				if (player().getInventory().getItem(i).is(item)) {
					ItemStack other = player().getMainHandItem().copy();
					ItemStack stack = player().getInventory().getItem(i).copy();
					player().getInventory().setItem(i, other);
					player().getInventory().setItem(player().getInventory().getSelectedSlot(), stack);
					return;
				}
			}

			throw new AssertionError("There is no " + item);
		});
		context.waitTicks(3);
	}

	private int count(Item item) {
		return onServer(level -> player().getInventory().countItem(item));
	}

	/** Takes a stack from the inventory, puts one into each of these slots, and puts back the rest. */
	private void lay(Item item, int... slots) {
		int from = slotWith(item);
		click(from, false);

		for (int slot : slots) {
			// A right click with a bundle would empty it.
			click(slot, slots.length > 1);
		}

		if (!carried().isEmpty()) {
			click(from, false);
		}
	}

	private void takeResult() {
		click(0, false);
		click(emptySlot(), false);
	}

	private int slotWith(Item item) {
		return slot(stack -> stack.is(item));
	}

	private int emptySlot() {
		return slot(ItemStack::isEmpty);
	}

	private int slot(Predicate<ItemStack> matches) {
		return onServer(level -> {
			for (Slot slot : player().containerMenu.slots) {
				if (slot.container == player().getInventory() && slot.getContainerSlot() < 36 && matches.test(slot.getItem())) {
					return slot.index;
				}
			}

			throw new AssertionError("No such slot");
		});
	}

	private ItemStack inSlot(int slot) {
		return onServer(level -> player().containerMenu.getSlot(slot).getItem().copy());
	}

	private ItemStack carried() {
		return onServer(level -> player().containerMenu.getCarried().copy());
	}

	/** Clicks on a slot with the real mouse. */
	private void click(int slot, boolean right) {
		double[] position = context.computeOnClient(client -> {
			Slot target = client.player.containerMenu.getSlot(slot);
			int left = (client.getWindow().getGuiScaledWidth() - 176) / 2;
			int top = (client.getWindow().getGuiScaledHeight() - 166) / 2;
			int scale = client.getWindow().getGuiScale();
			return new double[] {(left + target.x + 8.5) * scale, (top + target.y + 8.5) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTick();
		context.getInput().pressMouse(right ? InputConstants.MOUSE_BUTTON_RIGHT : InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	private void goTo(BlockPos pos) {
		server(level -> {
			player().teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
			player().resetFallDistance();
		});
		context.waitTicks(10);
	}

	private void lookAt(Vec3 target) {
		float[] angles = context.computeOnClient(client -> {
			Vec3 way = target.subtract(client.player.getEyePosition());
			return new float[] {(float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()))};
		});
		context.getInput().lookAt(angles[0], angles[1]);
	}

	private void photograph(String name) {
		context.waitTicks(5);
		world.getConnection().waitForChunksRender();
		context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix());
	}

	/** As the escape key does it, which also tells the server. */
	private void closeScreen() {
		context.runOnClient(client -> client.player.closeContainer());
		context.waitTicks(3);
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

	private <T extends Entity> List<T> near(ServerLevel level, Class<T> type) {
		return level.getEntitiesOfClass(type, new AABB(player().blockPosition()).inflate(70.0));
	}

	private static <T extends Entity> T spawn(ServerLevel level, EntityType<T> type, Vec3 pos) {
		T entity = type.create(level, EntitySpawnReason.COMMAND);
		entity.snapTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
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
