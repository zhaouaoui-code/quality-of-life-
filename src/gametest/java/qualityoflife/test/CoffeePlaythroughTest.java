package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.PanBlockEntity;
import qualityoflife.coffee.Roast;

/** Finds coffee bushes, dries the berries for nine days, makes coffee, runs with it, and pans for gold in a mesa. */
public class CoffeePlaythroughTest extends Playthrough {
	private static final int DAY = 24000;
	private static final int NOON = 6000;
	/** Where the road for the long run is. */
	private static final int ROAD = 220;
	private static final Item BERRIES = Coffee.BEANS.get(Roast.BERRY);
	private static final Item DARK = Coffee.BEANS.get(Roast.DARK);

	/** The ground in the savanna where everything about the pan happens. The pan stands on top of it. */
	private BlockPos place;
	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("coffee")) {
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
			command("gamerule spawn_mobs false");
			command("weather clear");
			context.waitTicks(5);
			step("bushes in a savanna", this::visitSavanna);
			step("picking berries", this::pickBerries);
			step("items", this::photographItems);
			step("holding the pan", this::hold);
			step("placing and filling the pan", this::fillPan);
			step("nine days in the sun", this::dry);
			step("every roast", this::compareRoasts);
			step("taking the beans out", this::takeOut);
			step("crafting", this::craft);
			step("drinking", this::drink);
			step("running", this::run);
			step("bushes in a jungle", this::visitJungle);
			step("gold in a mesa", this::panInMesa);
			step("gold in a desert", this::panInDesert);
		}

		finish();
	}

	// Getting around

	private BlockPos find(String name, Predicate<Holder<Biome>> biome) {
		BlockPos pos = onServer(level -> {
			BiomeResolver biomes = level.getChunkSource().getGenerator().getBiomeSource().createUncachedResolver(level.getChunkSource().randomState());
			Predicate<BlockPos> isThere = place -> biome.test(biomes.getNoiseBiome(QuartPos.fromBlock(place.getX()), QuartPos.fromBlock(80), QuartPos.fromBlock(place.getZ())));

			for (BlockPos place : BlockPos.spiralAround(BlockPos.ZERO, 60, Direction.EAST, Direction.SOUTH)) {
				BlockPos middle = place.multiply(128);

				// A big one, not just a few blocks of it.
				if (isThere.test(middle) && BlockPos.betweenClosedStream(-4, 0, -4, 4, 0, 4).filter(offset -> isThere.test(middle.offset(offset.getX() * 24, 0, offset.getZ() * 24))).count() > 70) {
					return middle;
				}
			}

			return null;
		});
		check(pos != null, "There is no big " + name + " in this world");
		System.out.println("PLAYTHROUGH measured: a " + name + " at " + pos.toShortString());
		goTo(Level.OVERWORLD, pos.getX() + 0.5, 160.0, pos.getZ() + 0.5);
		context.waitTicks(60);
		world.getConnection().waitForChunksRender();
		return pos;
	}

	private void noon() {
		command("time set noon");
		server(level -> level.getEntitiesOfClass(Entity.class, player().getBoundingBox().inflate(60.0), entity -> entity != player()).forEach(Entity::discard));
	}

	/** In survival mode, with these in the first places of the hotbar, and looking there. */
	private void stand(Vec3 pos, Vec3 target, ItemStack... hotbar) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(pos.x, pos.y, pos.z);
			player().getInventory().clearContent();
			player().removeAllEffects();
			player().setHealth(player().getMaxHealth());
			player().getFoodData().setFoodLevel(20);

			for (int i = 0; i < hotbar.length; i++) {
				player().getInventory().setItem(i, hotbar[i]);
			}
		});
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(5);
		lookAt(target);
		context.waitTicks(10);
	}

	private void watch(Vec3 camera, Vec3 target) {
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(camera.x, camera.y - 1.62, camera.z);
		});
		context.waitTicks(5);
		lookAt(target);
		context.waitTicks(5);
	}

	/** The next pictures of a clip that began with a 0. */
	private void roll(String name, int ticks) {
		for (int i = 0; i < ticks; i++) {
			filmOne(name, this.frames++);
			context.waitTick();
		}
	}

	private void filmWithoutHud(String name, int ticks, Predicate<ServerLevel> end) {
		context.getInput().pressKey(InputConstants.KEY_F1);
		film(name, ticks, 1, end);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	/** The next place where the ground is flat for two blocks in every direction, under open sky. */
	private BlockPos flatGround(BlockPos middle, int radius, Predicate<BlockState> ground) {
		return flatGround(middle, radius, ground, (level, pos) -> true);
	}

	private BlockPos flatGround(BlockPos middle, int radius, Predicate<BlockState> ground, BiPredicate<ServerLevel, BlockPos> condition) {
		BlockPos found = onServer(level -> {
			List<BlockPos> places = new ArrayList<>();

			for (int x = -radius; x <= radius; x++) {
				for (int z = -radius; z <= radius; z++) {
					BlockPos pos = top(level, middle.offset(x, 0, z)).below();

					if (level.canSeeSky(pos.above()) && BlockPos.betweenClosedStream(pos.offset(-2, 0, -3), pos.offset(2, 0, 2))
							.allMatch(near -> ground.test(level.getBlockState(near)) && top(level, near).getY() == pos.getY() + 1) && condition.test(level, pos)) {
						places.add(pos);
					}
				}
			}

			return places.stream().min(Comparator.comparingDouble(pos -> pos.distToLowCornerSqr(middle.getX(), pos.getY(), middle.getZ()))).orElse(null);
		});
		check(found != null, "There is no flat ground around " + middle.toShortString());
		// Without the grass, which would cover everything.
		server(level -> BlockPos.betweenClosed(found.offset(-4, 1, -4), found.offset(5, 2, 4)).forEach(pos -> {
			if (!level.getBlockState(pos).isAir() && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}));
		return found;
	}

	private static BlockPos top(ServerLevel level, BlockPos pos) {
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
	}

	// Bushes

	/** All bushes in the loaded chunks around the player, and how they are spread. */
	private List<BlockPos> countBushes(String name, Predicate<Holder<Biome>> biome) {
		return onServer(level -> {
			List<BlockPos> bushes = new ArrayList<>();
			Map<Integer, Integer> chunks = new TreeMap<>();
			ChunkPos middle = player().chunkPosition();

			for (int x = -7; x <= 7; x++) {
				for (int z = -7; z <= 7; z++) {
					BlockPos corner = new ChunkPos(middle.x() + x, middle.z() + z).getWorldPosition();

					if (!List.of(corner, corner.offset(15, 0, 0), corner.offset(0, 0, 15), corner.offset(15, 0, 15)).stream().allMatch(pos -> biome.test(level.getBiome(top(level, pos))))) {
						continue;
					}

					int count = 0;

					for (BlockPos column : BlockPos.betweenClosed(corner, corner.offset(15, 0, 15))) {
						BlockPos pos = top(level, column);

						if (level.getBlockState(pos).is(Coffee.COFFEE_BUSH)) {
							count++;
							bushes.add(pos.immutable());
						}
					}

					chunks.merge(count, 1, Integer::sum);
				}
			}

			int all = chunks.values().stream().mapToInt(Integer::intValue).sum();
			int with = all - chunks.getOrDefault(0, 0);
			System.out.println("PLAYTHROUGH measured: " + bushes.size() + " bushes in " + all + " chunks of the " + name + ", in " + with + " chunks there are some: " + chunks);
			check(all >= 30, "Only " + all + " chunks belong to the " + name);
			check(with * 4 >= all && with * 4 <= all * 3, "They are in " + with + " of " + all + " chunks");
			return bushes;
		});
	}

	/** A place from where nothing is in front of the bush, from where the most others are near it. */
	private void photographBushes(String name, List<BlockPos> bushes) {
		record View(Vec3 camera, Vec3 target, int others) {
		}

		View best = onServer(level -> {
			View view = null;

			for (BlockPos bush : bushes) {
				int others = (int) bushes.stream().filter(other -> other.closerThan(bush, 5.0)).count();
				Vec3 target = Vec3.atBottomCenterOf(bush).add(0.0, 0.5, 0.0);

				if (view != null && view.others >= others) {
					continue;
				}

				for (int angle = 0; angle < 360; angle += 30) {
					Vec3 camera = target.add(new Vec3(0.0, 1.6, 4.0).yRot((float) Math.toRadians(angle)));
					// Between the two, and around the camera.
					boolean free = level.clip(new ClipContext(camera, target.add(0.0, 0.4, 0.0), ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player())).getType() == HitResult.Type.MISS
							|| level.clip(new ClipContext(camera, target, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player())).getBlockPos().equals(bush);

					if (free && BlockPos.betweenClosedStream(AABB.ofSize(camera, 1.5, 1.5, 1.5)).allMatch(pos -> level.getBlockState(pos).isAir())) {
						view = new View(camera, target, others);
						break;
					}
				}
			}

			return view;
		});
		check(best != null, "Every bush is hidden");
		noon();
		watch(best.camera, best.target);
		photograph(name + "-near");
		double height = onServer(level -> {
			Vec3 from = best.target.add(0.0, 0.6, 0.0);
			return Math.min(level.clip(new ClipContext(from, from.add(0.0, 8.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player())).getLocation().y - from.y - 0.5, 7.0);
		});
		watch(best.target.add(0.0, height, 0.5), best.target);
		photograph(name + "-from-above");
		Vec3 back = best.camera.subtract(best.target).multiply(5.0, 0.0, 5.0);
		watch(best.target.add(back).add(0.0, 9.0, 0.0), best.target);
		photograph(name + "-from-far-away");
	}

	private void visitSavanna() {
		BlockPos savanna = find("savanna", biome -> biome.is(Biomes.SAVANNA));
		List<BlockPos> bushes = countBushes("savanna", biome -> biome.is(BiomeTags.IS_SAVANNA));
		photographBushes("coffee-bushes-in-a-savanna", bushes);
		this.place = flatGround(bushes.stream().min(Comparator.comparingDouble(savanna::distSqr)).orElse(savanna), 50, state -> state.is(Blocks.GRASS_BLOCK));
	}

	private void visitJungle() {
		find("jungle", biome -> biome.is(Biomes.JUNGLE));
		photographBushes("coffee-bushes-in-a-jungle", countBushes("jungle", biome -> biome.is(BiomeTags.IS_JUNGLE)));
	}

	/** On top of the ground in the savanna. */
	private Vec3 at(double x, double y, double z) {
		return Vec3.atBottomCenterOf(this.place.above()).add(x, y, z);
	}

	private void clear() {
		server(level -> player().closeContainer());
		context.setScreen(() -> null);
		goTo(Level.OVERWORLD, this.place.getX() + 0.5, this.place.getY() + 4.0, this.place.getZ() + 0.5);
		noon();
		server(level -> {
			level.setBlockAndUpdate(this.place.above(), Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(this.place.above().east(2), Coffee.COFFEE_BUSH.defaultBlockState());
			level.setBlockAndUpdate(this.place.above().offset(1, 0, 2), Coffee.COFFEE_BUSH.defaultBlockState());
		});
		noon();
	}

	private void pickBerries() {
		clear();
		stand(at(0.0, 0.0, -0.2), at(1.0, 0.5, 2.0));
		this.frames = 0;
		roll("coffee-picking-berries", 8);
		context.getInput().pressKey(options -> options.keyAttack);
		roll("coffee-picking-berries", 14);
		lookAt(at(2.0, 0.5, 0.0));
		roll("coffee-picking-berries", 8);
		context.getInput().pressKey(options -> options.keyAttack);
		roll("coffee-picking-berries", 8);
		context.getInput().holdKey(options -> options.keyUp);
		roll("coffee-picking-berries", 10);
		context.getInput().releaseKey(options -> options.keyUp);
		roll("coffee-picking-berries", 14);
		int berries = onServer(level -> player().getInventory().countItem(BERRIES));
		System.out.println("PLAYTHROUGH measured: two bushes gave " + berries + " berries");
		check(berries >= 2 && berries <= 6, "Two bushes gave " + berries);
	}

	// Items

	private void pointAt(int index) {
		double[] position = context.computeOnClient(client -> {
			Slot slot = client.player.containerMenu.getSlot(index);
			int left = (client.getWindow().getGuiScaledWidth() - 176) / 2;
			int top = (client.getWindow().getGuiScaledHeight() - 168) / 2;
			int scale = client.getWindow().getGuiScale();
			return new double[] {(left + slot.x + 8.5) * scale, (top + slot.y + 8.5) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTicks(3);
	}

	private void photographItems() {
		clear();
		stand(at(0.0, 0.0, 0.0), at(0.0, 1.0, 4.0));
		List<Item> items = new ArrayList<>(Coffee.BEANS.values());
		items.add(Items.SWEET_BERRIES);
		items.add(Items.COCOA_BEANS);
		items.addAll(Coffee.DRINKS.values());
		items.addAll(List.of(Coffee.COFFEE_BUSH.asItem(), Coffee.PAN.asItem(), Items.BRUSH, Items.DAYLIGHT_DETECTOR, Items.SHORT_GRASS));
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);

			for (int i = 0; i < items.size(); i++) {
				container.setItem(i < 6 ? i + 1 : i + 5, new ItemStack(items.get(i), i % 2 == 0 ? 1 : 3));
			}

			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Coffee")));
		});
		context.waitTicks(10);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		photographWithHud("coffee-items");
		pointAt(items.indexOf(Coffee.PAN.asItem()) + 5);
		photographWithHud("coffee-tooltip-of-the-pan");
		pointAt(items.indexOf(Coffee.DRINKS.get(Roast.DARK)) + 5);
		photographWithHud("coffee-tooltip-of-dark-roast");
		context.setScreen(() -> null);
		context.waitTicks(3);

		// And on the ground.
		server(level -> {
			double x = -1.6;

			for (Item item : List.of(Coffee.PAN.asItem(), BERRIES, DARK, Coffee.DRINKS.get(Roast.DARK), Coffee.COFFEE_BUSH.asItem())) {
				Vec3 pos = at(x, 0.1, 2.0);
				ItemEntity drop = new ItemEntity(level, pos.x, pos.y, pos.z, new ItemStack(item), 0.0, 0.0, 0.0);
				drop.setNeverPickUp();
				level.addFreshEntity(drop);
				x += 0.8;
			}
		});
		watch(at(0.0, 1.3, 0.2), at(0.0, 0.3, 2.0));
		photograph("coffee-items-on-the-ground");
	}

	private void hold() {
		for (Item item : List.of(Coffee.PAN.asItem(), Coffee.DRINKS.get(Roast.DARK), BERRIES, Coffee.COFFEE_BUSH.asItem())) {
			String name = "coffee-holding-" + new ItemStack(item).getItem().toString().replaceAll(".*:", "").replace('_', '-');
			clear();
			stand(at(0.0, 0.0, 0.0), at(0.0, 1.3, 4.0), new ItemStack(item, 2));
			context.waitTicks(10);
			photographWithHud(name);
			context.getInput().pressKey(options -> options.keyTogglePerspective);
			context.getInput().pressKey(options -> options.keyTogglePerspective);
			context.waitTicks(5);
			photographWithHud(name + "-from-the-front");
			context.getInput().pressKey(options -> options.keyTogglePerspective);
			context.waitTicks(5);
		}
	}

	// The pan

	private PanBlockEntity pan(ServerLevel level) {
		return (PanBlockEntity) level.getBlockEntity(this.place.above());
	}

	private List<Roast> beans() {
		return onServer(level -> {
			List<Roast> beans = new ArrayList<>();

			for (int i = 0; i < PanBlockEntity.PLACES; i++) {
				if (pan(level).get(i) != null) {
					beans.add(pan(level).get(i));
				}
			}

			return beans;
		});
	}

	/** With the keys: places it, takes the berries into the hand, and holds the button. */
	private void fillPan() {
		clear();
		stand(at(0.0, 0.0, -1.3), at(0.0, 0.0, 0.0), new ItemStack(Coffee.PAN), new ItemStack(BERRIES, 12));
		this.frames = 0;
		String clip = "coffee-filling-the-pan";
		roll(clip, 10);
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 12);
		check(onServer(level -> level.getBlockState(this.place.above()).is(Coffee.PAN)), "The pan is not there");
		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
		roll(clip, 10);
		context.getInput().holdKey(options -> options.keyUse);
		roll(clip, 48);
		context.getInput().releaseKey(options -> options.keyUse);
		roll(clip, 10);
		check(beans().size() == 9, "There are " + beans());
		check(onServer(level -> player().getInventory().countItem(BERRIES)) == 3, "It took the wrong number");
		// Full, so this asks how long it takes.
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		photographWithHud("coffee-pan-says-how-long");
		check(beans().size() == 9, "Something came out");
	}

	/** Whether nothing hides the sun when it rises or sets. */
	private static boolean seesSun(ServerLevel level, BlockPos pos) {
		for (int distance = 2; distance <= 70; distance++) {
			for (int side = -distance / 3; side <= distance / 3; side += 3) {
				if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX() + distance, pos.getZ() + side) > pos.getY() + 1.5 + distance * 0.03) {
					return false;
				}
			}
		}

		return true;
	}

	/** Nine days within nine seconds, from the first morning to the last evening. */
	private void dry() {
		clear();
		this.place = flatGround(this.place, 100, state -> state.is(Blocks.GRASS_BLOCK), CoffeePlaythroughTest::seesSun);
		clear();
		long start = onServer(level -> Math.floorDiv(level.getDefaultClockTime(), (long) DAY) + 1) * DAY;
		setClock(start);
		putPan(Roast.BERRY, Roast.BERRY, Roast.BERRY, Roast.BERRY, Roast.BERRY, Roast.BERRY, Roast.BERRY, Roast.BERRY, Roast.BERRY);
		// To the east, where the sun rises.
		watch(at(-1.5, 1.15, 0.0), at(0.5, 0.45, 0.0));
		List<Long> times = new ArrayList<>();

		for (int day = 0; day < 9; day++) {
			for (int i = 0; i < 15; i++) {
				times.add(start + day * DAY + i * 830L);
			}

			for (int i = 1; i <= 4; i++) {
				times.add(start + day * DAY + 11620 + i * 2400L);
			}
		}

		int[] next = new int[1];
		List<String> changes = new ArrayList<>();
		filmWithoutHud("coffee-drying-for-nine-days", times.size(), level -> {
			Roast before = pan(level).get(0);
			long time = times.get(next[0]++);
			level.getServer().clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), time);
			pan(level).look(level);

			if (pan(level).get(0) != before) {
				changes.add(pan(level).get(0) + " after " + "%.1f".formatted((time - start) / (double) DAY) + " days");
			}

			return false;
		});
		System.out.println("PLAYTHROUGH measured: they turned " + changes);
		check(beans().stream().allMatch(bean -> bean == Roast.DARK), "In the end there are " + beans());
		noon();
	}

	private void setClock(long time) {
		server(level -> level.getServer().clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), time));
	}

	/** Without the keys. */
	private void putPan(Roast... beans) {
		server(level -> {
			level.setBlockAndUpdate(this.place.above(), Coffee.PAN.defaultBlockState());
			var tag = pan(level).saveCustomOnly(level.registryAccess());
			int[] sun = new int[PanBlockEntity.PLACES];

			for (int i = 0; i < sun.length; i++) {
				sun[i] = i < beans.length && beans[i] != null ? beans[i].sun() : -1;
			}

			tag.putIntArray("beans", sun);
			tag.putLong("time", level.getGameTime());
			tag.putLong("clock", level.getDefaultClockTime());
			pan(level).loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
			level.sendBlockUpdated(this.place.above(), pan(level).getBlockState(), pan(level).getBlockState(), Block.UPDATE_CLIENTS);
		});
		context.waitTicks(5);
	}

	private void compareRoasts() {
		clear();

		for (Roast roast : Roast.values()) {
			putPan(roast, roast, roast, roast, roast, roast, roast, roast, roast);
			watch(at(0.0, 1.35, -0.9), at(0.0, 0.15, 0.05));
			photograph("coffee-pan-" + roast.name().toLowerCase(Locale.ROOT));
		}

		putPan(Roast.BERRY, Roast.LIGHT, Roast.MID, Roast.DARK, null, Roast.BERRY, Roast.LIGHT, Roast.MID, Roast.DARK);
		watch(at(0.0, 1.35, -0.9), at(0.0, 0.15, 0.05));
		photograph("coffee-pan-mixed");
		watch(at(0.3, 0.7, -2.2), at(0.2, 0.2, 0.0));
		photograph("coffee-pan-from-the-side");
		watch(at(-5.0, 4.0, -7.0), at(0.0, 0.0, 0.0));
		photograph("coffee-pan-from-further-away");
		putPan();
		watch(at(0.0, 1.35, -0.9), at(0.0, 0.15, 0.05));
		photograph("coffee-pan-empty");
	}

	private void takeOut() {
		clear();
		putPan(Roast.DARK, Roast.DARK, Roast.DARK, Roast.BERRY, Roast.DARK, Roast.MID, Roast.MID, Roast.DARK, Roast.MID);
		stand(at(0.0, 0.0, -1.3), at(0.0, 0.0, 0.0), new ItemStack(Items.STICK));
		context.getInput().pressKey(options -> options.keyHotbarSlots[4]);
		context.waitTicks(10);
		this.frames = 0;
		String clip = "coffee-taking-beans-out";
		roll(clip, 10);
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 20);
		check(onServer(level -> player().getInventory().countItem(DARK)) == 5, "The dark ones did not come out first");
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 20);
		check(onServer(level -> player().getInventory().countItem(Coffee.BEANS.get(Roast.MID))) == 3, "The mid ones did not come out");
		// Only the berry is left, and sneaking takes that one.
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, 12);
		context.getInput().releaseKey(options -> options.keyShift);
		check(beans().isEmpty() && onServer(level -> player().getInventory().countItem(BERRIES)) == 1, "The berry is still there");
	}

	// Coffee

	private void openTable() {
		clear();
		server(level -> level.setBlockAndUpdate(this.place.above(), Blocks.CRAFTING_TABLE.defaultBlockState()));
		stand(at(0.0, 0.0, -1.8), at(0.0, 0.6, 0.0));
		context.getInput().pressKey(options -> options.keyHotbarSlots[8]);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(8);
		check(onServer(level -> player().containerMenu instanceof CraftingMenu), "The table did not open");
		context.getInput().setCursorPos(5.0, 5.0);
	}

	private void craftOne(String picture, Item result, ItemStack... grid) {
		server(level -> {
			for (int i = 0; i < 9; i++) {
				player().containerMenu.getSlot(i + 1).set(i < grid.length ? grid[i] : ItemStack.EMPTY);
			}
		});
		context.waitTicks(5);
		photographWithHud(picture);
		ItemStack made = onServer(level -> player().containerMenu.getSlot(0).getItem().copy());
		check(made.is(result) && made.getCount() == 1, "The table offers " + made);
		server(level -> player().containerMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player()));
		context.waitTicks(3);
		check(onServer(level -> player().getInventory().countItem(result)) == 1, "It did not arrive");
		check(onServer(level -> player().containerMenu.getItems().subList(1, 10).stream().allMatch(ItemStack::isEmpty)), "Something is left in the table");
	}

	private static ItemStack water() {
		return PotionContents.createItemStack(Items.POTION, Potions.WATER);
	}

	private void craft() {
		openTable();
		ItemStack[] pan = new ItemStack[9];

		for (int i = 0; i < 9; i++) {
			pan[i] = new ItemStack(i == 4 ? Items.STRING : Items.STICK);
		}

		craftOne("coffee-crafting-the-pan", Coffee.PAN.asItem(), pan);
		craftOne("coffee-crafting-dark-roast", Coffee.DRINKS.get(Roast.DARK), water(), new ItemStack(DARK), new ItemStack(DARK));
		craftOne("coffee-crafting-mixed-beans", Coffee.DRINKS.get(Roast.LIGHT), water(), new ItemStack(DARK), new ItemStack(Coffee.BEANS.get(Roast.LIGHT)));

		// The recipe book, with what is needed in the pockets.
		server(level -> {
			player().getInventory().clearContent();
			player().getInventory().add(water());
			player().getInventory().add(new ItemStack(DARK, 4));
			player().getInventory().add(new ItemStack(Coffee.BEANS.get(Roast.LIGHT), 4));
		});
		double[] button = context.computeOnClient(client -> {
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - 176) / 2 + 15) * scale, (client.getWindow().getGuiScaledHeight() / 2 - 40) * scale};
		});
		context.getInput().setCursorPos(button[0], button[1]);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(10);
		photographWithHud("coffee-in-the-recipe-book");
		context.getInput().setCursorPos(button[0], button[1]);
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	private void drink() {
		clear();
		stand(at(0.0, 0.0, -1.0), at(0.4, 1.3, 4.0), new ItemStack(Coffee.DRINKS.get(Roast.DARK), 2));
		this.frames = 0;
		String clip = "coffee-drinking";
		roll(clip, 6);
		context.getInput().holdKey(options -> options.keyUse);
		roll(clip, 34);
		context.getInput().releaseKey(options -> options.keyUse);
		roll(clip, 14);
		photographWithHud("coffee-rush-in-the-corner");
		check(onServer(level -> player().hasEffect(Coffee.COFFEE_RUSH) && player().getInventory().countItem(Items.GLASS_BOTTLE) == 1), "They did not drink it");
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(10);
		photographWithHud("coffee-rush-in-the-inventory");
		context.setScreen(() -> null);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUse);
		film("coffee-drinking-from-the-front", 24, 1);
		context.getInput().releaseKey(options -> options.keyUse);
		context.getInput().pressKey(options -> options.keyTogglePerspective);
	}

	/** A long strip of grass in the sky, with bushes beside it. */
	private void buildRoad() {
		goTo(Level.OVERWORLD, this.place.getX() + 0.5, ROAD + 2.0, this.place.getZ() + 0.5);
		server(level -> {
			for (int z = -5; z < 320; z++) {
				for (int x = -5; x <= 5; x++) {
					level.setBlock(road(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
				}

				if (Math.floorMod(z, 7) == 0) {
					level.setBlock(road(3, 0, z), Coffee.COFFEE_BUSH.defaultBlockState(), Block.UPDATE_CLIENTS);
					level.setBlock(road(-3, 0, z), Coffee.COFFEE_BUSH.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		});
		context.waitTicks(20);
	}

	private BlockPos road(int x, int y, int z) {
		return new BlockPos(this.place.getX() + x, ROAD + y, this.place.getZ() + z);
	}

	private record Run(double blocks, int food, boolean sprinted) {
	}

	/** Runs this far with the keys. Films it in time lapse if the clip has a name. */
	private Run sprint(String clip, int blocks, int food, boolean coffee) {
		noon();
		Vec3 start = Vec3.atBottomCenterOf(road(0, 0, 0));
		stand(start, start.add(0.0, 1.3, 10.0));
		server(level -> {
			player().getFoodData().setFoodLevel(food);
			player().getFoodData().setSaturation(0.0F);

			if (coffee) {
				new ItemStack(Coffee.DRINKS.get(Roast.DARK)).finishUsingItem(level, player());
			}
		});
		context.waitTicks(5);
		world.getConnection().waitForChunksRender();
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.waitTicks(5);
		boolean sprinted = onServer(level -> player().isSprinting());

		for (int tick = 0; tick < 1600 && onServer(level -> player().getZ() - start.z) < blocks; tick++) {
			if (clip != null && tick % 8 == 0) {
				filmOne(clip, tick / 8);
			}

			context.waitTick();
		}

		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(10);

		if (clip != null) {
			photographWithHud(clip + "-afterwards");
		}

		return onServer(level -> new Run(player().getZ() - start.z, player().getFoodData().getFoodLevel(), sprinted));
	}

	private void run() {
		buildRoad();
		Run with = sprint("coffee-running-with-coffee", 300, 20, true);
		Run without = sprint("coffee-running-without", 300, 20, false);
		System.out.println("PLAYTHROUGH measured: with coffee " + with + ", without " + without);
		check(with.food == 20 && with.sprinted && with.blocks >= 300.0, "With coffee: " + with);
		check(without.food < 15 && without.sprinted && without.blocks >= 300.0, "Without coffee: " + without);
		Run hungry = sprint(null, 20, 3, false);
		Run hungryWith = sprint(null, 20, 3, true);
		System.out.println("PLAYTHROUGH measured: hungry with coffee " + hungryWith + ", hungry without " + hungry);
		check(!hungry.sprinted, "Hungry people can sprint without coffee");
		check(hungryWith.sprinted && hungryWith.food == 3, "Hungry people can't sprint with coffee");
	}

	// Gold

	/** Looks at the next block like someone who moves the mouse. */
	private void turnTo(Vec3 from, Vec3 to, String clip) {
		for (int i = 1; i <= 5; i++) {
			lookAt(from.lerp(to, i / 5.0));
			roll(clip, 1);
		}
	}

	private void panInMesa() {
		BlockPos mesa = find("mesa", biome -> biome.is(BiomeTags.IS_BADLANDS));
		this.place = flatGround(mesa, 100, state -> state.is(Blocks.RED_SAND));
		noon();
		stand(at(0.0, 0.0, -1.2), at(0.0, 0.0, 0.8), new ItemStack(Coffee.PAN));
		String clip = "coffee-panning-in-a-mesa";
		Vec3 last = at(0.0, 0.0, 0.8);
		this.frames = 0;
		roll(clip, 6);
		context.getInput().holdKey(options -> options.keyUse);
		int blocks = 0;

		// The film shows the last two blocks, so that there is gold at its end.
		while (blocks < 60 && onServer(this::nuggets) == 0) {
			if (blocks > 0 && blocks % 2 == 0) {
				this.frames = 0;
			}

			if (blocks % 12 == 0) {
				server(level -> BlockPos.betweenClosed(this.place.offset(-2, 0, 0), this.place.offset(2, 0, 2)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.RED_SAND.defaultBlockState())));
			}

			BlockPos block = this.place.offset(List.of(0, 1, -1, 2).get(blocks % 4), 0, blocks / 4 % 3);
			Vec3 next = Vec3.atBottomCenterOf(block).add(0.0, 0.95, 0.0);
			turnTo(last, next, clip);
			last = next;

			for (int i = 0; i < 60 && onServer(level -> level.getBlockState(block).is(Blocks.RED_SAND)); i++) {
				roll(clip, 1);
			}

			check(onServer(level -> level.getBlockState(block).isAir()), "The block is still there");
			roll(clip, 2);
			blocks++;
		}

		// A bit longer, so that it can be seen, and at least as long as what was filmed before.
		roll(clip, Math.max(40, 110 - this.frames));
		context.getInput().releaseKey(options -> options.keyUse);
		System.out.println("PLAYTHROUGH measured: " + onServer(this::nuggets) + " nuggets in " + blocks + " blocks of the mesa");
		check(onServer(this::nuggets) > 0, "There is no gold here");
		photographWithHud("coffee-after-panning");

		this.place = flatGround(mesa.offset(20, 0, 20), 100, state -> state.is(Blocks.RED_SAND));
		stand(at(0.0, 0.0, -1.2), at(0.0, -0.2, 0.7), new ItemStack(Coffee.PAN));
		context.getInput().holdKey(options -> options.keyUse);
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		film("coffee-panning-from-behind", 20, 1);
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		film("coffee-panning-from-the-front", 36, 1);
		context.getInput().releaseKey(options -> options.keyUse);
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		context.waitTicks(3);
		check(onServer(level -> player().getInventory().countItem(Coffee.PAN.asItem())) == 1, "The pan is gone");

		// Sneaking places it.
		this.place = flatGround(mesa.offset(-20, 0, 20), 90, state -> state.is(Blocks.RED_SAND));
		stand(at(0.0, 0.0, -1.3), at(0.0, 0.0, 0.0), new ItemStack(Coffee.PAN));
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		context.getInput().releaseKey(options -> options.keyShift);
		check(onServer(level -> level.getBlockState(this.place.above()).is(Coffee.PAN)), "Sneaking does not place it");
		context.waitTicks(5);
		photographWithHud("coffee-pan-placed-in-a-mesa");
	}

	private int nuggets(ServerLevel level) {
		return player().getInventory().countItem(Items.GOLD_NUGGET) + level.getEntitiesOfClass(ItemEntity.class, player().getBoundingBox().inflate(8.0)).stream()
				.map(ItemEntity::getItem).filter(stack -> stack.is(Items.GOLD_NUGGET)).mapToInt(ItemStack::getCount).sum();
	}

	private void panInDesert() {
		BlockPos desert = find("desert", biome -> biome.is(Biomes.DESERT));
		this.place = flatGround(desert, 90, state -> state.is(Blocks.SAND));
		noon();
		stand(at(0.0, 0.0, -1.2), at(0.0, -0.3, 0.7), new ItemStack(Coffee.PAN));
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(30);
		photographWithHud("coffee-panning-in-a-desert");
		context.waitTicks(20);
		context.getInput().releaseKey(options -> options.keyUse);
		long gone = onServer(level -> BlockPos.betweenClosedStream(this.place.offset(-1, -1, -1), this.place.offset(1, 0, 3)).filter(pos -> level.getBlockState(pos).isAir()).count());
		System.out.println("PLAYTHROUGH measured: " + gone + " blocks gone from the desert");
		check(gone == 1, gone + " blocks are gone after two seconds");
	}
}
