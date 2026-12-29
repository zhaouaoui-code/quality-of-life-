package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.metallurgy.Metallurgy;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushling;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.mushroom.SporeBall;
import qualityoflife.sapling.GrowingPlant;
import qualityoflife.sapling.Saplinger;
import qualityoflife.sapling.SaplingerSpawner;
import qualityoflife.sapling.SaplingerType;
import qualityoflife.sapling.Saplingers;
import qualityoflife.villager.VillagerBucketItem;

/** Plays every feature the way a player would, with real keys in a real client, and photographs it. */
public class PlaythroughTest implements FabricClientGameTest {
	private static final int FLOOR = 100;
	private static final List<List<Item>> SETS = List.of(
			List.of(Items.COPPER_HELMET, Items.COPPER_CHESTPLATE, Items.COPPER_LEGGINGS, Items.COPPER_BOOTS),
			List.of(Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS),
			List.of(Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS),
			List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS),
			List.of(Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS),
			List.of(Items.TURTLE_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS));
	private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

	private final List<String> failures = new ArrayList<>();
	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	private interface Step {
		void run() throws Exception;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			this.world = singleplayer;
			singleplayer.getConnection().waitForChunksRender();
			context.getInput().resizeWindow(1280, 720);
			context.waitTicks(5);

			if (isPart("armor")) {
				armorSteps();
			}

			if (isPart("creatures")) {
				creatureSteps();
			}

			if (isPart("balls")) {
				ballSteps();
			}

			if (isPart("saplingers")) {
				saplingerSteps();
			}
		}

		if (!this.failures.isEmpty()) {
			throw new AssertionError("Playthrough problems:\n" + String.join("\n", this.failures));
		}
	}

	/** The build runs the parts side by side, each in its own game. */
	private static boolean isPart(String name) {
		String part = System.getenv("PLAYTHROUGH_PART");
		return part == null || part.equals(name);
	}

	private void armorSteps() {
		for (String name : List.of("swift", "fireproof", "aether", "leaping", "sea")) {
			step(name + " armor picture", () -> photographArmor(name));
		}

		step("menus", this::photographMenus);
		step("liquid aether picture", this::photographLiquidAether);
		step("swift walking", this::swiftWalking);
		step("leaping jump", this::leapingJump);
		step("fireproof in lava", this::fireproofLava);
		step("aether hearts", this::aetherHearts);
		step("sea armor", this::seaArmor);
		step("sprinting on the seabed", this::sprintOnSeabed);
		step("sprinting off a ledge", this::sprintOffLedge);
		step("sprinting ashore", this::sprintAshore);
		step("swimming through a low gap", this::swimThroughGap);
		step("sprinting underwater without sea armor", this::swimWithoutSeaArmor);
	}

	private void creatureSteps() {
		step("mushlings picture", this::photographMushlings);
		step("mushling close-ups", this::photographCloseUps);
		step("caps", this::photographCaps);
		step("hoglin", this::hoglinKeepsAway);
		step("breaking mushrooms by hand", this::breakMushrooms);
		step("mushling flees", this::mushlingFlees);
		step("mushling follows beetroot", this::mushlingFollowsBeetroot);
		step("mushlings breed", this::mushlingsBreed);
		step("villager bucket", this::carryVillager);
	}

	private void ballSteps() {
		step("balls in flight", this::photographFlight);
		step("warped ball", this::throwWarped);
		step("crimson ball", this::throwCrimson);

		for (Block ground : List.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE, Blocks.COBBLESTONE, Blocks.SAND, Blocks.GRAVEL, Blocks.NETHERRACK, Blocks.END_STONE, Blocks.FARMLAND)) {
			step("red ball on " + ground, () -> throwRed(ground, false));
		}

		for (Block floor : List.of(Blocks.OAK_PLANKS, Blocks.STONE_BRICKS, Blocks.OBSIDIAN, Blocks.DIAMOND_BLOCK)) {
			step("red ball leaves " + floor, () -> throwRedOnBuiltFloor(floor));
		}

		step("red ball in the dark", () -> throwRed(Blocks.DEEPSLATE, true));
		step("brown ball", this::throwBrown);
		step("red ball at your own feet", this::throwRedAtFeet);
	}

	private void saplingerSteps() {
		step("saplingers picture", this::photographSaplingers);

		for (SaplingerType type : SaplingerType.values()) {
			step(type.id() + " saplinger plants", () -> feedSaplinger(type));
			step(type.id() + " saplinger on the wrong ground", () -> feedOnWrongGround(type));
		}

		step("tree growing", this::photographGrowth);
		step("growing around a player", this::growAroundPlayer);
		step("saplinger rests", this::saplingerRests);
		step("leaving while a tree grows", this::leaveWhileGrowing);
		step("trees leave buildings alone", this::growNextToBuilding);
		step("saplingers spawn in forests", this::spawnInForests);
		step("saplingers spawn in the nether", () -> spawnInDimension(Level.NETHER, List.of(SaplingerType.CRIMSON, SaplingerType.WARPED)));
		step("saplingers spawn in the end", () -> spawnInDimension(Level.END, List.of(SaplingerType.CHORUS)));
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

	// Pictures

	private void photographArmor(String alloy) {
		arena(Blocks.SMOOTH_STONE);
		server(level -> {
			for (int i = 0; i < SETS.size(); i++) {
				ArmorStand stand = spawn(level, EntityTypes.ARMOR_STAND, new Vec3(-5.0 + i * 2.0, FLOOR, 5.0), 180.0F);
				stand.setShowArms(true);

				for (int piece = 0; piece < 4; piece++) {
					stand.setItemSlot(SLOTS.get(piece), alloyed(level, SETS.get(i).get(piece), alloy));
				}
			}
		});
		placePlayer(0.0, 0.2, 0.0F, 8.0F);
		photograph("armor-" + alloy);
	}

	private static ItemStack alloyed(ServerLevel level, Item piece, String alloy) {
		for (Item material : BuiltInRegistries.ITEM) {
			String id = BuiltInRegistries.ITEM.getKey(material).toString();
			boolean matches = switch (alloy) {
				case "swift" -> id.startsWith("quality_of_life:speed_");
				case "fireproof" -> id.equals("quality_of_life:fireproof_netherite_ingot");
				case "aether" -> id.startsWith("quality_of_life:aether_");
				case "leaping" -> id.equals("quality_of_life:leaping_emerald");
				default -> id.equals("quality_of_life:sea_stone");
			};

			if (matches) {
				CraftingInput input = CraftingInput.of(2, 1, List.of(new ItemStack(piece), new ItemStack(material)));
				ItemStack result = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level)
						.map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);

				if (!result.isEmpty()) {
					return result;
				}
			}
		}

		throw new AssertionError("Nothing makes " + alloy + " " + piece);
	}

	private void photographMenus() {
		arena(Blocks.GRASS_BLOCK);
		List<ItemStack> armor = world.getServer().computeOnServer(server -> {
			List<ItemStack> all = new ArrayList<>();

			for (String alloy : List.of("swift", "fireproof", "aether", "leaping", "sea")) {
				for (int set = 0; set < SETS.size(); set++) {
					for (int piece = 0; piece < (set == 5 ? 1 : 4); piece++) {
						all.add(alloyed(level(), SETS.get(set).get(piece), alloy));
					}
				}
			}

			return all;
		});
		List<ItemStack> items = new ArrayList<>();
		BuiltInRegistries.ITEM.forEach(item -> {
			if (BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("quality_of_life")) {
				items.add(new ItemStack(item));
			}
		});
		openChest("menu-items", "Everything new", items);
		openChest("menu-armor-1", "Swift, fireproof, aether", armor.subList(0, 54));
		openChest("menu-armor-2", "Aether, leaping, sea", armor.subList(54, armor.size()));
	}

	private void photographLiquidAether() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.0, 0.0, 0.0F, 5.0F);
		hold(new ItemStack(Metallurgy.LIQUID_AETHER));
		context.waitTicks(20);
		photographWithHud("liquid-aether");
	}

	private void openChest(String picture, String title, List<ItemStack> stacks) {
		server(level -> {
			SimpleContainer container = new SimpleContainer(54);

			for (int i = 0; i < Math.min(54, stacks.size()); i++) {
				container.setItem(i, stacks.get(i).copy());
			}

			player().openMenu(new SimpleMenuProvider((id, inventory, user) -> ChestMenu.sixRows(id, inventory, container), Component.literal(title)));
		});
		context.waitTicks(10);
		context.takeScreenshot(TestScreenshotOptions.of(picture).disableCounterPrefix());
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	private void photographMushlings() {
		arena(Blocks.GRASS_BLOCK);
		server(level -> {
			MushroomType[] types = MushroomType.values();

			for (int i = 0; i < types.length; i++) {
				Mushling adult = spawn(level, Mushrooms.MUSHLINGS.get(types[i]), new Vec3(-2.25 + i * 1.5, FLOOR, 3.2), 180.0F);
				adult.setNoAi(true);
				Mushling baby = spawn(level, Mushrooms.MUSHLINGS.get(types[i]), new Vec3(-1.6 + i * 1.4, FLOOR, 2.3), 180.0F);
				baby.setBaby(true);
				baby.setNoAi(true);
			}
		});
		placePlayer(0.0, 0.0, 0.0F, 25.0F);
		photograph("mushlings");
	}

	private void photographCloseUps() {
		for (MushroomType type : MushroomType.values()) {
			arena(Blocks.GRASS_BLOCK);
			server(level -> spawn(level, Mushrooms.MUSHLINGS.get(type), new Vec3(0.0, FLOOR, 1.5), 150.0F).setNoAi(true));
			placePlayer(0.0, 0.0, 0.0F, 37.0F);
			photograph("mushling-" + type.id());
		}
	}

	private void photographCaps() {
		arena(Blocks.GRASS_BLOCK);
		server(level -> {
			for (int i = 0; i < 4; i++) {
				Mob zombie = spawn(level, EntityTypes.HUSK, new Vec3(-2.25 + i * 1.5, FLOOR, 4.0), 180.0F);
				zombie.setNoAi(true);
				zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Mushrooms.CAPS.get(MushroomType.values()[i])));
			}
		});
		placePlayer(0.0, 0.0, 0.0F, 8.0F);
		photograph("caps");

		// Put one on the way a player would: right click with it in hand, then look at yourself.
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.0, 0.0, 0.0F, 8.0F);
		hold(new ItemStack(Mushrooms.CAPS.get(MushroomType.RED)));
		use();
		check(onServer(level -> player().getItemBySlot(EquipmentSlot.HEAD).is(Mushrooms.CAPS.get(MushroomType.RED))), "Right click did not put the cap on");
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		context.getInput().pressKey(options -> options.keyTogglePerspective);
		photograph("cap-worn");
		context.getInput().pressKey(options -> options.keyTogglePerspective);
	}

	private void photographFlight() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.0, 0.0, 0.0F, 5.0F);
		server(level -> {
			for (int i = 0; i < 4; i++) {
				ItemStack stack = new ItemStack(Mushrooms.SPORE_BALLS.get(MushroomType.values()[i]));
				SporeBall ball = new SporeBall(level, player(), stack);
				ball.setPos(-1.05 + i * 0.7, FLOOR + 1.5, 2.0);
				ball.setNoGravity(true);
				level.addFreshEntity(ball);
			}
		});
		context.waitTicks(4);
		photograph("balls-in-flight");
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.0, -10.0, 0.0F, -12.0F);
		hold(new ItemStack(Mushrooms.SPORE_BALLS.get(MushroomType.RED), 3));
		context.getInput().pressKey(options -> options.keyUse);
		waitUntil(level -> all(level, SporeBall.class).size() == 1, 5, "No ball was thrown");
		context.waitFor(client -> client.level.getEntitiesOfClass(SporeBall.class, new AABB(client.player.blockPosition()).inflate(40)).size() == 1);
		context.waitTicks(2);
		photographWithHud("ball-thrown");
		context.waitTicks(2);
		photographWithHud("ball-thrown-further");

		for (MushroomType type : MushroomType.values()) {
			arena(Blocks.SMOOTH_STONE);
			placePlayer(0.0, 0.0, 0.0F, 25.0F);
			context.waitTicks(60);
			hold(new ItemStack(Mushrooms.SPORE_BALLS.get(type)));
			context.getInput().pressKey(options -> options.keyUse);
			waitUntil(level -> player().getMainHandItem().isEmpty() && all(level, SporeBall.class).isEmpty(), 40, "The ball never landed");
			context.waitTicks(3);
			check(onServer(level -> player().getMainHandItem().isEmpty()), "The " + type + " ball was not used up");
			context.takeScreenshot(TestScreenshotOptions.of("impact-" + type.id()).disableCounterPrefix());
		}
	}

	// Mushlings

	private void hoglinKeepsAway() {
		arena(Blocks.NETHERRACK);
		placePlayer(0.0, 0.0, 0.0F, 5.0F);
		hold(ItemStack.EMPTY);
		server(level -> {
			player().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.WARPED_FUNGUS));
			player().setHealth(player().getMaxHealth());
			Hoglin hoglin = spawn(level, EntityTypes.HOGLIN, new Vec3(0.0, FLOOR, 5.0), 180.0F);
			hoglin.setImmuneToZombification(true);
		});
		context.waitTicks(100);
		photographWithHud("hoglin");
		server(level -> {
			check(player().getHealth() == player().getMaxHealth(), "The hoglin attacked");
			float distance = all(level, Hoglin.class).getFirst().distanceTo(player());
			check(distance > 6.0F, "The hoglin is only " + distance + " blocks away");
		});
	}

	private void breakMushrooms() {
		arena(Blocks.MYCELIUM);
		placePlayer(0.5, 0.0, 0.0F, 40.0F);
		hold(ItemStack.EMPTY);
		int broken = 0;

		while (broken < 120 && onServer(level -> all(level, Mushling.class).isEmpty())) {
			server(level -> level.setBlockAndUpdate(new BlockPos(0, FLOOR, 1), Blocks.RED_MUSHROOM.defaultBlockState()));
			context.waitTicks(3);
			context.getInput().lookAt(new BlockPos(0, FLOOR, 1));
			context.getInput().pressKey(options -> options.keyAttack);
			context.waitTicks(4);
			check(onServer(level -> level.getBlockState(new BlockPos(0, FLOOR, 1)).isAir()), "The mushroom did not break");
			broken++;
		}

		int total = broken;
		System.out.println("PLAYTHROUGH note: mushling after " + total + " mushrooms");
		check(onServer(level -> !all(level, Mushling.class).isEmpty()), "No mushling from " + total + " mushrooms");
	}

	private void mushlingFlees() {
		for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
			arena(Blocks.GRASS_BLOCK);
			placePlayer(0.0, 0.0, 0.0F, 10.0F);
			server(level -> {
				player().setGameMode(mode);
				spawn(level, Mushrooms.MUSHLINGS.get(MushroomType.RED), new Vec3(0.0, FLOOR, 4.0), 0.0F);
			});
			context.waitTicks(80);
			double distance = onServer(level -> (double) mushling(level).distanceTo(player()));
			check(distance > 7.0, mode + ": mushling is only " + distance + " blocks away");
		}
	}

	private void mushlingFollowsBeetroot() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.0, 0.0, 0.0F, 10.0F);
		hold(new ItemStack(Items.BEETROOT, 4));
		server(level -> spawn(level, Mushrooms.MUSHLINGS.get(MushroomType.BROWN), new Vec3(0.0, FLOOR, 7.0), 0.0F));
		context.waitTicks(120);
		double distance = onServer(level -> (double) mushling(level).distanceTo(player()));
		check(distance < 4.0, "Mushling stayed " + distance + " blocks away");
	}

	private void mushlingsBreed() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.0, 0.0, 0.0F, 30.0F);
		hold(new ItemStack(Items.BEETROOT, 8));

		for (int i = 0; i < 2; i++) {
			// Feed each with a real right click while it stands still in front of the player.
			Entity fed = onServer(level -> {
				Mushling mushling = spawn(level, Mushrooms.MUSHLINGS.get(MushroomType.CRIMSON), new Vec3(0.0, FLOOR, 1.8), 180.0F);
				mushling.setNoAi(true);
				return mushling;
			});
			context.waitTicks(5);
			use();
			check(onServer(level -> ((Mushling) fed).isInLove()), "Right click with beetroot did nothing");
			int side = i * 2 - 1;
			server(level -> fed.snapTo(side * 1.5, FLOOR, 3.0, 180.0F, 0.0F));
		}

		server(level -> all(level, Mushling.class).forEach(mushling -> mushling.setNoAi(false)));
		waitUntil(level -> all(level, Mushling.class).stream().anyMatch(Mushling::isBaby), 300, "No baby was born");
		photograph("mushlings-breeding");
	}

	// Spore balls

	private void throwWarped() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.0, 0.0, 0.0F, 22.0F);
		hold(new ItemStack(Mushrooms.SPORE_BALLS.get(MushroomType.WARPED)));
		server(level -> {
			for (int i = -1; i <= 1; i++) {
				spawn(level, EntityTypes.PIG, new Vec3(i * 1.5, FLOOR, 4.0), 180.0F).setNoAi(true);
			}
		});
		Vec3 start = onServer(level -> player().position());
		photograph("warped-ball-before");
		use();
		context.waitTicks(12);
		photograph("warped-ball-after");
		server(level -> {
			for (Mob pig : all(level, net.minecraft.world.entity.animal.pig.Pig.class)) {
				check(pig.distanceTo(player()) > 9.0F, "Pig is only " + pig.distanceTo(player()) + " blocks away");
			}

			check(player().position().distanceTo(start) < 0.1, "The thrower was moved");
		});
	}

	private void throwCrimson() {
		arena(Blocks.SMOOTH_STONE);
		placePlayer(0.0, -9.0, 0.0F, 14.0F);
		hold(new ItemStack(Mushrooms.SPORE_BALLS.get(MushroomType.CRIMSON)));
		use();
		waitUntil(level -> count(level, state -> state.is(Blocks.FIRE)) > 0, 60, "No fire");
		int fires = onServer(level -> count(level, state -> state.is(Blocks.FIRE)));
		check(fires >= 70 && fires <= 81, fires + " fires, a 5 block circle has 81");
		overview("crimson-ball");
	}

	private void throwRed(Block ground, boolean dark) {
		arena(ground);

		if (dark) {
			command("fill -14 " + (FLOOR + 9) + " -14 14 " + (FLOOR + 9) + " 14 stone");
			command("fill -14 " + FLOOR + " -14 14 " + (FLOOR + 9) + " -14 stone");
			command("fill -14 " + FLOOR + " 14 14 " + (FLOOR + 9) + " 14 stone");
			command("fill -14 " + FLOOR + " -14 -14 " + (FLOOR + 9) + " 14 stone");
			command("fill 14 " + FLOOR + " -14 14 " + (FLOOR + 9) + " 14 stone");
			context.waitTicks(20);
		}

		placePlayer(0.0, -9.0, 0.0F, 14.0F);
		hold(new ItemStack(Mushrooms.SPORE_BALLS.get(MushroomType.RED)));
		use();
		context.waitTicks(40);
		int plants = onServer(level -> count(level, state -> state.getBlock() instanceof net.minecraft.world.level.block.VegetationBlock));
		int logs = onServer(level -> count(level, state -> state.is(BlockTags.LOGS)));
		overview("red-ball-" + BuiltInRegistries.BLOCK.getKey(ground).getPath());
		int unwanted = onServer(level -> count(level, state -> BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().matches("(cherry|poplar|pale_oak).*")));
		check(unwanted == 0, "Grew a cherry, poplar or pale oak on " + ground);
		check(plants >= 8, "Only " + plants + " plants on " + ground);
		check(logs >= 3, "No tree on " + ground);
	}

	private void throwRedOnBuiltFloor(Block floor) {
		arena(floor);
		placePlayer(0.0, -9.0, 0.0F, 14.0F);
		hold(new ItemStack(Mushrooms.SPORE_BALLS.get(MushroomType.RED)));
		use();
		waitUntil(level -> player().getMainHandItem().isEmpty() && all(level, SporeBall.class).isEmpty(), 60, "The ball never landed");
		context.waitTicks(5);
		server(level -> {
			int grown = count(level, state -> !state.isAir());
			check(grown == 0, grown + " blocks grew on " + floor);

			for (BlockPos pos : BlockPos.betweenClosed(-14, FLOOR - 1, -14, 14, FLOOR - 1, 14)) {
				check(level.getBlockState(pos).is(floor), "The floor changed to " + level.getBlockState(pos));
			}
		});
	}

	private void throwBrown() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.0, 0.0, 0.0F, 25.0F);
		hold(new ItemStack(Mushrooms.SPORE_BALLS.get(MushroomType.BROWN)));
		use();
		waitUntil(level -> count(level, state -> state.is(Mushrooms.SLOWING_ROOTS)) == 13, 40, "Roots did not grow");
		context.waitTicks(30);
		photograph("brown-ball");
		closeOverview("roots-on-ground");
		server(level -> player().setGameMode(GameType.SURVIVAL));
		double open = walkDistance(-12.0, 40);
		double rooted = walkDistance(onServer(level -> {
			for (BlockPos pos : BlockPos.betweenClosed(-1, FLOOR, -13, 1, FLOOR, 13)) {
				level.setBlockAndUpdate(pos, Mushrooms.SLOWING_ROOTS.defaultBlockState());
			}

			return -12.0;
		}), 40);
		check(rooted < open * 0.6, "Walked " + rooted + " through roots and " + open + " without");
	}

	// Villagers

	private void carryVillager() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.0, 0.0, 0.0F, 15.0F);
		hold(new ItemStack(Items.BUCKET));
		String before = onServer(level -> {
			Villager villager = spawn(level, EntityTypes.VILLAGER, new Vec3(0.0, FLOOR, 2.0), 180.0F);
			villager.setVillagerData(villager.getVillagerData().withProfession(
					BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.CLERIC)).withLevel(2));
			villager.setVillagerXp(20);
			villager.setNoAi(true);
			return describe(villager);
		});
		photograph("villager-before");
		use();
		context.waitTicks(5);
		String name = context.computeOnClient(client -> client.player.getMainHandItem().getHoverName().getString());
		check(name.equals("Cleric Villager Bucket"), "Holding " + name);
		check(onServer(level -> all(level, Villager.class).isEmpty()), "The villager is still there");
		photographWithHud("villager-in-bucket");
		context.getInput().lookAt(0.0F, 40.0F);
		context.waitTicks(3);
		use();
		context.waitTicks(5);
		check(onServer(level -> all(level, Villager.class).size() == 1), "The villager did not come out");
		String after = onServer(level -> describe(all(level, Villager.class).getFirst()));
		check(before.equals(after), "Villager changed from " + before + " to " + after);
		check(onServer(level -> player().getMainHandItem().is(Items.BUCKET)), "The bucket should be empty again");
		context.getInput().lookAt(0.0F, 15.0F);
		photograph("villager-after");
	}

	private static String describe(Villager villager) {
		StringBuilder text = new StringBuilder(villager.getUUID() + " " + villager.getVillagerData().profession().getRegisteredName()
				+ " " + villager.getVillagerData().level() + " " + villager.getVillagerXp());
		villager.getOffers().forEach(offer -> text.append("; ").append(offer.getCostA()).append(" for ").append(offer.getResult()));
		return text.toString();
	}

	private void throwRedAtFeet() {
		for (int i = 0; i < 8; i++) {
			arena(Blocks.GRASS_BLOCK);
			placePlayer(0.5, 0.5, 0.0F, 90.0F);
			hold(new ItemStack(Mushrooms.SPORE_BALLS.get(MushroomType.RED)));
			use();
			checkNobodySuffocates(25);
		}
	}

	// Saplingers

	private static Item treat(SaplingerType type) {
		return switch (type) {
			case CRIMSON -> Items.CRIMSON_FUNGUS;
			case WARPED -> Items.WARPED_FUNGUS;
			case CHORUS -> Items.CHORUS_FRUIT;
			default -> Items.APPLE;
		};
	}

	private static Block ground(SaplingerType type) {
		return switch (type) {
			case CRIMSON -> Blocks.CRIMSON_NYLIUM;
			case WARPED -> Blocks.WARPED_NYLIUM;
			case CHORUS -> Blocks.END_STONE;
			case SPRUCE -> Blocks.PODZOL;
			case OAK -> Blocks.DIRT;
			default -> Blocks.GRASS_BLOCK;
		};
	}

	private static Block wrongGround(SaplingerType type) {
		return switch (type) {
			case CRIMSON -> Blocks.WARPED_NYLIUM;
			case WARPED -> Blocks.NETHERRACK;
			case CHORUS -> Blocks.GRASS_BLOCK;
			case OAK -> Blocks.STONE;
			case BIRCH -> Blocks.SAND;
			default -> Blocks.OAK_PLANKS;
		};
	}

	private static boolean isTrunk(BlockState state) {
		return state.is(BlockTags.LOGS) || state.is(Blocks.CHORUS_PLANT) || state.is(Blocks.CHORUS_FLOWER);
	}

	private void photographSaplingers() {
		arena(Blocks.GRASS_BLOCK);
		server(level -> {
			SaplingerType[] types = SaplingerType.values();

			for (int i = 0; i < types.length; i++) {
				spawn(level, Saplingers.TYPES.get(types[i]), new Vec3(2.4 - i % 4 * 1.6, FLOOR, 5.0 - i / 4 * 2.2), 180.0F).setNoAi(true);
			}
		});
		placePlayer(0.0, 0.0, 0.0F, 18.0F);
		photograph("saplingers");

		for (SaplingerType type : SaplingerType.values()) {
			clearEntities();
			server(level -> spawn(level, Saplingers.TYPES.get(type), new Vec3(0.0, FLOOR, 1.9), 205.0F).setNoAi(true));
			placePlayer(0.0, 0.0, 0.0F, 30.0F);
			photograph("saplinger-" + type.id());
		}
	}

	/** Puts a saplinger in front of the player, with three treats in hand. */
	private void meetSaplinger(SaplingerType type, Block ground) {
		arena(ground);
		command("fill -15 " + (FLOOR + 30) + " -15 15 " + (FLOOR + 46) + " 15 air");
		hold(new ItemStack(treat(type), 3));
		placeSaplinger(type);
	}

	private void placeSaplinger(SaplingerType type) {
		clearEntities();
		server(level -> spawn(level, Saplingers.TYPES.get(type), new Vec3(0.5, FLOOR, 0.5), 180.0F).setNoAi(true));
		placePlayer(0.5, -1.4, 0.0F, 28.0F);
		context.waitTicks(3);
	}

	private int treatsLeft() {
		return onServer(level -> player().getMainHandItem().getCount());
	}

	private void checkNobodySuffocates(int ticks) {
		for (int i = 0; i < ticks; i++) {
			context.waitTick();
			int tick = i;
			server(level -> {
				check(!player().isInWall() && player().getHealth() == player().getMaxHealth(), "The player suffocates after " + tick + " ticks");

				for (Saplinger saplinger : all(level, Saplinger.class)) {
					check(!saplinger.isInWall() && saplinger.getHealth() == saplinger.getMaxHealth(), "The saplinger suffocates after " + tick + " ticks");
				}
			});
		}
	}

	private int trunkTop() {
		return onServer(level -> {
			int top = 0;

			for (BlockPos pos : BlockPos.betweenClosed(-14, FLOOR, -14, 14, FLOOR + 45, 14)) {
				if (isTrunk(level.getBlockState(pos))) {
					top = Math.max(top, pos.getY() - FLOOR + 1);
				}
			}

			return top;
		});
	}

	private void feedSaplinger(SaplingerType type) {
		meetSaplinger(type, ground(type));
		use();
		check(treatsLeft() == 2, "It did not take the treat");
		check(onServer(level -> all(level, Saplinger.class).getFirst().isResting()), "It should rest after planting");
		checkNobodySuffocates(100);
		int top = trunkTop();
		int needed = switch (type) {
			case OAK, BIRCH -> 10;
			case SPRUCE, JUNGLE -> 18;
			case DARK_OAK -> 8;
			default -> 6;
		};
		System.out.println("PLAYTHROUGH measured: " + type.id() + " grew " + top + " blocks high");
		server(level -> {
			System.out.println("PLAYTHROUGH note: " + type + " " + GrowingPlant.describe());
			all(level, net.minecraft.world.entity.LivingEntity.class).forEach(entity -> System.out.println("PLAYTHROUGH note: " + type + " " + entity.getType() + " " + entity.getBoundingBox()));
		});
		check(top >= needed, "Only " + top + " blocks high");
		check(onServer(level -> isTrunk(level.getBlockState(new BlockPos(0, FLOOR, 0)))), "No trunk where the saplinger stood");
		fly(0.5, FLOOR + 9.0, -21.0, 4.0F);
		photograph("grown-" + type.id());
	}

	private void feedOnWrongGround(SaplingerType type) {
		meetSaplinger(type, wrongGround(type));
		use();
		context.waitTicks(30);
		check(treatsLeft() == 3, "It took the treat on " + wrongGround(type));
		check(trunkTop() == 0, "Something grew on " + wrongGround(type));
		check(!onServer(level -> all(level, Saplinger.class).getFirst().isResting()), "It should not rest");
	}

	private void photographGrowth() {
		meetSaplinger(SaplingerType.JUNGLE, Blocks.GRASS_BLOCK);
		photographWithHud("feeding");
		use();
		fly(0.5, FLOOR + 9.0, -21.0, 4.0F);

		for (int i = 1; i <= 5; i++) {
			context.waitTicks(i == 5 ? 40 : 9);
			photographWithHud("growing-" + i);
		}
	}

	/** Hovers in the middle of where the trunk goes, as a tall trunk grows. */
	private void growAroundPlayer() {
		for (SaplingerType type : List.of(SaplingerType.OAK, SaplingerType.SPRUCE, SaplingerType.CRIMSON)) {
			meetSaplinger(type, ground(type));
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(2);
			BlockPos feet = new BlockPos(0, FLOOR + 4, 0);
			server(level -> {
				player().setGameMode(GameType.CREATIVE);
				player().getAbilities().flying = true;
				player().onUpdateAbilities();
				player().teleportTo(0.5, FLOOR + 4.0, 0.5);
			});
			checkNobodySuffocates(100);
			check(onServer(level -> level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()), "A block closed around the player");
			server(level -> player().teleportTo(0.5, FLOOR + 4.0, -9.0));
			context.waitTicks(5);
			check(onServer(level -> isTrunk(level.getBlockState(feet)) && isTrunk(level.getBlockState(feet.above()))), type + ": the gap stayed open after the player left");
		}
	}

	private void saplingerRests() {
		meetSaplinger(SaplingerType.BIRCH, Blocks.GRASS_BLOCK);
		use();
		check(treatsLeft() == 2, "It did not take the treat");
		// Clear the tree, and put the same saplinger back in front of the player.
		context.waitTicks(100);
		command("fill -15 " + FLOOR + " -15 15 " + (FLOOR + 29) + " 15 air");
		server(level -> all(level, Saplinger.class).getFirst().snapTo(0.5, FLOOR, 0.5, 180.0F, 0.0F));
		placePlayer(0.5, -1.4, 0.0F, 28.0F);
		photographWithHud("saplinger-resting");
		use();
		context.waitTicks(20);
		check(treatsLeft() == 2 && trunkTop() == 0, "It should not plant while resting");
		photographWithHud("saplinger-resting-message");
		command("data merge entity @e[type=quality_of_life:birch_saplinger,limit=1] {rest_ticks:5,NoAI:0b}");
		context.waitTicks(10);
		check(!onServer(level -> all(level, Saplinger.class).getFirst().isResting()), "It should be ready again");
	}

	private void leaveWhileGrowing() {
		meetSaplinger(SaplingerType.OAK, Blocks.GRASS_BLOCK);
		use();
		context.waitTicks(5);
		check(trunkTop() < 8, "It grew too fast to see");
		server(level -> GrowingPlant.finishAll());
		check(trunkTop() >= 10, "Leaving the world should finish the tree");
	}

	private void growNextToBuilding() {
		meetSaplinger(SaplingerType.JUNGLE, Blocks.GRASS_BLOCK);
		command("fill -4 " + FLOOR + " 4 4 " + (FLOOR + 24) + " 4 oak_planks");
		command("fill 4 " + FLOOR + " -4 4 " + (FLOOR + 24) + " 4 oak_planks");
		command("setblock 2 " + FLOOR + " 2 chest");
		int before = onServer(level -> count(level, state -> state.is(Blocks.OAK_PLANKS) || state.is(Blocks.CHEST)));
		use();
		context.waitTicks(110);
		int after = onServer(level -> count(level, state -> state.is(Blocks.OAK_PLANKS) || state.is(Blocks.CHEST)));
		check(before == after, "The building lost " + (before - after) + " blocks");
		check(trunkTop() >= 8, "Nothing grew next to the building");
	}

	private void spawnInForests() {
		for (SaplingerType type : List.of(SaplingerType.OAK, SaplingerType.SPRUCE, SaplingerType.JUNGLE, SaplingerType.DARK_OAK)) {
			String biome = switch (type) {
				case SPRUCE -> "taiga";
				case JUNGLE -> "jungle";
				case DARK_OAK -> "dark_forest";
				default -> "forest";
			};
			arena(Blocks.GRASS_BLOCK);
			command("fillbiome -15 " + (FLOOR - 4) + " -15 15 " + (FLOOR + 8) + " 15 minecraft:" + biome);
			boolean spawned = onServer(level -> {
				for (int i = 0; i < 400; i++) {
					if (SaplingerSpawner.spawnNear(level, new BlockPos(0, FLOOR, 34))) {
						return true;
					}
				}

				return false;
			});
			check(spawned, "Nothing spawned in " + biome);
			SaplingerType found = onServer(level -> all(level, Saplinger.class).getFirst().sapling);
			check(found == type || type == SaplingerType.OAK && found == SaplingerType.BIRCH, "A " + found + " saplinger spawned in " + biome);
		}

		arena(Blocks.GRASS_BLOCK);
		command("fillbiome -15 " + (FLOOR - 4) + " -15 15 " + (FLOOR + 8) + " 15 minecraft:plains");
		check(!onServer(level -> {
			boolean any = false;

			for (int i = 0; i < 100; i++) {
				any |= SaplingerSpawner.spawnNear(level, new BlockPos(0, FLOOR, 34));
			}

			return any;
		}), "Saplingers should not spawn in plains");
	}

	/** Goes to a real forest in another dimension. */
	private void spawnInDimension(ResourceKey<Level> dimension, List<SaplingerType> types) {
		server(level -> player().setGameMode(GameType.SPECTATOR));

		for (SaplingerType type : types) {
			BlockPos forest = onServer(level -> {
				var found = level.getServer().getLevel(dimension).findClosestBiome3d(biome -> biome.is(type.biomes), new BlockPos(1200, 64, 0), 3000, 32, 64);
				return found == null ? null : found.getFirst();
			});
			check(forest != null, "No forest found for " + type);
			command("execute in " + dimension.identifier() + " run tp @p " + forest.getX() + " 70 " + forest.getZ());
			context.waitTicks(60);
			world.getConnection().waitForChunksRender();
			Saplinger spawned = null;

			for (int i = 0; i < 60 && spawned == null; i++) {
				spawned = onServer(level -> {
					ServerLevel there = level.getServer().getLevel(dimension);
					SaplingerSpawner.spawnNear(there, player().blockPosition());
					return there.getEntitiesOfClass(Saplinger.class, new AABB(player().blockPosition()).inflate(64.0)).stream()
							.filter(saplinger -> saplinger.sapling == type).findFirst().orElse(null);
				});
				context.waitTick();
			}

			check(spawned != null, "No " + type + " saplinger near " + forest);
			Saplinger saplinger = spawned;
			server(level -> {
				saplinger.setNoAi(true);
				player().teleportTo(saplinger.getX(), saplinger.getY() + 1.0, saplinger.getZ() - 3.5);
			});
			context.getInput().lookAt(0.0F, 22.0F);
			context.waitTicks(10);
			photograph("wild-" + type.id());
			server(level -> saplinger.discard());
		}

		command("execute in minecraft:overworld run tp @p 0 " + FLOOR + " 0");
		context.waitTicks(40);
	}

	// Armor, on a real player

	private void swiftWalking() {
		arena(Blocks.SMOOTH_STONE);
		wear("iron", null);
		double normal = walkDistance(-12.0, 60);
		wear("iron", "swift");
		double swift = walkDistance(-12.0, 60);
		check(swift > normal * 1.07 && swift < normal * 1.13, "Swift walked " + swift + ", normal " + normal);
		wear("iron", null);
		double after = walkDistance(-12.0, 60);
		check(Math.abs(after - normal) < 0.3, "Speed should go back to normal: " + after + " against " + normal);
	}

	private void leapingJump() {
		arena(Blocks.SMOOTH_STONE);
		wear("iron", null);
		double normal = jumpHeight();
		wear("iron", "leaping");
		double leaping = jumpHeight();
		System.out.println("PLAYTHROUGH measured: jump " + leaping + ", normal " + normal);
		check(leaping > 2.02 && leaping < 2.25, "Leaping jumped " + leaping + ", normal " + normal);
		check(landsOnWall(2), "Leaping should reach the top of a wall two blocks high");
		check(!landsOnWall(3), "Leaping should not reach the top of a wall three blocks high");
		wear("iron", null);
		check(!landsOnWall(2), "Two blocks should be too high without leaping armor");
	}

	private boolean landsOnWall(int height) {
		command("fill -3 " + FLOOR + " 2 3 " + (FLOOR + 4) + " 5 air");
		command("fill -3 " + FLOOR + " 2 3 " + (FLOOR + height - 1) + " 5 stone");
		placePlayer(0.5, 1.2, 0.0F, 0.0F);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(3);
		context.getInput().holdKeyFor(options -> options.keyJump, 3);
		context.waitTicks(14);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(3);
		double y = context.computeOnClient(client -> client.player.getY());
		return Math.abs(y - FLOOR - height) < 0.01;
	}

	private double jumpHeight() {
		placePlayer(0.0, 0.0, 0.0F, 0.0F);
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyJump);
		double highest = 0.0;

		for (int i = 0; i < 9; i++) {
			context.waitTick();
			highest = Math.max(highest, context.computeOnClient(client -> client.player.getY() - FLOOR));
		}

		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(15);
		return highest;
	}

	private void fireproofLava() {
		arena(Blocks.SMOOTH_STONE);
		wear("iron", "fireproof");
		command("fill -1 " + FLOOR + " -1 1 " + FLOOR + " 1 lava");
		server(level -> player().setHealth(player().getMaxHealth()));
		placePlayer(0.0, 0.0, 0.0F, 30.0F);
		context.waitTicks(60);
		check(onServer(level -> player().hasEffect(MobEffects.FIRE_RESISTANCE) && player().getHealth() == player().getMaxHealth()), "Lava still burns");
	}

	private void aetherHearts() {
		arena(Blocks.SMOOTH_STONE);
		wear("iron", "aether");
		check(onServer(level -> player().getMaxHealth() == 25.0F), "Max health is not 25");
		server(level -> player().setHealth(25.0F));
		context.waitTicks(5);
		context.takeScreenshot(TestScreenshotOptions.of("aether-hearts").disableCounterPrefix());
		wear("iron", null);
		check(onServer(level -> player().getMaxHealth() == 20.0F && player().getHealth() <= 20.0F), "Extra hearts should go away");
	}

	private void seaArmor() {
		arena(Blocks.SMOOTH_STONE);
		command("fill -4 " + FLOOR + " -14 4 " + (FLOOR + 11) + " 14 glass");
		command("fill -3 " + FLOOR + " -13 3 " + (FLOOR + 10) + " 13 water");
		context.waitTicks(10);
		wear("iron", null);
		int normalSink = sinkTicks();
		double normalWalk = walkDistance(-12.0, 60);
		wear("iron", "sea");
		int seaSink = sinkTicks();
		double seaWalk = walkDistance(-12.0, 40);
		check(seaSink * 1.6 < normalSink, "Sinking took " + seaSink + " ticks, " + normalSink + " without the armor");
		check(seaWalk / 40 > normalWalk / 60 * 1.5, "Walked " + seaWalk / 40 + " a tick underwater, " + normalWalk / 60 + " without the armor");
		check(onServer(level -> player().hasEffect(MobEffects.WATER_BREATHING)), "No water breathing");
		server(level -> player().addEffect(new net.minecraft.world.effect.MobEffectInstance(Metallurgy.GOLDFISH_SPEED, 1200)));
		context.waitTicks(10);
		double goldfishWalk = walkDistance(-12.0, 40);
		check(goldfishWalk > seaWalk * 1.2, "Goldfish walked " + goldfishWalk + ", sea armor alone " + seaWalk);
		server(level -> player().removeAllEffects());
	}

	private void sprintOnSeabed() {
		arena(Blocks.SMOOTH_STONE);
		wear("iron", "sea");
		double land = sprintDistance(-12.0, 40);
		pool();
		double walk = walkDistance(-12.0, 40);
		double sprint = sprintDistance(-12.0, 40);
		System.out.println("PLAYTHROUGH measured: seabed sprint " + sprint + ", walk " + walk + ", land sprint " + land);
		check(sprint > walk * 1.2, "Sprinted " + sprint + " underwater, walked " + walk);
		check(Math.abs(sprint - land) < land * 0.08, "Sprinted " + sprint + " underwater, " + land + " on land");

		// Stays on its feet the whole way.
		startSprint(-12.0);

		for (int i = 0; i < 30; i++) {
			context.waitTick();
			check(isRunning(), "Stopped running after " + i + " ticks: " + movement());
		}

		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTick();
		photographWithHud("sea-sprint");
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		stopSprint();

		// Jumping off the bottom starts a swim, and touching the bottom ends it.
		startSprint(-12.0);
		context.waitTicks(5);
		context.getInput().holdKeyFor(options -> options.keyJump, 12);
		context.waitTicks(3);
		check(isSwimmingOnBothSides(), "Jumping should start a swim: " + movement());
		context.getInput().lookAt(0.0F, 60.0F);
		context.waitTicks(20);
		check(isRunning(), "Touching the bottom should end the swim: " + movement());
		stopSprint();
	}

	private void sprintOffLedge() {
		arena(Blocks.SMOOTH_STONE);
		wear("iron", "sea");
		pool();
		command("fill -3 " + FLOOR + " -13 3 " + FLOOR + " -8 stone");
		server(level -> player().teleportTo(0.5, FLOOR + 1.0, -12.0));
		context.getInput().lookAt(0.0F, 0.0F);
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keySprint);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(4);

		for (int i = 0; i < 45; i++) {
			context.waitTick();
			check(!context.computeOnClient(client -> client.player.isSwimming()), "Started swimming after " + i + " ticks: " + movement());
		}

		check(isRunning() && context.computeOnClient(client -> client.player.getY()) < FLOOR + 0.1, "Should be back on the bottom: " + movement());
		stopSprint();
	}

	private void sprintAshore() {
		arena(Blocks.SMOOTH_STONE);
		wear("iron", "sea");
		command("fill -4 " + FLOOR + " -14 4 " + (FLOOR + 1) + " 14 glass");
		command("fill -3 " + (FLOOR + 1) + " -13 3 " + (FLOOR + 1) + " 13 air");
		command("fill -3 " + FLOOR + " -13 3 " + FLOOR + " 13 water");
		startSprint(-12.0);

		for (int i = 0; i < 25; i++) {
			context.waitTick();
			check(isRunning(), "Stopped running in shallow water after " + i + " ticks: " + movement());
		}

		stopSprint();
	}

	private void swimThroughGap() {
		arena(Blocks.SMOOTH_STONE);
		wear("iron", "sea");
		pool();
		command("fill -3 " + (FLOOR + 1) + " -6 3 " + (FLOOR + 4) + " 6 glass");
		server(level -> player().teleportTo(0.5, FLOOR + 0.2, -4.0));
		context.getInput().lookAt(0.0F, 0.0F);
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keySprint);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(15);
		check(isSwimmingOnBothSides(), "Should swim where it is too low to stand: " + movement());
		stopSprint();
	}

	private void swimWithoutSeaArmor() {
		arena(Blocks.SMOOTH_STONE);
		wear("iron", null);
		pool();
		startSprint(-12.0);
		context.waitTicks(10);
		check(isSwimmingOnBothSides(), "Sprinting underwater should still be swimming: " + movement());
		stopSprint();
	}

	private void pool() {
		command("fill -4 " + FLOOR + " -14 4 " + (FLOOR + 11) + " 14 glass");
		command("fill -3 " + FLOOR + " -13 3 " + (FLOOR + 10) + " 13 water");
		context.waitTicks(10);
	}

	private void startSprint(double startZ) {
		placePlayer(0.5, startZ, 0.0F, 0.0F);
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keySprint);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(4);
	}

	private void stopSprint() {
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keySprint);
		context.waitTicks(10);
	}

	private double sprintDistance(double startZ, int ticks) {
		placePlayer(0.5, startZ, 0.0F, 0.0F);
		context.waitTicks(10);
		double start = context.computeOnClient(client -> client.player.getZ());
		context.getInput().holdKey(options -> options.keySprint);
		context.getInput().holdKeyFor(options -> options.keyUp, ticks);
		double distance = context.computeOnClient(client -> client.player.getZ()) - start;
		stopSprint();
		return distance;
	}

	private boolean isRunning() {
		return context.computeOnClient(client -> client.player.isSprinting() && !client.player.isSwimming() && client.player.getPose() == Pose.STANDING)
				&& onServer(level -> !player().isSwimming() && player().getPose() == Pose.STANDING);
	}

	private boolean isSwimmingOnBothSides() {
		return context.computeOnClient(client -> client.player.isSwimming()) && onServer(level -> player().isSwimming());
	}

	private String movement() {
		return context.computeOnClient(client -> "client sprinting " + client.player.isSprinting() + ", swimming " + client.player.isSwimming()
				+ ", " + client.player.getPose() + ", on ground " + client.player.onGround() + ", at " + client.player.position())
				+ onServer(level -> "; server sprinting " + player().isSprinting() + ", swimming " + player().isSwimming() + ", " + player().getPose());
	}

	private int sinkTicks() {
		server(level -> player().teleportTo(0.5, FLOOR + 8.0, 0.5));
		context.waitTicks(3);
		int ticks = 0;

		while (ticks < 300 && context.computeOnClient(client -> client.player.getY()) > FLOOR + 0.1) {
			context.waitTick();
			ticks++;
		}

		return ticks;
	}

	// Helpers

	/** An empty flat platform, with nothing left from the step before. */
	private void arena(Block ground) {
		context.setScreen(() -> null);
		server(level -> player().setGameMode(GameType.CREATIVE));
		command("time set noon");
		command("weather clear");
		clearEntities();
		command("fill -15 " + FLOOR + " -15 15 " + (FLOOR + 14) + " 15 air");
		command("fill -15 " + (FLOOR + 15) + " -15 15 " + (FLOOR + 29) + " 15 air");
		command("fill -15 " + (FLOOR - 2) + " -15 15 " + (FLOOR - 2) + " 15 stone");
		command("fill -15 " + (FLOOR - 1) + " -15 15 " + (FLOOR - 1) + " 15 " + BuiltInRegistries.BLOCK.getKey(ground));
		clearEntities();
		server(level -> {
			player().getInventory().clearContent();
			player().removeAllEffects();
			player().clearFire();
		});
		context.waitTicks(5);
	}

	private void clearEntities() {
		server(level -> all(level, Entity.class).stream().filter(entity -> !(entity instanceof ServerPlayer)).toList().forEach(Entity::discard));
	}

	private void placePlayer(double x, double z, float yaw, float pitch) {
		server(level -> {
			player().getAbilities().flying = false;
			player().onUpdateAbilities();
			player().teleportTo(x, FLOOR, z);
		});
		context.waitTicks(3);
		context.getInput().lookAt(yaw, pitch);
		context.waitTicks(3);
	}

	private double walkDistance(double startZ, int ticks) {
		placePlayer(0.5, startZ, 0.0F, 0.0F);
		context.waitTicks(5);
		double start = context.computeOnClient(client -> client.player.getZ());
		context.getInput().holdKeyFor(options -> options.keyUp, ticks);
		double distance = context.computeOnClient(client -> client.player.getZ()) - start;
		context.waitTicks(10);
		return distance;
	}

	private void wear(String material, String alloy) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			List<Item> set = SETS.get(1);

			for (int i = 0; i < 4; i++) {
				player().setItemSlot(SLOTS.get(i), alloy == null ? new ItemStack(set.get(i)) : alloyed(level, set.get(i), alloy));
			}
		});
		context.waitTicks(45);
	}

	private void hold(ItemStack stack) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().setItemInHand(InteractionHand.MAIN_HAND, stack);
		});
		context.waitTicks(3);
	}

	private void use() {
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(3);
	}

	/** Looks at the whole result from above. */
	private void overview(String name) {
		fly(0.0, FLOOR + 6.0, -12.0, 25.0F);
		photograph(name);
	}

	private void closeOverview(String name) {
		fly(0.0, FLOOR + 1.2, 0.0, 38.0F);
		photograph(name);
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

	private void photographWithHud(String name) {
		context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix());
	}

	private void photograph(String name) {
		context.waitTicks(5);
		world.getConnection().waitForChunksRender();
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
		context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix());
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

	private static int count(ServerLevel level, Predicate<BlockState> matches) {
		int count = 0;

		for (BlockPos pos : BlockPos.betweenClosed(-14, FLOOR, -14, 14, FLOOR + 20, 14)) {
			if (matches.test(level.getBlockState(pos))) {
				count++;
			}
		}

		return count;
	}

	private static Mushling mushling(ServerLevel level) {
		return all(level, Mushling.class).getFirst();
	}

	private static <T extends Entity> List<T> all(ServerLevel level, Class<T> type) {
		return level.getEntitiesOfClass(type, new AABB(-40, FLOOR - 10, -40, 40, FLOOR + 40, 40));
	}

	private static <T extends Entity> T spawn(ServerLevel level, EntityType<T> type, Vec3 pos, float yaw) {
		T entity = type.create(level, EntitySpawnReason.COMMAND);
		entity.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		entity.setYHeadRot(yaw);
		entity.setYBodyRot(yaw);
		level.addFreshEntity(entity);
		return entity;
	}

	private ServerLevel level() {
		return world.getConnection().getServerLevel();
	}

	private ServerPlayer player() {
		return world.getConnection().getServerPlayer();
	}

	private void server(Consumer<ServerLevel> action) {
		world.getServer().runOnServer(server -> action.accept(level()));
	}

	private <T> T onServer(java.util.function.Function<ServerLevel, T> action) {
		return world.getServer().computeOnServer(server -> action.apply(level()));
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
