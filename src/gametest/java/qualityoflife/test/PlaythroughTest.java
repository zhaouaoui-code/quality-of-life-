package qualityoflife.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.NyliumBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.client.SaplingerModel;
import qualityoflife.dynamite.Dynamite;
import qualityoflife.dynamite.FilledTntBlock;
import qualityoflife.dynamite.GasCloud;
import qualityoflife.dynamite.GunpowderFuseBlock;
import qualityoflife.dynamite.ThrownDynamite;
import qualityoflife.dynamite.ThrownGasBomb;
import qualityoflife.metallurgy.Metallurgy;
import qualityoflife.mushroom.MushroomType;
import qualityoflife.mushroom.Mushling;
import qualityoflife.mushroom.Mushrooms;
import qualityoflife.mushroom.SporeBall;
import qualityoflife.mushroom.SporeEffects;
import qualityoflife.obsidian.ChippedObsidianBlock;
import qualityoflife.obsidian.Obsidian;
import qualityoflife.obsidian.ObsidianShuriken;
import qualityoflife.obsidian.ObsidianShurikenItem;
import qualityoflife.obsidian.ShurikenPouchItem;
import qualityoflife.sapling.GrowingPlant;
import qualityoflife.sapling.Saplinger;
import qualityoflife.sapling.SaplingerSpawner;
import qualityoflife.sapling.SaplingerType;
import qualityoflife.sapling.Saplingers;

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
		String only = System.getenv("PLAYTHROUGH_PART");

		// These have a test of their own.
		if ("survival".equals(only) || "lightning".equals(only) || "gremlins".equals(only)) {
			return;
		}

		this.context = context;
		TestWorldSave save;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			this.world = singleplayer;
			save = singleplayer.getWorldSave();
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

			if (isPart("surroundings")) {
				surroundingSteps();
			}

			if (isPart("trees")) {
				treeSteps();
			}

			if (isPart("obsidian")) {
				obsidianSteps();
			}

			if (isPart("dynamite")) {
				dynamiteSteps();
			}
		}

		if (isPart("saplingers")) {
			try (TestSingleplayerContext singleplayer = save.open()) {
				this.world = singleplayer;
				singleplayer.getConnection().waitForChunksRender();
				step("coming back into the grown tree", this::comeBackIntoTree);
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
		step("tapping jump on the seabed", this::tapJumpOnSeabed);
		step("sprinting underwater without sea armor", this::swimWithoutSeaArmor);
	}

	private void creatureSteps() {
		step("mushlings picture", this::photographMushlings);
		step("mushling close-ups", this::photographCloseUps);
		step("caps", this::photographCaps);
		step("what mushlings leave behind", this::photographMushlingDrops);
		step("hoglin", this::hoglinKeepsAway);
		step("breaking mushrooms by hand", this::breakMushrooms);
		step("mushling flees", this::mushlingFlees);
		step("mushling ignores beetroot", this::mushlingIgnoresBeetroot);
	}

	private void ballSteps() {
		step("balls in flight", this::photographFlight);
		step("warped ball", this::throwWarped);

		for (Block ground : List.of(Blocks.GRASS_BLOCK, Blocks.STONE, Blocks.NETHERRACK, Blocks.OAK_PLANKS)) {
			step("crimson ball on " + ground, () -> throwCrimson(ground));
		}

		for (Block ground : List.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE, Blocks.COBBLESTONE, Blocks.SAND, Blocks.GRAVEL, Blocks.NETHERRACK, Blocks.END_STONE, Blocks.FARMLAND)) {
			step("red ball on " + ground, () -> throwRed(ground, false));
		}

		for (Block floor : List.of(Blocks.OAK_PLANKS, Blocks.STONE_BRICKS, Blocks.OBSIDIAN, Blocks.DIAMOND_BLOCK)) {
			step("red ball leaves " + floor, () -> throwRedOnBuiltFloor(floor));
		}

		step("red ball in the dark", () -> throwRed(Blocks.DEEPSLATE, true));
		step("brown ball", this::throwBrown);
		step("red ball at your own feet", () -> throwAtFeet(MushroomType.RED));
		step("crimson ball at your own feet", () -> throwAtFeet(MushroomType.CRIMSON));
		step("filming the balls", this::filmBalls);
	}

	private void saplingerSteps() {
		// Or the game would tell about new recipes in every film.
		command("recipe give @p *");
		context.waitTicks(5);
		context.runOnClient(client -> client.gui.toastManager().clear());
		step("no sides of saplingers in the same place", this::noSidesInTheSamePlace);
		step("saplingers picture", this::photographSaplingers);
		step("mangrove, acacia and coffee saplinger together", this::photographTogether);

		for (SaplingerType type : SaplingerType.values()) {
			step(type.id() + " saplinger turns into its plant", () -> feedSaplinger(type));
			step(type.id() + " saplinger on the wrong ground", () -> feedOnWrongGround(type));
		}

		step("mangrove saplinger above sand in water", this::feedAboveSand);
		step("mangrove saplinger in shallow water", this::feedInWater);
		step("growing around a player", this::growAroundPlayer);
		step("saplinger beside another", this::feedBesideAnother);
		step("leaving while a tree grows", this::leaveWhileGrowing);
		step("saplinger on a lead", this::leadSaplinger);
		step("saplinger in a pen", this::feedInPen);
		step("saplinger in a boat", this::feedInBoat);
		step("standing in a growing tree", this::standInGrowingTree);
	}

	private void surroundingSteps() {
		step("something in the way", this::growUnderRoof);
		step("growing through leaves and grass", this::growThroughWeakPlants);
		step("trees leave other blocks alone", this::leaveOtherBlocksAlone);
		step("trees leave item frames alone", this::leaveItemFramesAlone);
		step("no half plants stay behind", this::leaveNoHalfPlants);
		step("feeding from close by", this::feedFromCloseBy);
		step("a pet beside a saplinger", this::growBesidePet);
		step("walking into a growing plant", this::walkIntoGrowingPlant);
		step("feeding in a pen with a gate", this::feedInPenWithGate);
		step("feeding in a closed yard", this::feedInYard);
		step("going far away while a plant grows", this::leaveGrowingPlant);
		step("chorus beside a chorus plant", this::growChorusBesideChorus);
		step("saplingers stay few", this::spawnerLimit);
		step("saplingers spawn in forests", this::spawnInForests);
		step("saplingers spawn in the nether", () -> spawnInDimension(Level.NETHER, List.of(SaplingerType.CRIMSON, SaplingerType.WARPED)));
		step("saplingers spawn in the end", () -> spawnInDimension(Level.END, List.of(SaplingerType.CHORUS)));
	}

	private void treeSteps() {
		step("tree growing", this::photographGrowth);
		step("plants stay whole", this::plantsStayWhole);
	}

	private void obsidianSteps() {
		step("chipping", this::chipObsidian);
		step("chipping seen from behind", this::chipFromBehind);
		step("chipped stages", this::photographStages);
		step("chipping with something in the other hand", this::chipWithFullHands);
		step("throwing a shuriken", this::throwShuriken);
		step("shuriken in slow motion", this::filmShurikenFlight);
		step("shuriken breaking", this::filmShurikenBreaking);
		step("shuriken damage", this::shurikenDamage);
		step("shuriken range", this::shurikenRange);
		step("shuriken after hitting a mob", this::pickUpAfterHit);
		step("shield against a shuriken", this::blockShuriken);
		step("throwing with a shield in the other hand", this::throwBesideShield);
		step("creative shuriken", this::creativeShuriken);
		step("shuriken nobody picks up", this::leaveShuriken);
		step("throwing a shuriken through a window", this::throwThroughWindow);
		step("shuriken and glass in slow motion", this::filmShurikenAndGlass);
		step("shuriken do not stop at glass on the screen", this::watchShurikenAtGlass);
		step("cutting vines off a tree", this::cutVines);
		step("a husk walks over shuriken", this::walkOverShuriken);
		step("stepping on your own shuriken", this::stepOnOwnShuriken);
		step("filling a pouch", this::fillPouch);
		step("throwing from a pouch", this::throwFromPouch);
		step("pouch on an enchanting table", this::enchantPouch);
		step("pouch on an anvil", this::addBookToPouch);
		step("power on a pouch", this::powerPouch);
		step("punch on a pouch", this::punchPouch);
		step("flame on a pouch", this::flamePouch);
		step("filming an enchanted pouch", this::filmEnchantedPouch);
		step("obsidian pictures", this::photographObsidianItems);
	}

	private void dynamiteSteps() {
		step("making dynamite", this::craftDynamite);
		step("dynamite in the hand", this::photographDynamite);
		step("dynamite in slow motion", this::filmDynamiteFlight);
		step("dynamite from the side", this::filmDynamiteFromSide);
		step("throwing dynamite at a hill", this::throwDynamiteAtHill);
		step("mining with dynamite", () -> mineWithDynamite(Dynamite.DYNAMITE));
		step("mining with mining dynamite", () -> mineWithDynamite(Dynamite.MINING_DYNAMITE));
		step("mining tnt", this::photographMiningTnt);
		step("mining tnt from close up", this::filmMiningTntCloseUp);
		step("mining tnt in a wall", this::blastWall);
		step("dynamite compared with tnt", this::compareWithTnt);
		step("dynamite against mobs", this::throwDynamiteAtMobs);
		step("dynamite beside a shield", this::throwDynamiteBesideShield);
		step("dynamite in other game modes", this::throwDynamiteInOtherModes);
		step("all kinds of tnt and dynamite", this::photographFireTnt);
		step("explosives from close up", this::filmExplosivesCloseUp);
		step("fire tnt", () -> filmFireTnt("fire-tnt-dynamite", Dynamite.FIRE_TNT, Blocks.FIRE));
		step("soul fire tnt", () -> filmFireTnt("soul-fire-tnt-dynamite", Dynamite.SOUL_FIRE_TNT, Dynamite.FADING_SOUL_FIRE));
		step("fire dynamite", () -> throwFireDynamite("fire-dynamite", Dynamite.FIRE_DYNAMITE, Blocks.FIRE));
		step("soul fire dynamite", () -> throwFireDynamite("soul-fire-dynamite", Dynamite.SOUL_FIRE_DYNAMITE, Dynamite.FADING_SOUL_FIRE));
		step("making smoke and nausea bombs", this::craftGas);
		step("all kinds of smoke and nausea", this::photographGas);
		step("smoke and nausea from close up", this::filmGasCloseUp);
		step("smoke tnt", () -> filmGasTnt("smoke-tnt", Dynamite.SMOKE_TNT));
		step("nausea tnt", () -> filmGasTnt("nausea-tnt", Dynamite.NAUSEA_TNT));
		step("smoke dynamite", () -> throwGas("smoke-dynamite", Dynamite.SMOKE_DYNAMITE, true));
		step("nausea dynamite", () -> throwGas("nausea-dynamite", Dynamite.NAUSEA_DYNAMITE, true));
		step("smoke bomb", () -> throwGas("smoke-bomb", Dynamite.SMOKE_BOMB, false));
		step("nausea bomb", () -> throwGas("nausea-bomb", Dynamite.NAUSEA_BOMB, false));
		step("inside the smoke", this::standInSmoke);
		step("inside the fumes", this::standInFumes);
		step("smoke in a house", this::fillHouse);
		step("smoke under the sky of the End", this::hideEndSky);
		step("smoke hides you", this::hideFromSkeleton);
		step("pouring a gunpowder fuse", this::pourFuse);
		step("pouring the last gunpowder", this::pourLastGunpowder);
		step("a gunpowder fuse from close up", this::filmFuseCloseUp);
		step("a burning gunpowder fuse", this::filmFuse);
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

	/** On the ground in front of each of them, and the tissue also in the hand. */
	private void photographMushlingDrops() {
		arena(Blocks.GRASS_BLOCK);
		server(level -> {
			for (int i = 0; i < 4; i++) {
				MushroomType type = MushroomType.values()[i];
				double x = -2.25 + i * 1.5;
				spawn(level, Mushrooms.MUSHLINGS.get(type), new Vec3(x, FLOOR, 4.0), 180.0F).setNoAi(true);
				List<Item> drops = List.of(Mushrooms.SPORE_BALLS.get(type), Mushrooms.TISSUE, Mushrooms.CAPS.get(type));

				for (int j = 0; j < 3; j++) {
					ItemEntity drop = new ItemEntity(level, x - 0.45 + j * 0.45, FLOOR, 2.8, new ItemStack(drops.get(j)), 0.0, 0.0, 0.0);
					drop.setNeverPickUp();
					level.addFreshEntity(drop);
				}
			}
		});
		placePlayer(0.0, 0.0, 0.0F, 25.0F);
		hold(new ItemStack(Mushrooms.TISSUE, 3));
		context.waitTicks(15);
		photographWithHud("mushling-drops");
		check(onServer(level -> all(level, ItemEntity.class).stream().filter(item -> item.getItem().is(Mushrooms.TISSUE)).count()) == 4, "Some of the tissue is gone");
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

	/** Beetroot in the hand and right clicks with it make no difference. */
	private void mushlingIgnoresBeetroot() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.0, 0.0, 0.0F, 30.0F);
		hold(new ItemStack(Items.BEETROOT, 8));
		Entity standing = onServer(level -> {
			Mushling mushling = spawn(level, Mushrooms.MUSHLINGS.get(MushroomType.CRIMSON), new Vec3(0.0, FLOOR, 1.8), 180.0F);
			mushling.setNoAi(true);
			return mushling;
		});
		context.waitTicks(5);
		use();
		check(onServer(level -> !((Mushling) standing).isInLove() && player().getMainHandItem().getCount() == 8), "It ate the beetroot");
		server(level -> {
			standing.discard();
			spawn(level, Mushrooms.MUSHLINGS.get(MushroomType.BROWN), new Vec3(0.0, FLOOR, 4.0), 0.0F);
		});
		film("mushling-walking", 50, 1);
		context.waitTicks(30);
		double distance = onServer(level -> (double) mushling(level).distanceTo(player()));
		check(distance > 7.0, "Mushling is only " + distance + " blocks away from the beetroot");
	}

	// Spore balls

	/** The same roots as from a brown one, but with thorns, and they take long to break. */
	private void throwWarped() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, -2.0, 0.0F, 22.0F);
		hold(new ItemStack(Mushrooms.SPORE_BALLS.get(MushroomType.WARPED)));
		server(level -> spawn(level, EntityTypes.HUSK, new Vec3(0.5, FLOOR, 3.5), 180.0F).setNoAi(true));
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyUse);
		film("warped-ball-thorns", 80, 1);
		int roots = onServer(level -> count(level, state -> state.is(Mushrooms.THORNY_ROOTS)));
		check(roots == 13, "There are " + roots + " thorny roots");
		float lost = onServer(level -> all(level, Husk.class).stream().findFirst().map(husk -> husk.getMaxHealth() - husk.getHealth()).orElse(-1.0F));
		Vec3 spot = onServer(level -> all(level, Husk.class).getFirst().position());
		check(lost >= 5.0F && lost <= 8.5F && spot.distanceTo(new Vec3(0.5, FLOOR, 3.5)) < 0.1, "It lost " + lost + " and is at " + spot);
		closeOverview("thorny-roots-on-ground");
		clearEntities();
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().setHealth(player().getMaxHealth());
			// Too hungry to heal, but not too hungry to run.
			player().getFoodData().setFoodLevel(10);
		});
		command("fill -3 " + FLOOR + " -13 3 " + FLOOR + " 13 air");
		double open = walkDistance(-12.0, 40);
		check(onServer(level -> player().getHealth() == player().getMaxHealth()), "Something hurt the player before");
		carpet(Mushrooms.THORNY_ROOTS);
		double rooted = walkDistance(-12.0, 40);
		float health = onServer(level -> player().getHealth());
		check(rooted < open * 0.6, "Walked " + rooted + " through thorny roots and " + open + " without");
		check(health <= 16.0F && health >= 10.0F, "After almost three seconds in there the player has " + health + " health");
		server(level -> player().setHealth(player().getMaxHealth()));
		mineRoots(Mushrooms.THORNY_ROOTS);
	}

	private void carpet(Block roots) {
		server(level -> {
			for (BlockPos pos : BlockPos.betweenClosed(-1, FLOOR, -13, 1, FLOOR, 13)) {
				level.setBlockAndUpdate(pos, roots.defaultBlockState());
			}
		});
	}

	/** By hand, and with the best axe that there is. */
	private void mineRoots(Block roots) {
		for (ItemStack tool : List.of(ItemStack.EMPTY, new ItemStack(Items.NETHERITE_AXE))) {
			arena(Blocks.GRASS_BLOCK);
			BlockPos pos = new BlockPos(0, FLOOR, 2);
			placePlayer(0.5, 0.0, 0.0F, 30.0F);
			hold(tool);
			server(level -> {
				player().setGameMode(GameType.SURVIVAL);
				level.setBlockAndUpdate(pos, roots.defaultBlockState());
			});
			context.waitTicks(5);
			context.runOnClient(client -> client.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, Vec3.atBottomCenterOf(pos).add(0.0, 0.1, 0.0)));
			context.waitTicks(3);
			context.getInput().holdKey(options -> options.keyAttack);
			int ticks = 0;

			while (ticks < 140 && onServer(level -> level.getBlockState(pos).is(roots))) {
				context.waitTick();
				ticks++;

				if (ticks == 60 && tool.isEmpty()) {
					photograph("mining-" + BuiltInRegistries.BLOCK.getKey(roots).getPath());
				}
			}

			context.getInput().releaseKey(options -> options.keyAttack);
			System.out.println("PLAYTHROUGH measured: " + roots + " took " + ticks + " ticks with " + tool);
			check(ticks >= 75 && ticks <= 110, roots + " took " + ticks + " ticks with " + tool);
			check(onServer(level -> all(level, ItemEntity.class).isEmpty()), "They dropped something");
			context.waitTicks(5);
		}
	}

	/** Plants of the Nether and only a little fire. On built floors there is only the fire. */
	private void throwCrimson(Block ground) {
		arena(ground);
		placePlayer(0.0, -9.0, 0.0F, 14.0F);
		hold(new ItemStack(Mushrooms.SPORE_BALLS.get(MushroomType.CRIMSON)));
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyUse);
		film("crimson-ball-on-" + BuiltInRegistries.BLOCK.getKey(ground).getPath(), 50, 1);
		boolean natural = ground.defaultBlockState().is(SporeEffects.RED_SPORES_GROW_ON);
		int plants = onServer(level -> count(level, state -> NETHER_PLANTS.contains(state.getBlock())));
		int fires = onServer(level -> count(level, state -> state.getBlock() instanceof BaseFireBlock));
		int stems = onServer(level -> count(level, state -> state.is(Blocks.CRIMSON_STEM)));
		System.out.println("PLAYTHROUGH measured: on " + ground + " there are " + plants + " plants, " + fires + " fires and " + stems + " stems");
		overview("crimson-ball-" + BuiltInRegistries.BLOCK.getKey(ground).getPath());
		check(natural ? plants >= 8 && stems >= 3 : plants == 0 && stems == 0, plants + " plants and " + stems + " stems on " + ground);
		// Some go out by themselves, and grass can burn.
		check(fires <= 12, fires + " fires are more than a little");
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

	private static final List<Block> NETHER_PLANTS = List.of(Blocks.CRIMSON_ROOTS, Blocks.CRIMSON_FUNGUS, Blocks.NETHER_SPROUTS, Blocks.WARPED_ROOTS, Blocks.WARPED_FUNGUS, Blocks.NETHER_WART);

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
		carpet(Mushrooms.SLOWING_ROOTS);
		double rooted = walkDistance(-12.0, 40);
		check(rooted < open * 0.6, "Walked " + rooted + " through roots and " + open + " without");
		check(onServer(level -> player().getHealth() == player().getMaxHealth()), "Brown roots hurt");
		mineRoots(Mushrooms.SLOWING_ROOTS);
	}

	private void throwAtFeet(MushroomType type) {
		for (int i = 0; i < 8; i++) {
			arena(Blocks.GRASS_BLOCK);
			placePlayer(0.5, 0.5, 0.0F, 90.0F);
			hold(new ItemStack(Mushrooms.SPORE_BALLS.get(type)));
			use();
			checkNobodySuffocates(25);
			server(level -> player().setHealth(player().getMaxHealth()));
		}
	}

	private void filmBalls() {
		for (MushroomType type : MushroomType.values()) {
			arena(Blocks.GRASS_BLOCK);
			placePlayer(0.5, -7.0, 0.0F, 8.0F);
			hold(new ItemStack(Mushrooms.SPORE_BALLS.get(type)));
			context.waitTicks(10);
			context.getInput().pressKey(options -> options.keyUse);
			film("ball-" + type.id(), 28, 1);
		}
	}

	// Saplingers

	private static Item treat(SaplingerType type) {
		return switch (type) {
			case CRIMSON -> Items.CRIMSON_FUNGUS;
			case WARPED -> Items.WARPED_FUNGUS;
			case CHORUS -> Items.CHORUS_FRUIT;
			default -> Items.CARROT;
		};
	}

	private static Block ground(SaplingerType type) {
		return switch (type) {
			case CRIMSON -> Blocks.CRIMSON_NYLIUM;
			case WARPED -> Blocks.WARPED_NYLIUM;
			case CHORUS -> Blocks.END_STONE;
			case SPRUCE -> Blocks.PODZOL;
			case OAK -> Blocks.DIRT;
			case MANGROVE -> Blocks.MUD;
			default -> Blocks.GRASS_BLOCK;
		};
	}

	/** Gives the leaves and the water of some of them their real colors. */
	private static String home(SaplingerType type) {
		return switch (type) {
			case MANGROVE -> "mangrove_swamp";
			case ACACIA, COFFEE -> "savanna";
			default -> "plains";
		};
	}

	private void settle(String biome) {
		command("fillbiome -15 " + (FLOOR - 4) + " -15 15 " + (FLOOR + 27) + " 15 minecraft:" + biome);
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

	/** One would see them flicker. */
	private void noSidesInTheSamePlace() {
		for (SaplingerType type : SaplingerType.values()) {
			List<List<float[]>> boxes = new ArrayList<>();
			SaplingerModel.createLayer(type).bakeRoot().visit(new PoseStack(), (pose, path, index, cube) -> {
				if (path.equals("/trunk") || path.equals("/leaves")) {
					boxes.add(Stream.of(cube.polygons).map(PlaythroughTest::extent).toList());
				}
			});
			check(boxes.size() > 3, type + " has only " + boxes.size() + " boxes");

			for (int i = 0; i < boxes.size(); i++) {
				for (int j = 0; j < i; j++) {
					for (float[] one : boxes.get(i)) {
						for (float[] other : boxes.get(j)) {
							check(!isSamePlace(one, other), "Boxes " + j + " and " + i + " of " + type + " have sides in the same place");
						}
					}
				}
			}
		}
	}

	/** The lowest and the highest x, y and z of one side of a box. */
	private static float[] extent(ModelPart.Polygon side) {
		float[] extent = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};

		for (ModelPart.Vertex corner : side.vertices()) {
			float[] place = {corner.x(), corner.y(), corner.z()};

			for (int axis = 0; axis < 3; axis++) {
				extent[2 * axis] = Math.min(extent[2 * axis], place[axis]);
				extent[2 * axis + 1] = Math.max(extent[2 * axis + 1], place[axis]);
			}
		}

		return extent;
	}

	private static boolean isSamePlace(float[] one, float[] other) {
		int flat = 0;

		for (int axis = 0; axis < 3; axis++) {
			float shared = Math.min(one[2 * axis + 1], other[2 * axis + 1]) - Math.max(one[2 * axis], other[2 * axis]);
			boolean areFlat = one[2 * axis + 1] == one[2 * axis] && other[2 * axis + 1] == other[2 * axis];

			if (areFlat && Math.abs(shared) < 0.005F) {
				flat++;
			} else if (shared <= 0.5F) {
				return false;
			}
		}

		return flat == 1;
	}

	private void photographSaplingers() {
		arena(Blocks.GRASS_BLOCK);
		server(level -> {
			SaplingerType[] types = SaplingerType.values();

			for (int i = 0; i < types.length; i++) {
				spawn(level, Saplingers.TYPES.get(types[i]), new Vec3(2.8 - i % 5 * 1.4, FLOOR, 7.8 - i / 5 * 2.2), 180.0F).setNoAi(true);
			}
		});
		placePlayer(0.0, 0.0, 0.0F, 18.0F);
		photograph("saplingers");

		for (SaplingerType type : SaplingerType.values()) {
			clearEntities();
			server(level -> spawn(level, Saplingers.TYPES.get(type), new Vec3(0.0, FLOOR, 2.4), 205.0F).setNoAi(true));
			placePlayer(0.0, 0.0, 0.0F, 24.0F);
			photograph("saplinger-" + type.id());
		}
	}

	/** Where a swamp meets a savanna, with trees of both behind them. */
	private void photographTogether() {
		arena(Blocks.GRASS_BLOCK);
		settle("savanna");
		command("fillbiome 4 " + (FLOOR - 4) + " -15 15 " + (FLOOR + 27) + " 15 minecraft:mangrove_swamp");
		command("fill 2 " + (FLOOR - 1) + " 1 15 " + (FLOOR - 1) + " 15 mud");
		command("fill 4 " + (FLOOR - 1) + " 6 14 " + (FLOOR - 1) + " 14 water");
		command("setblock 9 " + (FLOOR - 1) + " 11 mud");
		command("place feature minecraft:mangrove 9 " + FLOOR + " 11");
		command("place feature minecraft:acacia -2 " + FLOOR + " 13");
		command("place feature quality_of_life:coffee_tree -9 " + FLOOR + " 10");
		server(level -> {
			RandomSource random = RandomSource.create(3);

			for (BlockPos pos : BlockPos.betweenClosed(-15, FLOOR, 1, 1, FLOOR, 15)) {
				if (random.nextInt(3) == 0 && level.isEmptyBlock(pos) && level.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK)) {
					level.setBlock(pos, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}

			spawn(level, Saplingers.TYPES.get(SaplingerType.MANGROVE), new Vec3(2.6, FLOOR, 4.4), 190.0F).setNoAi(true);
			spawn(level, Saplingers.TYPES.get(SaplingerType.ACACIA), new Vec3(0.6, FLOOR, 4.8), 180.0F).setNoAi(true);
			spawn(level, Saplingers.TYPES.get(SaplingerType.COFFEE), new Vec3(-1.3, FLOOR, 4.4), 165.0F).setNoAi(true);
		});
		placePlayer(0.5, 1.2, 0.0F, 8.0F);
		photograph("three-saplingers");
		fly(0.5, FLOOR + 1.6, -5.6, 6.0F);
		photograph("three-saplingers-from-ten-blocks");

		// They come for the carrot.
		hold(new ItemStack(Items.CARROT));
		placePlayer(0.5, -2.0, 0.0F, 12.0F);
		server(level -> all(level, Saplinger.class).forEach(saplinger -> saplinger.setNoAi(false)));
		film("saplingers-follow-away-from-trees", 60, 1);
		check(onServer(level -> all(level, Saplinger.class).stream().filter(saplinger -> saplinger.getZ() < 2.0).count()) == 3, "Not all three follow the carrot");
		settle("plains");
		// The trees behind them are larger than the arena.
		command("fill -20 " + FLOOR + " 1 20 " + (FLOOR + 24) + " 22 air");
	}

	/** Leaves that float there would be in the picture of a plant. */
	private static List<BlockPos> leftoversAround(ServerLevel level) {
		return BlockPos.betweenClosedStream(-28, FLOOR - 6, -28, 28, FLOOR + 30, 28).filter(pos -> Math.max(Math.abs(pos.getX()), Math.abs(pos.getZ())) > 15 && !level.isEmptyBlock(pos))
				.map(BlockPos::immutable).toList();
	}

	/** Mud all around and below, water this deep in the middle, and a small island for the player. */
	private void swamp(int depth) {
		command("fill -15 " + (FLOOR - 3) + " -15 15 " + (FLOOR - 1) + " 15 mud");
		command("fill -13 " + (FLOOR - depth) + " -13 13 " + (FLOOR - 1) + " 13 water");
		command("fill 0 " + (FLOOR - depth) + " -2 1 " + (FLOOR - 1) + " -1 mud");
	}

	/** It stays, and the player reads what it is that is missing. */
	private void feedAboveSand() {
		arena(Blocks.MUD);
		settle("mangrove_swamp");
		swamp(1);
		command("fill -3 " + (FLOOR - 2) + " 0 4 " + (FLOOR - 2) + " 7 sand");
		server(level -> spawn(level, Saplingers.TYPES.get(SaplingerType.MANGROVE), new Vec3(0.5, FLOOR - 0.5, 0.5), 180.0F).setNoAi(true));
		hold(new ItemStack(Items.CARROT, 3));
		placePlayer(0.5, -1.4, 0.0F, 38.0F);
		ActionBar.text = "";
		use();
		check(treatsLeft() == 3 && onServer(level -> all(level, Saplinger.class).size()) == 1, "It grows above sand");
		check(ActionBar.text.equals("It needs mud, clay, grass or dirt, also under calm water up to 2 blocks deep"), "The player reads " + ActionBar.text);
		photographWithHud("mangrove-saplinger-above-sand-in-water");
	}

	private void feedInWater() {
		arena(Blocks.MUD);
		settle("mangrove_swamp");
		swamp(2);
		server(level -> {
			RandomSource random = RandomSource.create(7);

			for (BlockPos pos : BlockPos.betweenClosed(-12, FLOOR, -12, 12, FLOOR, 12)) {
				if (random.nextInt(12) == 0 && pos.distManhattan(new BlockPos(0, FLOOR, 0)) > 3 && level.getFluidState(pos.below()).is(Fluids.WATER)) {
					level.setBlock(pos, Blocks.LILY_PAD.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		});
		server(level -> spawn(level, Saplingers.TYPES.get(SaplingerType.MANGROVE), new Vec3(0.5, FLOOR - 1.5, 0.5), 180.0F));
		placePlayer(0.5, -1.4, 0.0F, 38.0F);
		context.waitTicks(40);
		check(onServer(level -> all(level, Saplinger.class).stream().allMatch(saplinger -> saplinger.isInWater() && saplinger.getEyeY() > FLOOR - 0.2)), "It does not swim");
		server(level -> {
			Saplinger saplinger = all(level, Saplinger.class).getFirst();
			saplinger.setNoAi(true);
			saplinger.snapTo(0.5, saplinger.getY(), 0.5, 180.0F, 0.0F);
		});
		hold(new ItemStack(Items.CARROT, 3));
		context.getInput().lookAt(0.0F, 26.0F);
		photograph("mangrove-saplinger-in-water");
		context.getInput().lookAt(0.0F, 38.0F);
		Set<BlockPos> water = onServer(PlaythroughTest::water);
		use();
		check(treatsLeft() == 2, "It did not take the treat in water");
		fly(0.5, FLOOR + 10.5, -21.0, 4.0F);
		film("growing-mangrove-tree-in-water", 72, 1);
		context.waitTicks(20);
		check(onServer(level -> !GrowingPlant.isGrowing() && level.getBlockState(new BlockPos(0, FLOOR - 2, 0)).is(Blocks.MANGROVE_ROOTS)), "Its foot is not on the ground below the water");
		water.removeAll(onServer(PlaythroughTest::water));
		check(water.isEmpty(), "Holes in the water: " + water);
		photograph("grown-mangrove-in-water");
		fly(4.5, FLOOR + 0.9, -8.5, -12.0F);
		context.getInput().lookAt(20.0F, -12.0F);
		photograph("between-the-roots-of-a-mangrove");
		rowBetweenRoots();
		command("fill -15 " + (FLOOR - 3) + " -15 15 " + (FLOOR - 3) + " 15 air");
		settle("plains");
	}

	private static Set<BlockPos> water(ServerLevel level) {
		Set<BlockPos> water = new HashSet<>();

		for (BlockPos pos : BlockPos.betweenClosed(-15, FLOOR - 3, -15, 15, FLOOR, 15)) {
			if (level.getFluidState(pos).is(Fluids.WATER)) {
				water.add(pos.immutable());
			}
		}

		return water;
	}

	/** In a straight line from one side of the tree to the other, as close to the trunk as there is a way. Some trees only leave one at the edge of their roots, and a boat has to turn between them. */
	private void rowBetweenRoots() {
		Integer lane = onServer(level -> Stream.of(1, -2, 2, -3, 3, -4, 4, -5, 5, -6, 6, -7, 7, -8, 8, -9).filter(x ->
				BlockPos.betweenClosedStream(x, FLOOR - 1, -12, x + 1, FLOOR + 1, 12).allMatch(pos -> level.getBlockState(pos).is(Blocks.LILY_PAD) || level.getBlockState(pos).getCollisionShape(level, pos).isEmpty())).findFirst().orElse(null));
		check(lane != null, "There is no way for a boat");
		// A boat breaks lily pads, which would fly through the picture.
		command("fill " + lane + " " + FLOOR + " -13 " + (lane + 1) + " " + FLOOR + " 13 air replace lily_pad");
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().getInventory().clearContent();
			Entity boat = spawn(level, EntityTypes.MANGROVE_BOAT, new Vec3(lane + 1.0, FLOOR, -11.0), 0.0F);
			check(player().startRiding(boat), "The player did not get into the boat");
		});
		context.waitTicks(10);
		context.getInput().lookAt(0.0F, 0.0F);
		context.getInput().holdKey(options -> options.keyUp);
		film("boat-between-the-roots", 80, 1, level -> player().getZ() > 8.5);
		context.getInput().releaseKey(options -> options.keyUp);
		double end = onServer(level -> player().getZ());
		System.out.println("PLAYTHROUGH measured: the boat went along x " + lane + " to z " + end);
		check(end > 8.0, "The boat only came to " + end);
		server(level -> player().stopRiding());
		clearEntities();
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
				if (SaplingerType.isTrunk(level.getBlockState(pos))) {
					top = Math.max(top, pos.getY() - FLOOR + 1);
				}
			}

			return top;
		});
	}

	private void feedSaplinger(SaplingerType type) {
		meetSaplinger(type, ground(type));
		settle(home(type));
		use();
		check(treatsLeft() == 2, "It did not take the treat");
		check(onServer(level -> all(level, Saplinger.class).isEmpty()), "It should turn into the plant");
		check(trunkTop() > 0, "Nothing stands where it was");
		checkNobodySuffocates(100);
		int top = trunkTop();
		int needed = switch (type) {
			case SPRUCE, JUNGLE, POPLAR -> 28;
			case DARK_OAK, CHERRY -> 11;
			default -> 14;
		};
		System.out.println("PLAYTHROUGH measured: " + type.id() + " grew " + top + " blocks high");
		check(top >= needed, "Only " + top + " blocks high");
		// Branches that would close around the player wait until there is room.
		placePlayer(0.5, -9.0, 0.0F, 0.0F);
		check(onServer(level -> SaplingerType.isTrunk(level.getBlockState(new BlockPos(0, FLOOR, 0)))), "No trunk where the saplinger stood");
		check(onServer(level -> !GrowingPlant.isGrowing()), "Part of the plant is still missing");
		List<BlockPos> leftovers = onServer(PlaythroughTest::leftoversAround);
		check(leftovers.isEmpty(), "Beside the arena floats something at " + leftovers);
		fly(0.5, FLOOR + 1.0 + top * 0.45, -12.0 - top * 0.9, 2.0F);
		photograph("grown-" + type.id());
		fly(4.5, FLOOR + 0.2, -8.0, -32.0F);
		context.getInput().lookAt(24.0F, -32.0F);
		photograph("grown-" + type.id() + "-from-below");
	}

	private void feedOnWrongGround(SaplingerType type) {
		meetSaplinger(type, wrongGround(type));
		use();
		context.waitTicks(30);
		check(treatsLeft() == 3, "It took the treat on " + wrongGround(type));
		check(trunkTop() == 0, "Something grew on " + wrongGround(type));
		check(onServer(level -> all(level, Saplinger.class).size()) == 1, "It is gone");
	}

	private void photographGrowth() {
		meetSaplinger(SaplingerType.JUNGLE, Blocks.GRASS_BLOCK);
		photographWithHud("feeding");

		for (SaplingerType type : SaplingerType.values()) {
			meetSaplinger(type, ground(type));
			settle(home(type));
			use();

			switch (type) {
				case SPRUCE, JUNGLE, POPLAR -> fly(0.5, FLOOR + 19.0, -40.0, 2.0F);
				case MANGROVE, ACACIA -> fly(0.5, FLOOR + 11.0, -25.0, 2.0F);
				case COFFEE -> fly(0.5, FLOOR + 8.0, -20.0, 2.0F);
				default -> fly(0.5, FLOOR + 12.5, -30.0, 2.0F);
			}

			film("growing-" + type.id().replace('_', '-') + (home(type).equals("plains") ? "" : "-tree"), 80, 1);
		}
	}

	/** Time runs a hundred times faster for a while, so leaves decay and chorus breaks if anything is wrong with them. */
	private void plantsStayWhole() {
		int speed = onServer(level -> level.getGameRules().get(GameRules.RANDOM_TICK_SPEED));

		for (SaplingerType type : SaplingerType.values()) {
			meetSaplinger(type, ground(type));
			use();
			placePlayer(0.5, -14.0, 0.0F, 0.0F);
			context.waitTicks(100);
			Map<BlockPos, BlockState> grown = plantBlocks();
			server(level -> level.getGameRules().set(GameRules.RANDOM_TICK_SPEED, 300, level.getServer()));
			context.waitTicks(100);
			server(level -> level.getGameRules().set(GameRules.RANDOM_TICK_SPEED, speed, level.getServer()));
			Map<BlockPos, BlockState> later = plantBlocks();
			List<String> gone = new ArrayList<>();
			grown.forEach((pos, state) -> {
				BlockState now = later.get(pos);

				// The tip of a vine turns into its middle when it grows.
				if (now == null || now.getBlock() != state.getBlock() && !(now.getBlock() instanceof GrowingPlantBlock && state.getBlock() instanceof GrowingPlantBlock)) {
					gone.add(state.getBlock() + " at " + pos.toShortString());
				}
			});
			System.out.println("PLAYTHROUGH measured: " + type.id() + " has " + grown.size() + " blocks, and lost " + gone.size());
			check(grown.size() > 200 || type == SaplingerType.CHORUS && grown.size() > 60, type + " has only " + grown.size() + " blocks");
			check(gone.isEmpty(), type + " lost " + gone.size() + ": " + gone.subList(0, Math.min(gone.size(), 8)));
			check(onServer(level -> all(level, ItemEntity.class).isEmpty()), type + " dropped something");

			if (type == SaplingerType.MANGROVE || type == SaplingerType.ACACIA || type == SaplingerType.COFFEE) {
				server(level -> {
					grown.keySet().stream().filter(pos -> level.getBlockState(pos).is(BlockTags.LOGS)).forEach(pos -> level.removeBlock(pos, false));
					level.getGameRules().set(GameRules.RANDOM_TICK_SPEED, 300, level.getServer());
				});
				context.waitTicks(200);
				server(level -> level.getGameRules().set(GameRules.RANDOM_TICK_SPEED, speed, level.getServer()));
				long leaves = plantBlocks().values().stream().filter(state -> state.is(BlockTags.LEAVES)).count();
				check(leaves == 0, leaves + " leaves of " + type + " stay without a log");
			}
		}
	}

	private Map<BlockPos, BlockState> plantBlocks() {
		return onServer(level -> {
			Map<BlockPos, BlockState> blocks = new HashMap<>();

			for (BlockPos pos : BlockPos.betweenClosed(-15, FLOOR, -15, 15, FLOOR + 45, 15)) {
				BlockState state = level.getBlockState(pos);

				if (!state.isAir()) {
					blocks.put(pos.immutable(), state);
				}
			}

			return blocks;
		});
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
			check(onServer(level -> SaplingerType.isTrunk(level.getBlockState(feet)) && SaplingerType.isTrunk(level.getBlockState(feet.above()))), type + ": the gap stayed open after the player left");
		}
	}

	/** The one that stands right beside it must not get stuck in the tree. */
	private void feedBesideAnother() {
		for (SaplingerType type : List.of(SaplingerType.BIRCH, SaplingerType.PALE_OAK, SaplingerType.CHERRY)) {
			meetSaplinger(type, Blocks.GRASS_BLOCK);
			server(level -> spawn(level, Saplingers.TYPES.get(SaplingerType.SPRUCE), new Vec3(0.5, FLOOR, 1.1), 180.0F).setNoAi(true));
			context.waitTicks(3);
			use();
			check(treatsLeft() == 2, "It did not take the treat");
			check(onServer(level -> all(level, Saplinger.class).stream().map(saplinger -> saplinger.sapling).toList()).equals(List.of(SaplingerType.SPRUCE)), "Only the other one should be left");
			checkNobodySuffocates(80);
		}
	}

	private void leaveWhileGrowing() {
		meetSaplinger(SaplingerType.OAK, Blocks.GRASS_BLOCK);
		use();
		context.waitTicks(5);
		check(trunkTop() < 8, "It grew too fast to see");
		server(level -> GrowingPlant.finishAll());
		check(trunkTop() >= 10, "Leaving the world should finish the tree");
	}

	/** Whoever stands right beside a saplinger can still walk away from its plant. */
	private void feedFromCloseBy() {
		for (SaplingerType type : SaplingerType.values()) {
			meetSaplinger(type, ground(type));
			placePlayer(0.5, -0.35, 0.0F, 55.0F);
			use();
			check(treatsLeft() == 2, type + " did not take the treat");
			checkNobodySuffocates(90);
			check(onServer(level -> canLeave(level, player().blockPosition(), 2)), "The player is shut in by " + type);

			if (type == SaplingerType.CRIMSON) {
				photograph("fed-from-close-by");
			}
		}
	}

	private void growBesidePet() {
		for (SaplingerType type : SaplingerType.values()) {
			meetSaplinger(type, ground(type));
			server(level -> spawn(level, EntityTypes.CAT, new Vec3(1.5, FLOOR, 0.5), 0.0F).setNoAi(true));
			context.waitTicks(3);
			use();
			check(treatsLeft() == 2, type + " did not take the treat");
			context.waitTicks(90);
			server(level -> {
				Entity cat = level.getEntitiesOfClass(Mob.class, player().getBoundingBox().inflate(20.0)).getFirst();
				check(!cat.isInWall() && cat.isAlive(), "The cat suffocates in " + type);
				check(canLeave(level, cat.blockPosition(), 1), "The cat is shut in by " + type);
			});
		}
	}

	private void walkIntoGrowingPlant() {
		for (SaplingerType type : SaplingerType.values()) {
			meetSaplinger(type, ground(type));
			use();
			check(treatsLeft() == 2, type + " did not take the treat");
			context.getInput().holdKeyFor(options -> options.keyUp, 15);
			checkNobodySuffocates(80);
			check(onServer(level -> canLeave(level, player().blockPosition(), 2)), type + " closed behind the player at " + onServer(level -> player().position()));
		}
	}

	/** The gate is on the other side of the plant. */
	private void feedInPenWithGate() {
		for (SaplingerType type : SaplingerType.values()) {
			meetSaplinger(type, ground(type));
			command("fill -3 " + FLOOR + " -3 3 " + FLOOR + " 3 oak_fence");
			command("fill -2 " + FLOOR + " -2 2 " + FLOOR + " 2 air");
			command("setblock -3 " + FLOOR + " 0 oak_fence_gate[facing=west]");
			placePlayer(2.4, 0.5, 90.0F, 28.0F);
			context.waitTicks(3);
			use();
			check(treatsLeft() == 2, type + " did not take the treat");
			checkNobodySuffocates(90);
			check(onServer(level -> canLeave(level, player().blockPosition(), 2)), type + " is between the player and the gate");
			check(onServer(level -> count(level, state -> state.is(Blocks.OAK_FENCE) || state.is(Blocks.OAK_FENCE_GATE))) == 24, type + " broke the fence");
		}
	}

	/** Where nobody gets far anyway, the plant still grows in one piece. */
	private void feedInYard() {
		for (SaplingerType type : List.of(SaplingerType.JUNGLE, SaplingerType.SPRUCE, SaplingerType.BIRCH, SaplingerType.OAK)) {
			meetSaplinger(type, ground(type));
			command("fill -5 " + FLOOR + " -5 5 " + (FLOOR + 3) + " 5 stone");
			command("fill -4 " + FLOOR + " -4 4 " + (FLOOR + 3) + " 4 air");
			use();
			check(treatsLeft() == 2, type + " did not take the treat");
			checkNobodySuffocates(90);
			placePlayer(0.5, -9.0, 0.0F, 0.0F);
			context.waitTicks(5);
			int loose = onServer(PlaythroughTest::countLooseParts);
			check(loose == 0, loose + " blocks of " + type + " float");

			if (type == SaplingerType.JUNGLE) {
				fly(0.5, FLOOR + 19.0, -40.0, 2.0F);
				photograph("grown-in-yard");
			}
		}
	}

	/** Where no player is, the game does not know who stands where. Nothing may grow into those who stay behind. */
	private void leaveGrowingPlant() {
		for (SaplingerType type : List.of(SaplingerType.OAK, SaplingerType.JUNGLE, SaplingerType.DARK_OAK, SaplingerType.CHERRY, SaplingerType.CRIMSON)) {
			meetSaplinger(type, ground(type));
			// Where the branches will be, in another chunk than the trunk.
			int count = onServer(level -> {
				int chickens = 0;

				for (BlockPos pos : BlockPos.betweenClosed(-6, 2, -6, -1, 12, -1)) {
					spawn(level, EntityTypes.CHICKEN, new Vec3(2 * pos.getX() + 0.5, FLOOR + 2 * pos.getY(), 2 * pos.getZ() + 0.5), 0.0F).setNoAi(true);
					chickens++;
				}

				return chickens;
			});
			context.waitTicks(3);
			use();
			check(treatsLeft() == 2, type + " did not take the treat");
			context.waitTicks(4);
			fly(1500.0, FLOOR + 20.0, 1500.0, 0.0F);

			for (int i = 0; i < 5; i++) {
				System.out.println("PLAYTHROUGH measured: " + type + " alone, animals loaded at the trunk and at the branches: "
						+ onServer(level -> level.areEntitiesLoaded(ChunkPos.pack(0, 0)) + " " + level.areEntitiesLoaded(ChunkPos.pack(-1, -1))));
				context.waitTicks(40);
			}

			fly(0.5, FLOOR + 8.0, -24.0, 0.0F);
			context.waitTicks(20);

			for (int i = 0; i < 100; i++) {
				context.waitTick();
				server(level -> {
					List<Chicken> chickens = all(level, Chicken.class);
					long inside = chickens.stream().filter(Entity::isInWall).count();
					check(chickens.size() == count && inside == 0, inside + " of " + chickens.size() + " chickens are inside " + type);
					check(chickens.stream().allMatch(chicken -> chicken.getHealth() == chicken.getMaxHealth()), type + " hurts the chickens");
				});
			}

			int top = trunkTop();
			check(top >= 13, type + " only grew " + top + " blocks high");
		}
	}

	/** Logs and leaves that nothing connects to the ground. */
	private static int countLooseParts(ServerLevel level) {
		Set<BlockPos> loose = new HashSet<>();
		List<BlockPos> reached = new ArrayList<>();

		for (BlockPos pos : BlockPos.betweenClosed(-14, FLOOR, -14, 14, FLOOR + 45, 14)) {
			BlockState state = level.getBlockState(pos);

			if (SaplingerType.isTrunk(state) || state.is(BlockTags.LEAVES)) {
				(pos.getY() == FLOOR ? reached : loose).add(pos.immutable());
			}
		}

		for (int i = 0; i < reached.size(); i++) {
			BlockPos pos = reached.get(i);

			for (BlockPos near : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
				if (loose.remove(near)) {
					reached.add(near.immutable());
				}
			}
		}

		return loose.size();
	}

	/** Whether someone this tall can walk from here to the edge of the ground, up single steps, down small drops and through gates. */
	private static boolean canLeave(ServerLevel level, BlockPos start, int height) {
		List<BlockPos> reached = new ArrayList<>(List.of(start));

		for (int i = 0; i < reached.size(); i++) {
			BlockPos pos = reached.get(i);

			if (Math.max(Math.abs(pos.getX()), Math.abs(pos.getZ())) >= 12) {
				return true;
			}

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				for (int rise = 1; rise >= -3; rise--) {
					BlockPos next = pos.relative(direction).above(rise);
					int top = Math.max(pos.getY(), next.getY()) + height;
					boolean isFree = isSolid(level, next.below()) && !level.getBlockState(next.below()).is(BlockTags.FENCES) && !reached.contains(next);

					for (int y = next.getY(); y < top; y++) {
						isFree &= !isSolid(level, next.atY(y));
					}

					for (int y = pos.getY() + height; y < next.getY() + height; y++) {
						isFree &= !isSolid(level, pos.atY(y));
					}

					if (isFree) {
						reached.add(next);
					}
				}
			}
		}

		return false;
	}

	private static boolean isSolid(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return !state.is(BlockTags.FENCE_GATES) && !state.getCollisionShape(level, pos).isEmpty();
	}

	private void growUnderRoof() {
		for (SaplingerType type : SaplingerType.values()) {
			meetSaplinger(type, ground(type));
			command("fill -3 " + (FLOOR + 3) + " -3 3 " + (FLOOR + 3) + " 3 glass");
			use();
			context.waitTicks(3);
			check(treatsLeft() == 3, type + " took the treat under a roof");
			check(onServer(level -> all(level, Saplinger.class).size()) == 1, type + " is gone");

			if (type == SaplingerType.OAK) {
				photographWithHud("blocked-message");
			}

			context.waitTicks(30);
			check(trunkTop() == 0, type + " grew into the roof");
			check(onServer(level -> count(level, state -> state.is(Blocks.GLASS))) == 49, type + " broke the roof");
			command("fill -3 " + (FLOOR + 3) + " -3 3 " + (FLOOR + 3) + " 3 air");
			context.waitTicks(3);
			use();
			check(treatsLeft() == 2, type + " did not plant after the roof was gone");
		}
	}

	private void growThroughWeakPlants() {
		meetSaplinger(SaplingerType.OAK, Blocks.GRASS_BLOCK);
		command("fill -6 " + (FLOOR + 5) + " -6 6 " + (FLOOR + 6) + " 6 birch_leaves[persistent=true]");
		command("fill -6 " + FLOOR + " -6 6 " + FLOOR + " 6 short_grass");
		command("fill 1 " + FLOOR + " 0 3 " + FLOOR + " 3 poppy");
		use();
		check(treatsLeft() == 2, "Leaves or grass should not be in the way");
		context.waitTicks(100);
		check(trunkTop() >= 10, "It should grow through leaves");
	}

	/** Grows every kind among walls, chests and logs of other trees, and checks that not one of those changes. */
	private void leaveOtherBlocksAlone() {
		List<BlockState> obstacles = new ArrayList<>();
		List.of(Blocks.GLASS, Blocks.COBBLESTONE, Blocks.CHEST, Blocks.OAK_LOG, Blocks.BOOKSHELF, Blocks.OAK_FENCE, Blocks.TORCH).forEach(block -> obstacles.add(block.defaultBlockState()));
		obstacles.add(Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 8));
		int grown = 0;

		for (SaplingerType type : SaplingerType.values()) {
			for (int round = 0; round < 3; round++) {
				Block ground = ground(type) == Blocks.GRASS_BLOCK ? Blocks.DIRT : ground(type);
				meetSaplinger(type, ground);
				RandomSource random = RandomSource.create(type.ordinal() * 10L + round);
				int amount = 10 + round * 25;
				server(level -> {
					for (int i = 0; i < amount; i++) {
						BlockPos pos = new BlockPos(random.nextInt(15) - 7, FLOOR + random.nextInt(22), random.nextInt(15) - 7);

						if (level.isEmptyBlock(pos) && (Math.abs(pos.getX()) > 1 || Math.abs(pos.getZ()) > 2)) {
							BlockState obstacle = obstacles.get(random.nextInt(obstacles.size()));
							level.setBlock(pos, obstacle, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);

							// Snow and torches need something to stand on.
							if (pos.getY() > FLOOR && (obstacle.is(Blocks.SNOW) || obstacle.is(Blocks.TORCH))) {
								level.setBlock(pos.below(), Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
							}
						}
					}
				});
				Map<BlockPos, BlockState> before = solidBlocks();
				use();
				boolean planted = treatsLeft() == 2;
				grown += planted ? 1 : 0;
				placePlayer(0.5, -12.0, 0.0F, 0.0F);
				context.waitTicks(90);
				Map<BlockPos, BlockState> after = solidBlocks();
				before.forEach((pos, state) -> check(state.getBlock() == after.getOrDefault(pos, Blocks.AIR.defaultBlockState()).getBlock(),
						type + " replaced " + state + " at " + pos + " with " + after.get(pos)));
				check(planted || after.equals(before), type + " kept the treat back but changed something");
				check(!planted || after.size() > before.size() + 4, type + " took the treat but grew nothing");
			}
		}

		System.out.println("PLAYTHROUGH measured: " + grown + " of " + SaplingerType.values().length * 3 + " grew among other blocks");
	}

	private void leaveItemFramesAlone() {
		for (SaplingerType type : List.of(SaplingerType.OAK, SaplingerType.SPRUCE, SaplingerType.CRIMSON, SaplingerType.CHORUS)) {
			meetSaplinger(type, ground(type));
			int frames = onServer(level -> {
				int hung = 0;

				for (int turn = 0; turn < 8; turn++) {
					int x = Math.round((float) Math.sin(turn * Math.PI / 4.0) * 3.0F);
					int z = Math.round((float) Math.cos(turn * Math.PI / 4.0) * 3.0F);

					for (int y = 2; y < 14; y += 3) {
						BlockPos post = new BlockPos(x, FLOOR + y, z);
						level.setBlockAndUpdate(post, Blocks.STONE.defaultBlockState());

						for (Direction side : Direction.values()) {
							ItemFrame frame = new ItemFrame(level, post.relative(side), side);

							if (frame.survives() && level.addFreshEntity(frame)) {
								hung++;
							}
						}
					}
				}

				return hung;
			});
			check(frames > 100, "Only " + frames + " item frames");
			use();
			int left = treatsLeft();
			placePlayer(0.5, -12.0, 0.0F, 0.0F);
			// Item frames look whether they still hang every five seconds.
			context.waitTicks(200);
			int still = onServer(level -> all(level, ItemFrame.class).size());
			System.out.println("PLAYTHROUGH measured: " + type + " among " + frames + " item frames left " + left + " treats");
			check(still == frames, type + " knocked down " + (frames - still) + " item frames");
			check(onServer(level -> all(level, ItemEntity.class).isEmpty()), type + " dropped " + onServer(level -> all(level, ItemEntity.class).stream().map(ItemEntity::getItem).toList()));
		}
	}

	private void leaveNoHalfPlants() {
		for (SaplingerType type : List.of(SaplingerType.OAK, SaplingerType.DARK_OAK, SaplingerType.SPRUCE)) {
			meetSaplinger(type, Blocks.GRASS_BLOCK);
			server(level -> {
				for (BlockPos pos : BlockPos.betweenClosed(-7, FLOOR, -7, 7, FLOOR, 7)) {
					if (Math.abs(pos.getX()) + Math.abs(pos.getZ()) > 1) {
						DoublePlantBlock.placeAt(level, Blocks.LARGE_FERN.defaultBlockState(), pos.immutable(), Block.UPDATE_CLIENTS);
					}
				}
			});
			use();
			check(treatsLeft() == 2, "Ferns should not be in the way");
			placePlayer(0.5, -12.0, 0.0F, 0.0F);
			context.waitTicks(100);
			server(level -> {
				for (BlockPos pos : BlockPos.betweenClosed(-8, FLOOR, -8, 8, FLOOR + 1, 8)) {
					BlockState state = level.getBlockState(pos);

					if (state.is(Blocks.LARGE_FERN)) {
						boolean lower = state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER;
						check(level.getBlockState(lower ? pos.above() : pos.below()).is(Blocks.LARGE_FERN), "Half a fern at " + pos + " beside the " + type);
					}
				}
			});
		}
	}

	private void growChorusBesideChorus() {
		for (int distance = 2; distance <= 5; distance++) {
			meetSaplinger(SaplingerType.CHORUS, Blocks.END_STONE);
			use();
			placePlayer(0.5, -12.0, 0.0F, 0.0F);
			context.waitTicks(80);
			int first = onServer(level -> count(level, SaplingerType::isTrunk));
			int x = distance;
			clearEntities();
			server(level -> spawn(level, Saplingers.TYPES.get(SaplingerType.CHORUS), new Vec3(x + 0.5, FLOOR, 0.5), 180.0F).setNoAi(true));
			placePlayer(x + 0.5, -1.4, 0.0F, 28.0F);
			use();
			boolean planted = treatsLeft() == 1;
			placePlayer(0.5, -12.0, 0.0F, 0.0F);
			context.waitTicks(80);
			int both = onServer(level -> count(level, SaplingerType::isTrunk));
			context.waitTicks(60);
			int later = onServer(level -> count(level, SaplingerType::isTrunk));
			System.out.println("PLAYTHROUGH measured: chorus beside chorus at " + distance + (planted ? " planted, " : " refused, ") + first + " then " + both + " blocks");
			check(planted ? both > first : both == first, "Chorus went from " + first + " to " + both + " blocks");
			check(later == both && onServer(level -> all(level, ItemEntity.class).isEmpty()), "Chorus fell apart: " + both + " to " + later + " blocks");
		}
	}

	/** Leaves the game from the middle of the trunk of a tree that still grows. */
	private void standInGrowingTree() {
		meetSaplinger(SaplingerType.SPRUCE, Blocks.GRASS_BLOCK);
		use();
		check(treatsLeft() == 2, "It did not take the treat");
		server(level -> {
			player().setGameMode(GameType.CREATIVE);
			player().getAbilities().flying = true;
			player().onUpdateAbilities();
			player().teleportTo(0.5, FLOOR + 5.0, 0.5);
		});
		context.waitTicks(10);
		check(onServer(level -> GrowingPlant.isGrowing()), "The tree is already finished");
	}

	private void comeBackIntoTree() {
		context.waitTicks(20);
		check(trunkTop() >= 28, "The tree is only " + trunkTop() + " blocks high");
		check(onServer(level -> player().position().distanceTo(new Vec3(0.5, FLOOR + 5.0, 0.5))) < 1.0, "The player is somewhere else");
		check(!onServer(level -> player().isInWall()), "The player is inside the trunk");
	}

	private Map<BlockPos, BlockState> solidBlocks() {
		return onServer(level -> {
			Map<BlockPos, BlockState> blocks = new HashMap<>();

			for (BlockPos pos : BlockPos.betweenClosed(-15, FLOOR - 2, -15, 15, FLOOR + 45, 15)) {
				BlockState state = level.getBlockState(pos);

				// Nylium turns into netherrack by itself under a solid block.
				if (!GrowingPlant.canReplace(state) && !(state.getBlock() instanceof NyliumBlock) && !state.is(Blocks.NETHERRACK)) {
					blocks.put(pos.immutable(), state);
				}
			}

			return blocks;
		});
	}

	/** Leads a saplinger away, ties it to a fence, feeds it there and lets it go, all with real clicks. */
	private void leadSaplinger() {
		meetSaplinger(SaplingerType.OAK, Blocks.GRASS_BLOCK);
		server(level -> all(level, Saplinger.class).getFirst().setNoAi(false));
		hold(new ItemStack(Items.LEAD, 2));
		use();
		check(onServer(level -> all(level, Saplinger.class).getFirst().getLeashHolder() == player()), "It is not on the lead");
		check(treatsLeft() == 1, "The lead was not used");
		photographWithHud("saplinger-on-lead");
		// Backwards, to see it follow.
		placePlayer(0.5, -1.4, 0.0F, 12.0F);
		context.getInput().holdKey(options -> options.keyDown);
		film("saplinger-on-lead", 60, 1);
		context.getInput().releaseKey(options -> options.keyDown);
		context.waitTicks(30);
		double distance = onServer(level -> (double) all(level, Saplinger.class).getFirst().distanceTo(player()));
		check(distance < 7.0, "It stayed " + distance + " blocks behind");

		// It turns into a tree in the player's hands, and the lead comes back.
		server(level -> {
			Saplinger saplinger = all(level, Saplinger.class).getFirst();
			saplinger.setNoAi(true);
			saplinger.snapTo(0.5, FLOOR, 8.5, 180.0F, 0.0F);
		});
		placePlayer(0.5, 6.6, 0.0F, 28.0F);
		hold(new ItemStack(Items.CARROT, 3));
		use();
		check(treatsLeft() == 2 && isTurnedIntoTree(), "It should turn into a tree while the player holds the lead");
		check(leads() == 1, "The player has " + leads() + " leads");
		checkNobodySuffocates(80);

		// The same when it is tied to a fence. This tree reaches out of the arena, and its last leaves would decay and drop things.
		command("fill -15 " + FLOOR + " 16 15 " + (FLOOR + 29) + " 24 air");
		meetSaplinger(SaplingerType.OAK, Blocks.GRASS_BLOCK);
		hold(new ItemStack(Items.LEAD));
		use();
		check(leads() == 0 && onServer(level -> all(level, Saplinger.class).getFirst().getLeashHolder() == player()), "It is not on the lead");
		BlockPos fence = new BlockPos(3, FLOOR, 0);
		server(level -> level.setBlockAndUpdate(fence, Blocks.OAK_FENCE.defaultBlockState()));
		context.waitTicks(2);
		context.getInput().lookAt(fence);
		context.waitTicks(3);
		use();
		check(onServer(level -> all(level, Saplinger.class).getFirst().getLeashHolder() instanceof LeashFenceKnotEntity), "It is not tied to the fence");
		photograph("saplinger-tied");
		hold(new ItemStack(Items.CARROT, 3));
		context.getInput().lookAt(0.0F, 28.0F);
		context.waitTicks(3);
		use();
		check(treatsLeft() == 2 && isTurnedIntoTree(), "It should turn into a tree on a lead");
		check(leads() == 1, "The player has " + leads() + " leads after the fence");
		checkNobodySuffocates(80);
		check(onServer(level -> all(level, LeashFenceKnotEntity.class).isEmpty() && level.getBlockState(fence).is(Blocks.OAK_FENCE)), "The knot is still there, or the fence is not");
		String dropped = onServer(level -> all(level, ItemEntity.class).stream().map(item -> item.getItem() + " at " + item.position()).toList().toString());
		check(dropped.equals("[]"), "Something was dropped: " + dropped);

		// In creative the lead was free.
		meetSaplinger(SaplingerType.OAK, Blocks.GRASS_BLOCK);
		server(level -> {
			player().setGameMode(GameType.CREATIVE);
			all(level, Saplinger.class).getFirst().setLeashedTo(player(), true);
		});
		context.waitTicks(3);
		use();
		check(isTurnedIntoTree() && leads() == 0, "It gave a lead in creative");
	}

	private int leads() {
		return onServer(level -> player().getInventory().countItem(Items.LEAD));
	}

	private boolean isTurnedIntoTree() {
		return onServer(level -> all(level, Saplinger.class).isEmpty() && SaplingerType.isTrunk(level.getBlockState(player().blockPosition().relative(Direction.SOUTH, 2))));
	}

	/** The tree grows up out of even the smallest pen, and the fence stays. */
	private void feedInPen() {
		for (int size : new int[] {2, 1}) {
			meetSaplinger(SaplingerType.BIRCH, Blocks.GRASS_BLOCK);
			int edge = size;
			command("fill " + -edge + " " + FLOOR + " " + -edge + " " + edge + " " + FLOOR + " " + edge + " oak_fence");
			command("fill " + (1 - edge) + " " + FLOOR + " " + (1 - edge) + " " + (edge - 1) + " " + FLOOR + " " + (edge - 1) + " air");
			placePlayer(0.5, -1.4 - (size - 1), 0.0F, size == 1 ? 28.0F : 20.0F);
			context.waitTicks(3);
			use();
			check(treatsLeft() == 2, "Pen of " + size + ": " + treatsLeft() + " treats left");
			checkNobodySuffocates(80);
			placePlayer(0.5, -9.0, 0.0F, 0.0F);
			check(trunkTop() >= 14 && onServer(level -> !GrowingPlant.isGrowing()), "The tree in the pen of " + size + " is not right");
			int fences = onServer(level -> count(level, state -> state.is(Blocks.OAK_FENCE)));
			check(fences == edge * 8, "Only " + fences + " of " + edge * 8 + " fences are left");
		}
	}

	private void feedInBoat() {
		meetSaplinger(SaplingerType.OAK, Blocks.GRASS_BLOCK);
		server(level -> {
			Entity boat = spawn(level, EntityTypes.OAK_BOAT, new Vec3(0.5, FLOOR, 0.5), 180.0F);
			check(all(level, Saplinger.class).getFirst().startRiding(boat), "It did not get into the boat");
		});
		placePlayer(0.5, -1.4, 0.0F, 22.0F);
		use();
		check(treatsLeft() == 2, "It did not take the treat in the boat");
		checkNobodySuffocates(80);
		placePlayer(0.5, -9.0, 0.0F, 0.0F);
		check(onServer(level -> all(level, Saplinger.class).isEmpty() && all(level, AbstractBoat.class).stream().noneMatch(Entity::isVehicle) && !GrowingPlant.isGrowing()), "It is still in the boat");
	}

	private void spawnerLimit() {
		arena(Blocks.GRASS_BLOCK);
		command("fillbiome -15 " + (FLOOR - 4) + " -15 15 " + (FLOOR + 8) + " 15 minecraft:forest");
		server(level -> {
			for (int i = 0; i < 1500; i++) {
				// The player is far below, as when mining.
				SaplingerSpawner.spawnNear(level, new BlockPos(0, FLOOR - 120, 34));
			}
		});
		int count = onServer(level -> all(level, Saplinger.class).size());
		check(count > 0 && count <= 2, count + " saplingers spawned");
	}

	private void spawnInForests() {
		for (SaplingerType type : List.of(SaplingerType.OAK, SaplingerType.SPRUCE, SaplingerType.JUNGLE, SaplingerType.DARK_OAK, SaplingerType.CHERRY, SaplingerType.PALE_OAK, SaplingerType.POPLAR,
				SaplingerType.MANGROVE, SaplingerType.ACACIA, SaplingerType.COFFEE)) {
			String biome = switch (type) {
				case SPRUCE -> "taiga";
				case JUNGLE -> "jungle";
				case DARK_OAK -> "dark_forest";
				case CHERRY -> "cherry_grove";
				case PALE_OAK -> "pale_garden";
				case POPLAR -> "dappled_forest";
				case MANGROVE -> "mangrove_swamp";
				case ACACIA -> "windswept_savanna";
				case COFFEE -> "bamboo_jungle";
				default -> "forest";
			};
			arena(ground(type));
			command("fillbiome -15 " + (FLOOR - 4) + " -15 15 " + (FLOOR + 8) + " 15 minecraft:" + biome);
			Set<SaplingerType> found = EnumSet.noneOf(SaplingerType.class);

			// Several kinds share some of the forests.
			for (int round = 0; round < 30 && !found.contains(type); round++) {
				clearEntities();
				check(onServer(level -> {
					for (int i = 0; i < 400; i++) {
						if (SaplingerSpawner.spawnNear(level, new BlockPos(0, FLOOR, 34))) {
							return true;
						}
					}

					return false;
				}), "Nothing spawned in " + biome);
				found.add(onServer(level -> all(level, Saplinger.class).getFirst().sapling));
			}

			check(found.contains(type), "Only " + found + " saplingers spawned in " + biome);
			check(onServer(level -> found.stream().allMatch(other -> level.getBiome(new BlockPos(0, FLOOR, 0)).is(other.biomes))), "Some of " + found + " don't belong to " + biome);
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
					AABB around = new AABB(player().blockPosition()).inflate(64.0);
					// The other kind could take all the places there are.
					there.getEntitiesOfClass(Saplinger.class, around, saplinger -> saplinger.sapling != type).forEach(Entity::discard);
					SaplingerSpawner.spawnNear(there, player().blockPosition());
					return there.getEntitiesOfClass(Saplinger.class, around).stream()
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

	// Obsidian

	private static final BlockPos OBSIDIAN = new BlockPos(0, FLOOR, 2);

	private void placeObsidian() {
		server(level -> level.setBlockAndUpdate(OBSIDIAN, Blocks.OBSIDIAN.defaultBlockState()));
		placePlayer(0.5, 0.0, 0.0F, 27.0F);
	}

	private int chips() {
		return onServer(level -> {
			int chips = player().getInventory().countItem(Obsidian.CHIP);

			for (ItemEntity item : all(level, ItemEntity.class)) {
				check(item.getItem().is(Obsidian.CHIP), "Dropped " + item.getItem());
				chips += item.getItem().getCount();
			}

			return chips;
		});
	}

	/** Holds the button until the block is gone, for several blocks. */
	private void chipObsidian() {
		arena(Blocks.GRASS_BLOCK);
		// The block behind must not lose anything.
		server(level -> level.setBlockAndUpdate(OBSIDIAN.south(), Blocks.OBSIDIAN.defaultBlockState()));
		hold(new ItemStack(Obsidian.CHIPPER));
		int total = 0;

		for (int i = 0; i < 6; i++) {
			placeObsidian();
			context.getInput().holdKey(options -> options.keyUse);

			if (i == 0) {
				film("chipping", 110, 1, level -> level.getBlockState(OBSIDIAN).isAir());
			}

			waitUntil(level -> level.getBlockState(OBSIDIAN).isAir(), 140, "The obsidian is still there");
			context.getInput().releaseKey(options -> options.keyUse);
			context.waitTicks(3);
			int now = chips();
			System.out.println("PLAYTHROUGH measured: obsidian " + i + " gave " + (now - total) + " chips");
			check(now - total >= 9 && now - total <= 12, "Got " + (now - total) + " chips");
			total = now;
		}

		int uses = onServer(level -> player().getMainHandItem().getDamageValue());
		check(uses >= total && uses <= total + 1, total + " chips took " + uses + " uses");
		check(onServer(level -> ChippedObsidianBlock.chipsTaken(level.getBlockState(OBSIDIAN.south()))) <= 1, "Chipped the block behind");
		// Other blocks are left alone.
		server(level -> level.setBlockAndUpdate(OBSIDIAN, Blocks.STONE.defaultBlockState()));
		use();
		context.waitTicks(10);
		check(onServer(level -> level.getBlockState(OBSIDIAN).is(Blocks.STONE)), "It should only chip obsidian");
	}

	private void chipFromBehind() {
		arena(Blocks.GRASS_BLOCK);
		hold(new ItemStack(Obsidian.CHIPPER));
		placeObsidian();
		placePlayer(1.7, 0.4, 28.0F, 24.0F);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(3);
		context.getInput().holdKey(options -> options.keyUse);
		film("chipping-from-behind", 50, 1);
		context.getInput().releaseKey(options -> options.keyUse);
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		check(chips() >= 4, "Only " + chips() + " chips");
	}

	private void photographStages() {
		arena(Blocks.GRASS_BLOCK);
		server(level -> {
			for (int i = 0; i < 12; i++) {
				BlockState state = i == 0 ? Blocks.OBSIDIAN.defaultBlockState() : Obsidian.CHIPPED_OBSIDIAN.defaultBlockState().setValue(ChippedObsidianBlock.CHIPS, i);
				level.setBlockAndUpdate(new BlockPos(5 - i % 6 * 2, FLOOR, 5 - i / 6 * 2), state);
			}
		});
		fly(0.5, FLOOR + 2.2, -1.6, 32.0F);
		photograph("chipped-stages");
	}

	/** Between two chips the click must not go to the other hand. */
	private void chipWithFullHands() {
		for (Item other : List.of(Items.TORCH, Items.SHIELD, Items.COBBLESTONE)) {
			arena(Blocks.GRASS_BLOCK);
			hold(new ItemStack(Obsidian.CHIPPER));
			server(level -> player().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(other)));
			placeObsidian();
			context.getInput().holdKey(options -> options.keyUse);

			for (int i = 0; i < 40; i++) {
				context.waitTick();
				check(!onServer(level -> player().isUsingItem()) && !context.computeOnClient(client -> client.player.isUsingItem()), "The " + other + " was used");
			}

			context.getInput().releaseKey(options -> options.keyUse);
			context.waitTicks(3);
			check(chips() == 5 || chips() == 6, chips() + " chips with " + other + " in the other hand");
			check(onServer(level -> player().getOffhandItem().is(other)), "The " + other + " is gone");
		}
	}

	private List<ObsidianShuriken> shuriken(ServerLevel level) {
		return all(level, ObsidianShuriken.class);
	}

	private void throwShuriken() {
		arena(Blocks.GRASS_BLOCK);
		command("fill -4 " + FLOOR + " 9 4 " + (FLOOR + 5) + " 9 spruce_planks");
		boolean stuck = false;

		// One in four breaks, so throw until one stays.
		for (int i = 0; i < 20 && !stuck; i++) {
			placePlayer(0.5, 0.0, 0.0F, -2.0F);
			hold(new ItemStack(Obsidian.SHURIKEN, 3));
			context.waitTicks(10);
			context.getInput().pressKey(options -> options.keyUse);
			film("throwing", 30, 1);
			check(treatsLeft() == 2, "One should be thrown");
			stuck = onServer(level -> shuriken(level).size() == 1 && shuriken(level).getFirst().isStuck());
			check(stuck || onServer(level -> shuriken(level).isEmpty()), "It should stick in the wall or break");
		}

		check(stuck, "Every single one broke");
		check(onServer(level -> all(level, ItemEntity.class).isEmpty()), "A broken one should leave nothing");
		Vec3 spot = onServer(level -> shuriken(level).getFirst().position());
		fly(spot.x - 0.9, spot.y - 1.2, spot.z - 1.5, 10.0F);
		context.getInput().lookAt(-28.0F, 14.0F);
		photograph("shuriken-in-wall");
		server(level -> player().setGameMode(GameType.SURVIVAL));
		placePlayer(spot.x, 8.4, 0.0F, 0.0F);
		context.waitTicks(10);
		check(treatsLeft() == 3, "It should be picked up again: " + treatsLeft());
		check(onServer(level -> shuriken(level).isEmpty()), "It is still in the wall");

		placePlayer(0.5, 0.0, 0.0F, -2.0F);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		context.waitTicks(12);
		context.getInput().pressKey(options -> options.keyUse);
		film("throwing-from-front", 8, 6);
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));

		// Holding the button throws one every one and a half seconds.
		hold(new ItemStack(Obsidian.SHURIKEN, 3));
		context.waitTicks(35);
		context.getInput().holdKeyFor(options -> options.keyUse, 45);
		check(treatsLeft() == 1, "Threw the wrong number: " + treatsLeft() + " left");
	}

	/** Crosses the view from the side, at its real speed but with more pictures per tick. */
	private void filmShurikenFlight() {
		arena(Blocks.GRASS_BLOCK);
		command("fill -5 " + FLOOR + " 2 -5 " + (FLOOR + 4) + " 6 spruce_planks");
		placePlayer(0.5, 0.0, 0.0F, 0.0F);
		context.getInput().pressKey(InputConstants.KEY_F1);
		server(level -> {
			ObsidianShuriken shuriken = new ObsidianShuriken(level, player(), new ItemStack(Obsidian.SHURIKEN), null);
			shuriken.setPos(5.5, FLOOR + 1.6, 3.6);
			shuriken.shoot(-1.0, 0.03, 0.0, 1.6F, 0.0F);
			level.addFreshEntity(shuriken);
		});
		film("shuriken-slow-motion", 11, 8);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	private void filmShurikenBreaking() {
		boolean broken = false;

		for (int i = 0; i < 30 && !broken; i++) {
			arena(Blocks.GRASS_BLOCK);
			command("fill -2 " + FLOOR + " 1 -2 " + (FLOOR + 4) + " 6 spruce_planks");
			placePlayer(0.5, 0.0, 0.0F, 0.0F);
			context.getInput().lookAt(12.0F, 0.0F);
			server(level -> {
				ObsidianShuriken shuriken = new ObsidianShuriken(level, player(), new ItemStack(Obsidian.SHURIKEN), null);
				shuriken.setPos(4.5, FLOOR + 1.6, 3.4);
				shuriken.shoot(-1.0, 0.03, 0.0, 1.6F, 0.0F);
				level.addFreshEntity(shuriken);
			});
			context.getInput().pressKey(InputConstants.KEY_F1);
			film("shuriken-breaks", 18, 4);
			context.getInput().pressKey(InputConstants.KEY_F1);
			broken = onServer(level -> shuriken(level).isEmpty());
		}

		check(broken, "None of 30 broke");
		check(onServer(level -> all(level, ItemEntity.class).isEmpty()), "It should leave nothing");
	}

	private int countBlocks(Block block) {
		return onServer(level -> (int) BlockPos.betweenClosedStream(-15, FLOOR, -15, 15, FLOOR + 14, 15).filter(pos -> level.getBlockState(pos).is(block)).count());
	}

	/** What the player sees should be where it really is. */
	private void checkShurikenOnClient() {
		context.waitTicks(3);
		List<Vec3> real = onServer(level -> shuriken(level).stream().map(Entity::position).toList());
		List<Vec3> seen = context.computeOnClient(client -> client.level.getEntitiesOfClass(ObsidianShuriken.class, new AABB(-20.0, FLOOR - 5, -20.0, 20.0, FLOOR + 20, 20.0)).stream().map(Entity::position).toList());
		check(real.size() == seen.size() && real.stream().allMatch(spot -> seen.stream().anyMatch(other -> other.distanceTo(spot) < 0.3)), "They are at " + real + ", and the player sees them at " + seen);
	}

	/** At somebody behind it. */
	private void throwThroughWindow() {
		arena(Blocks.GRASS_BLOCK);
		command("fill -4 " + FLOOR + " 6 4 " + (FLOOR + 4) + " 6 oak_planks");
		command("fill -1 " + (FLOOR + 1) + " 6 1 " + (FLOOR + 2) + " 6 glass_pane[east=true,west=true]");
		server(level -> {
			IronGolem golem = spawn(level, EntityTypes.IRON_GOLEM, new Vec3(0.5, FLOOR, 9.5), 180.0F);
			golem.setNoAi(true);
		});
		placePlayer(0.5, 0.0, 0.0F, -2.0F);
		hold(new ItemStack(Obsidian.SHURIKEN, 3));
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyUse);
		film("shuriken-through-a-window", 40, 1);
		check(countBlocks(Blocks.GLASS_PANE) == 5, countBlocks(Blocks.GLASS_PANE) + " of 6 panes are left");
		float lost = onServer(level -> all(level, IronGolem.class).getFirst().getMaxHealth() - all(level, IronGolem.class).getFirst().getHealth());
		check(lost == ObsidianShuriken.DAMAGE, "Behind the window it did " + lost + " damage");
		checkShurikenOnClient();
	}

	/** Three blocks of glass one after another. */
	private void filmShurikenAndGlass() {
		arena(Blocks.GRASS_BLOCK);
		command("fill -5 " + FLOOR + " 2 -5 " + (FLOOR + 4) + " 6 spruce_planks");

		for (int x : new int[] {-2, 0, 2}) {
			command("fill " + x + " " + FLOOR + " 2 " + x + " " + (FLOOR + 2) + " 5 " + (x == 0 ? "light_blue_stained_glass" : "glass"));
		}

		placePlayer(0.5, -1.0, 0.0F, 5.0F);
		context.getInput().pressKey(InputConstants.KEY_F1);
		server(level -> {
			ObsidianShuriken shuriken = new ObsidianShuriken(level, player(), new ItemStack(Obsidian.SHURIKEN), null);
			shuriken.setPos(5.5, FLOOR + 1.8, 2.5);
			shuriken.shoot(-1.0, 0.12, 0.0, ObsidianShurikenItem.SPEED, 0.0F);
			level.addFreshEntity(shuriken);
		});
		film("shuriken-breaks-glass-slowly", 24, 5);
		context.getInput().pressKey(InputConstants.KEY_F1);
		int left = onServer(level -> (int) BlockPos.betweenClosedStream(-15, FLOOR, -15, 15, FLOOR + 14, 15).filter(pos -> level.getBlockState(pos).is(ObsidianShuriken.BREAKS)).count());
		check(left == 33, left + " of 36 blocks of glass are left");
		checkShurikenOnClient();
	}

	/** The game of the player doesn't know yet whether the glass will break. */
	private void watchShurikenAtGlass() {
		arena(Blocks.GRASS_BLOCK);

		for (int z : new int[] {4, 6, 8}) {
			command("fill -2 " + FLOOR + " " + z + " 2 " + (FLOOR + 4) + " " + z + " glass");
		}

		placePlayer(0.5, 0.0, 0.0F, -8.0F);
		int stopped = 0;

		for (int i = 0; i < 3; i++) {
			hold(new ItemStack(Obsidian.SHURIKEN, 3));
			context.getInput().lookAt(-10.0F + 10.0F * i, -8.0F);
			context.waitTicks(32);
			server(level -> shuriken(level).forEach(Entity::discard));
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyUse);

			for (int tick = 0; tick < 16; tick++) {
				context.waitTick();
				boolean flies = onServer(level -> shuriken(level).stream().anyMatch(shuriken -> !shuriken.isStuck()));
				boolean stands = context.computeOnClient(client -> client.level.getEntitiesOfClass(ObsidianShuriken.class, new AABB(-20.0, FLOOR - 5, -20.0, 20.0, FLOOR + 20, 20.0)).stream().anyMatch(ObsidianShuriken::isStuck));
				stopped += flies && stands ? 1 : 0;
			}
		}

		System.out.println("PLAYTHROUGH measured: in " + stopped + " ticks a shuriken stood still on the screen although it flew");
		check(countBlocks(Blocks.GLASS) <= 75 - 6, countBlocks(Blocks.GLASS) + " of 75 blocks of glass are left");
		check(stopped <= 3, "On the screen they stood still for " + stopped + " ticks");
	}

	/** Rows of them on the ground, each at its own angle. */
	private void scatterShuriken(double fromX, double toX, double fromZ, double toZ) {
		server(level -> {
			for (double x = fromX; x <= toX; x += 0.8) {
				for (double z = fromZ; z <= toZ; z += 0.8) {
					// One in four breaks.
					for (int i = 0; i < 2; i++) {
						ObsidianShuriken shuriken = new ObsidianShuriken(level, player(), new ItemStack(Obsidian.SHURIKEN), null);
						shuriken.setPos(x + level.getRandom().nextDouble() * 0.3, FLOOR + 1.5, z + level.getRandom().nextDouble() * 0.3);
						shuriken.shoot(level.getRandom().nextDouble() - 0.5, -2.0, level.getRandom().nextDouble() - 0.5, 1.0F, 0.0F);
						level.addFreshEntity(shuriken);
					}
				}
			}
		});
		context.waitTicks(20);
		check(onServer(level -> !shuriken(level).isEmpty() && shuriken(level).stream().allMatch(ObsidianShuriken::isStuck)), "They do not lie there");
	}

	private void walkOverShuriken() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, -6.0, 0.0F, 12.0F);
		hold(ItemStack.EMPTY);
		scatterShuriken(-1.5, 2.5, 0.0, 4.5);
		int lying = onServer(level -> shuriken(level).size());
		server(level -> {
			Husk husk = spawn(level, EntityTypes.HUSK, new Vec3(0.5, FLOOR, 9.0), 180.0F);
			husk.setPersistenceRequired();
			husk.setTarget(player());
		});
		film("husk-walks-over-shuriken", 110, 1);
		float lost = onServer(level -> all(level, Husk.class).stream().findFirst().map(husk -> husk.getMaxHealth() - husk.getHealth()).orElse(20.0F));
		System.out.println("PLAYTHROUGH measured: the husk lost " + lost + " health on its way");
		check(lost >= 3.0F, "It only lost " + lost);
		check(onServer(level -> shuriken(level).size()) == lying, "They should stay there");
		check(onServer(level -> all(level, Husk.class).stream().allMatch(husk -> husk.getLastHurtByMob() == null)), "It blames the player");
		clearEntities();
	}

	/** Walking costs a heart, and sneaking does not. Both pick it up. */
	private void stepOnOwnShuriken() {
		for (boolean sneaks : new boolean[] {false, true}) {
			arena(Blocks.GRASS_BLOCK);
			server(level -> {
				player().setGameMode(GameType.SURVIVAL);
				player().getInventory().clearContent();
				player().setHealth(player().getMaxHealth());
				player().getFoodData().setFoodLevel(10);
			});
			placePlayer(0.5, -3.0, 0.0F, 35.0F);
			server(level -> {
				for (int i = 0; i < 12; i++) {
					ObsidianShuriken shuriken = new ObsidianShuriken(level, player(), new ItemStack(Obsidian.SHURIKEN), null);
					shuriken.setPos(0.5, FLOOR + 1.0, 1.0);
					shuriken.shoot(0.0, -1.0, 0.0, 1.0F, 0.0F);
					level.addFreshEntity(shuriken);
				}
			});
			context.waitTicks(15);
			server(level -> shuriken(level).stream().skip(1).toList().forEach(Entity::discard));
			check(onServer(level -> shuriken(level).size()) == 1, "All of them broke");

			if (sneaks) {
				context.getInput().holdKey(options -> options.keyShift);
				context.waitTicks(3);
			}

			context.getInput().holdKey(options -> options.keyUp);
			film(sneaks ? "sneaking-to-a-shuriken" : "stepping-on-a-shuriken", sneaks ? 70 : 30, 1);
			context.getInput().releaseKey(options -> options.keyUp);

			if (sneaks) {
				context.getInput().releaseKey(options -> options.keyShift);
			}

			float health = onServer(level -> player().getHealth());
			check(health == (sneaks ? 20.0F : 20.0F - ObsidianShuriken.STEP_DAMAGE), "The player has " + health + " health" + (sneaks ? " after sneaking" : ""));
			check(onServer(level -> shuriken(level).isEmpty() && player().getInventory().countItem(Obsidian.SHURIKEN) == 1), "It was not picked up");
		}
	}

	private void cutVines() {
		arena(Blocks.GRASS_BLOCK);
		// Or some could grow back while this counts them.
		command("gamerule spread_vines false");
		command("fill -3 " + (FLOOR + 6) + " 5 3 " + (FLOOR + 8) + " 11 jungle_leaves[persistent=true]");
		command("fill 0 " + FLOOR + " 8 0 " + (FLOOR + 7) + " 8 jungle_log");
		command("fill 0 " + FLOOR + " 7 0 " + (FLOOR + 5) + " 7 vine[south=true]");
		command("fill -1 " + FLOOR + " 8 -1 " + (FLOOR + 5) + " 8 vine[east=true]");

		// These hang from the edge of the leaves.
		for (int y = FLOOR + 7; y >= FLOOR + 2; y--) {
			command("setblock 2 " + y + " 4 vine[south=true]");
			command("setblock -2 " + y + " 4 vine[south=true]");
		}

		int before = countBlocks(Blocks.VINE);
		check(before == 24, "There are only " + before + " vines");
		int logs = countBlocks(Blocks.JUNGLE_LOG);
		placePlayer(0.5, 0.0, 0.0F, -20.0F);
		hold(new ItemStack(Obsidian.SHURIKEN, 3));
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyUse);
		film("shuriken-cuts-vines", 40, 1);
		int left = countBlocks(Blocks.VINE);
		int items = onServer(level -> all(level, ItemEntity.class).stream().map(ItemEntity::getItem).filter(stack -> stack.is(Items.VINE)).mapToInt(ItemStack::getCount).sum());
		check(left < 22 && left >= 19 && items == before - left && countBlocks(Blocks.JUNGLE_LOG) == logs, left + " vines are left, and " + items + " dropped");
		checkShurikenOnClient();
		// And one that hangs, after the cooldown.
		context.waitTicks(20);
		context.getInput().lookAt(-24.0F, -36.0F);
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyUse);
		film("shuriken-cuts-hanging-vines", 40, 1);
		check(countBlocks(Blocks.VINE) < left, "It did not cut the hanging ones");
		command("gamerule spread_vines true");
		photograph("shuriken-vines-afterwards");
	}

	private float healthLostTo(Consumer<ServerLevel> attack) {
		clearEntities();
		server(level -> spawn(level, EntityTypes.IRON_GOLEM, new Vec3(0.5, FLOOR, 6.5), 180.0F).setNoAi(true));
		context.waitTicks(3);
		server(attack);
		context.waitTicks(12);
		return onServer(level -> {
			IronGolem golem = all(level, IronGolem.class).getFirst();
			return golem.getMaxHealth() - golem.getHealth();
		});
	}

	/** An arrow from a fully drawn bow. */
	private AbstractArrow arrow(ServerLevel level, ItemStack bow) {
		Arrow arrow = new Arrow(level, player(), new ItemStack(Items.ARROW), bow);
		arrow.shoot(0.0, 0.0, 1.0, 3.0F, 0.0F);
		return arrow;
	}

	private AbstractArrow shurikenFrom(ServerLevel level, ItemStack pouch, float speed) {
		ObsidianShuriken shuriken = new ObsidianShuriken(level, player(), new ItemStack(Obsidian.SHURIKEN), pouch);
		shuriken.shoot(0.0, 0.1, 1.0, speed, 0.0F);
		return shuriken;
	}

	private void shurikenDamage() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 0.0F);
		float arrow = healthLostTo(level -> level.addFreshEntity(arrow(level, new ItemStack(Items.BOW))));

		for (float speed : new float[] {0.8F, ObsidianShurikenItem.SPEED, 2.5F}) {
			float shuriken = healthLostTo(level -> level.addFreshEntity(shurikenFrom(level, null, speed)));
			System.out.println("PLAYTHROUGH measured: arrow " + arrow + ", shuriken at speed " + speed + " " + shuriken);
			check(arrow == 6.0F && shuriken == ObsidianShuriken.DAMAGE && shuriken == arrow + 1.0F, "Arrow did " + arrow + ", shuriken " + shuriken);
			check(onServer(level -> all(level, IronGolem.class).getFirst().getArrowCount() == 0), "An arrow is stuck in it");
		}

		clearEntities();
		server(level -> spawn(level, EntityTypes.ZOMBIE, new Vec3(0.5, FLOOR, 6.5), 180.0F).setNoAi(true));
		placePlayer(0.5, 0.0, 0.0F, 4.0F);
		hold(new ItemStack(Obsidian.SHURIKEN, 3));
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUse);
		film("shuriken-hits", 90, 1);
		context.getInput().releaseKey(options -> options.keyUse);
		check(onServer(level -> all(level, Zombie.class).stream().noneMatch(Zombie::isAlive)), "The zombie survived");
	}

	/** How far it gets before it is as low as the feet of the player. The ground ends long before that. */
	private double range(Runnable shot) {
		AABB sky = new AABB(-20.0, FLOOR - 30.0, -5.0, 20.0, FLOOR + 40.0, 120.0);
		server(level -> level.getEntitiesOfClass(AbstractArrow.class, sky).forEach(Entity::discard));
		shot.run();
		Vec3 last = null;

		for (int i = 0; i < 100; i++) {
			Vec3 pos = onServer(level -> level.getEntitiesOfClass(AbstractArrow.class, sky).stream().findFirst().map(Entity::position).orElse(null));
			check(pos != null, "It is gone after " + last);

			if (pos.y <= FLOOR) {
				check(last != null, "It started too low");
				return last.lerp(pos, (last.y - FLOOR) / (last.y - pos.y)).z;
			}

			last = pos;
			context.waitTick();
		}

		throw new AssertionError("It is still in the air at " + last);
	}

	/** Nobody has to draw a shuriken, so it doesn't get as far as an arrow. */
	private void shurikenRange() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, -5.0F);
		hold(new ItemStack(Obsidian.SHURIKEN, 3));
		context.waitTicks(40);
		double shuriken = range(this::use);
		double arrow = range(() -> server(level -> {
			Arrow shot = new Arrow(level, player(), new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
			shot.shootFromRotation(player(), -5.0F, 0.0F, 0.0F, 3.0F, 0.0F);
			level.addFreshEntity(shot);
		}));
		System.out.println("PLAYTHROUGH measured: a shuriken flies " + shuriken + " blocks, an arrow " + arrow);
		check(shuriken > arrow * 0.38 && shuriken < arrow * 0.6, "A shuriken flies " + shuriken + " blocks, an arrow " + arrow);
	}

	/** Those that don't break lie at the feet of whoever they hit. */
	private void pickUpAfterHit() {
		arena(Blocks.GRASS_BLOCK);
		boolean left = false;

		for (int i = 0; i < 20 && !left; i++) {
			healthLostTo(level -> level.addFreshEntity(shurikenFrom(level, null, 2.0F)));
			context.waitTicks(10);
			left = onServer(level -> !shuriken(level).isEmpty());
		}

		check(left, "Every single one broke");
		Vec3 spot = onServer(level -> shuriken(level).getFirst().position());
		check(spot.y < FLOOR + 0.6 && spot.distanceTo(new Vec3(0.5, FLOOR, 6.5)) < 3.0, "It should lie at the feet of the golem, not at " + spot);
		float health = onServer(level -> all(level, IronGolem.class).getFirst().getHealth());
		check(health == 100.0F - ObsidianShuriken.DAMAGE, "It hurt twice: " + health);
		server(level -> all(level, IronGolem.class).forEach(Entity::discard));
		hold(ItemStack.EMPTY);
		placePlayer(spot.x, spot.z, 0.0F, 30.0F);
		context.waitTicks(10);
		check(onServer(level -> player().getInventory().countItem(Obsidian.SHURIKEN)) == 1, "It should be picked up");
	}

	/** With a raised shield, and then without. */
	private void blockShuriken() {
		for (boolean shield : new boolean[] {true, false}) {
			arena(Blocks.GRASS_BLOCK);
			placePlayer(0.5, 0.0, 0.0F, 0.0F);
			hold(shield ? new ItemStack(Items.SHIELD) : ItemStack.EMPTY);
			context.waitTicks(5);
			context.getInput().holdKey(options -> options.keyUse);
			context.waitTicks(15);
			float before = onServer(level -> player().getHealth());
			server(level -> {
				IronGolem golem = spawn(level, EntityTypes.IRON_GOLEM, new Vec3(0.5, FLOOR, 9.5), 180.0F);
				golem.setNoAi(true);
				ObsidianShuriken shuriken = new ObsidianShuriken(level, golem, new ItemStack(Obsidian.SHURIKEN), null);
				shuriken.setPos(0.5, FLOOR + 1.3, 6.0);
				shuriken.shoot(0.0, 0.0, -1.0, ObsidianShurikenItem.SPEED, 0.0F);
				level.addFreshEntity(shuriken);
			});
			context.waitTicks(10);
			context.getInput().releaseKey(options -> options.keyUse);
			float lost = before - onServer(level -> player().getHealth());
			check(lost == (shield ? 0.0F : ObsidianShuriken.DAMAGE), "Lost " + lost + (shield ? " behind a shield" : " without a shield"));
			server(level -> player().setHealth(player().getMaxHealth()));
		}
	}

	/** The click between two throws should not raise the shield. */
	private void throwBesideShield() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 0.0F);
		hold(pouch(16));
		server(level -> player().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD)));
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUse);

		for (int i = 0; i < 45; i++) {
			context.waitTick();
			check(!onServer(level -> player().isUsingItem()), "The shield went up after " + i + " ticks");
		}

		context.getInput().releaseKey(options -> options.keyUse);
		server(level -> player().setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY));
		check(inPouch() == 14, inPouch() + " left in the pouch");
		context.waitTicks(20);
	}

	private void creativeShuriken() {
		arena(Blocks.GRASS_BLOCK);
		command("fill -4 " + FLOOR + " 5 4 " + (FLOOR + 5) + " 5 spruce_planks");
		hold(new ItemStack(Obsidian.SHURIKEN, 2));
		server(level -> player().setGameMode(GameType.CREATIVE));
		placePlayer(0.5, 0.0, 0.0F, 0.0F);
		use();
		context.waitTicks(10);
		check(treatsLeft() == 2, "Creative throws should be free");
		server(level -> player().setGameMode(GameType.SURVIVAL));
		placePlayer(0.5, 4.4, 0.0F, 0.0F);
		context.waitTicks(10);
		check(treatsLeft() == 2, "A creative shuriken can't be picked up in survival");
	}

	/** They stay much longer than an arrow, until everybody is far away. */
	private void leaveShuriken() {
		arena(Blocks.GRASS_BLOCK);
		command("fill -4 " + FLOOR + " 9 4 " + (FLOOR + 5) + " 9 spruce_planks");
		fly(0.5, FLOOR + 8.0, 0.5, 40.0F);
		server(level -> {
			for (int i = 0; i < 12; i++) {
				for (AbstractArrow flying : List.of(new ObsidianShuriken(level, player(), new ItemStack(Obsidian.SHURIKEN), null), new Arrow(level, player(), new ItemStack(Items.ARROW), null))) {
					flying.setPos(i * 0.6 - 3.0, FLOOR + 1.6, 5.0);
					flying.shoot(0.0, 0.0, 1.0, 1.6F, 0.0F);
					level.addFreshEntity(flying);
				}
			}
		});
		context.waitTicks(30);
		int count = onServer(level -> shuriken(level).size());
		check(count > 0 && onServer(level -> shuriken(level).stream().allMatch(ObsidianShuriken::isStuck)), count + " are in the wall");
		check(onServer(level -> all(level, Arrow.class).size()) == 12, "There should be 12 arrows in the wall");
		context.waitTicks(1300);
		check(onServer(level -> all(level, Arrow.class).isEmpty()), "The arrows should be gone after a minute");
		check(onServer(level -> shuriken(level).size()) == count, "Only " + onServer(level -> shuriken(level).size()) + " of " + count + " shuriken stayed");
		// As the game does from time to time.
		check(onServer(level -> level.getServer().saveEverything(false, true, true)), "The game did not save");
		context.waitTicks(20);
		check(onServer(level -> shuriken(level).size()) == count, "Saving took shuriken away");

		// Near enough to keep the place loaded.
		fly(50.5, FLOOR + 8.0, 0.5, 40.0F);
		context.waitTicks(100);
		fly(0.5, FLOOR + 8.0, 0.5, 40.0F);
		context.waitTicks(20);
		check(onServer(level -> shuriken(level).size()) == count, "Shuriken were gone after a short walk");

		fly(1500.0, FLOOR + 20.0, 1500.0, 0.0F);
		int ticks = 0;

		while (onServer(level -> level.areEntitiesLoaded(ChunkPos.pack(0, 0))) && ticks < 1000) {
			context.waitTick();
			ticks++;
		}

		fly(0.5, FLOOR + 8.0, 0.5, 40.0F);

		for (int i = 0; i < 200 && !onServer(level -> level.areEntitiesLoaded(ChunkPos.pack(0, 0))); i++) {
			context.waitTick();
		}

		context.waitTicks(20);
		System.out.println("PLAYTHROUGH measured: " + count + " shuriken stayed for more than a minute, their place was unloaded after " + ticks + " ticks, and then there were "
				+ onServer(level -> shuriken(level).size()));
		check(ticks < 1000, "The place was never unloaded");
		check(onServer(level -> shuriken(level).isEmpty()), "The shuriken came back");
	}

	private static ItemStack pouch(int shuriken) {
		ItemStack pouch = new ItemStack(Obsidian.SHURIKEN_POUCH);

		if (shuriken > 0) {
			pouch.set(Obsidian.POUCH_SHURIKEN, shuriken);
		}

		return pouch;
	}

	private static ItemStack enchanted(ServerLevel level, ItemStack stack, ResourceKey<Enchantment> enchantment, int power) {
		if (power > 0) {
			stack.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), power);
		}

		return stack;
	}

	/** Clicks on a slot with the real mouse. */
	private void click(int slot, int button) {
		context.getInput().setCursorPos(slotPosition(slot)[0], slotPosition(slot)[1]);
		context.waitTick();
		context.getInput().pressMouse(button == 0 ? InputConstants.MOUSE_BUTTON_LEFT : InputConstants.MOUSE_BUTTON_RIGHT);
		context.waitTicks(2);
	}

	private double[] slotPosition(int index) {
		return context.computeOnClient(client -> {
			Slot slot = client.player.containerMenu.getSlot(index);
			int height = client.player.containerMenu instanceof ChestMenu chest ? 114 + chest.getRowCount() * 18 : 166;
			return screenPosition(client, height, slot.x + 8, slot.y + 8);
		});
	}

	private static double[] screenPosition(Minecraft client, int height, int x, int y) {
		int left = (client.getWindow().getGuiScaledWidth() - 176) / 2;
		int top = (client.getWindow().getGuiScaledHeight() - height) / 2;
		int scale = client.getWindow().getGuiScale();
		return new double[] {(left + x + 0.5) * scale, (top + y + 0.5) * scale};
	}

	private ItemStack inSlot(int slot) {
		return onServer(level -> player().containerMenu.getSlot(slot).getItem().copy());
	}

	private ItemStack carried() {
		return onServer(level -> player().containerMenu.getCarried().copy());
	}

	/** Like a bundle, in a chest, and with real clicks. */
	private void fillPouch() {
		arena(Blocks.GRASS_BLOCK);
		SimpleContainer chest = new SimpleContainer(9);
		server(level -> {
			chest.setItem(0, pouch(0));

			for (int i = 1; i <= 6; i++) {
				chest.setItem(i, new ItemStack(Obsidian.SHURIKEN, 3));
			}

			chest.setItem(7, new ItemStack(Items.ARROW, 5));
			player().openMenu(new SimpleMenuProvider((id, inventory, user) -> new ChestMenu(net.minecraft.world.inventory.MenuType.GENERIC_9x1, id, inventory, chest, 1), Component.literal("Test chest")));
		});
		context.waitTicks(5);

		// Shuriken dropped on the pouch go in.
		click(1, 0);
		check(carried().getCount() == 3, "Picked up " + carried());
		click(0, 0);
		check(carried().isEmpty() && ShurikenPouchItem.getCount(inSlot(0)) == 3, "Putting three in: " + carried() + ", " + inSlot(0));

		// The pouch picks up shuriken it is dropped on.
		click(0, 0);
		check(carried().is(Obsidian.SHURIKEN_POUCH) && ShurikenPouchItem.getCount(carried()) == 3, "Picking the pouch up: " + carried());

		for (int i = 2; i <= 6; i++) {
			click(i, 0);
			int count = Math.min(16, i * 3);
			check(ShurikenPouchItem.getCount(carried()) == count, i + " stacks: " + ShurikenPouchItem.getCount(carried()));
			check(inSlot(i).getCount() == i * 3 - count, "Left in the slot: " + inSlot(i));
		}

		check(inSlot(6).getCount() == 2, "Two don't fit");
		context.takeScreenshot(TestScreenshotOptions.of("pouch-full").disableCounterPrefix());
		// A click on anything else swaps, as with every item.
		click(7, 0);
		check(carried().is(Items.ARROW) && ShurikenPouchItem.getCount(inSlot(7)) == 16, "Swapping with arrows: " + carried() + ", " + inSlot(7));
		click(8, 0);
		context.takeScreenshot(TestScreenshotOptions.of("pouch-tooltip").disableCounterPrefix());
		// A right click on the pouch takes a stack out, and one with the pouch puts a stack down.
		click(7, 1);
		check(carried().is(Obsidian.SHURIKEN) && carried().getCount() == 3 && ShurikenPouchItem.getCount(inSlot(7)) == 13, "Taking three out: " + carried() + ", " + inSlot(7));
		click(1, 0);
		click(7, 0);
		click(2, 1);
		check(inSlot(2).is(Obsidian.SHURIKEN) && inSlot(2).getCount() == 3 && ShurikenPouchItem.getCount(carried()) == 10, "Putting three down: " + inSlot(2) + ", " + carried());
		click(0, 0);
		int total = onServer(level -> {
			int sum = 0;

			for (ItemStack stack : chest.getItems()) {
				sum += stack.is(Obsidian.SHURIKEN) ? stack.getCount() : ShurikenPouchItem.getCount(stack);
			}

			return sum;
		});
		check(total == 18, "There were 18 shuriken, and now " + total);
		context.setScreen(() -> null);
		server(level -> player().closeContainer());
	}

	private int inPouch() {
		return onServer(level -> ShurikenPouchItem.getCount(player().getMainHandItem()));
	}

	private void throwFromPouch() {
		arena(Blocks.GRASS_BLOCK);
		command("fill -4 " + FLOOR + " 9 4 " + (FLOOR + 5) + " 9 spruce_planks");
		placePlayer(0.5, 0.0, 0.0F, -2.0F);
		hold(pouch(16));
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUse);
		film("pouch-throwing", 75, 1);
		context.getInput().releaseKey(options -> options.keyUse);
		context.waitTicks(10);
		check(inPouch() == 13, inPouch() + " left in the pouch");

		// Those that stick go back into the inventory as plain shuriken.
		List<Vec3> spots = onServer(level -> shuriken(level).stream().map(Entity::position).toList());

		for (Vec3 spot : spots) {
			placePlayer(spot.x, 8.4, 0.0F, 0.0F);
			context.waitTicks(5);
		}

		check(onServer(level -> player().getInventory().countItem(Obsidian.SHURIKEN)) == spots.size() && onServer(level -> shuriken(level).isEmpty()), "They should be picked up again");

		// The last one empties it.
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 0.0F);
		hold(pouch(1));
		context.waitTicks(35);
		use();
		check(inPouch() == 0 && onServer(level -> player().getMainHandItem().is(Obsidian.SHURIKEN_POUCH)) && onServer(level -> shuriken(level).size() == 1), "It should throw its last shuriken");
		context.waitTicks(35);
		clearEntities();
		use();
		check(onServer(level -> shuriken(level).isEmpty()), "An empty pouch threw something");
		photographWithHud("pouch-empty-message");
		server(level -> player().setGameMode(GameType.CREATIVE));
		use();
		check(onServer(level -> shuriken(level).size() == 1) && inPouch() == 0, "Creative throws should be free");
	}

	private void enchantPouch() {
		arena(Blocks.GRASS_BLOCK);
		BlockPos table = new BlockPos(0, FLOOR, 2);
		command("fill -2 " + FLOOR + " 0 2 " + (FLOOR + 1) + " 4 bookshelf hollow");
		command("fill -1 " + FLOOR + " 0 1 " + (FLOOR + 1) + " 3 air");
		server(level -> level.setBlockAndUpdate(table, Blocks.ENCHANTING_TABLE.defaultBlockState()));
		hold(pouch(12));
		int before = onServer(level -> {
			player().giveExperienceLevels(60);
			player().getInventory().setItem(9, new ItemStack(Items.LAPIS_LAZULI, 9));
			return player().experienceLevel;
		});
		placePlayer(0.5, 0.0, 0.0F, 35.0F);
		context.getInput().lookAt(table);
		context.waitTicks(3);
		// The pouch must not be thrown at the table.
		use();
		context.waitTicks(5);
		check(onServer(level -> player().containerMenu instanceof EnchantmentMenu), "The table did not open");
		check(onServer(level -> shuriken(level).isEmpty()), "It threw a shuriken at the table");
		// The hotbar comes last, after the two slots of the table and the three rows of the inventory.
		click(29, 0);
		click(0, 0);
		click(2, 0);
		click(1, 0);
		context.waitTicks(5);
		check(onServer(level -> ((EnchantmentMenu) player().containerMenu).costs[2]) > 0, "Nothing is offered for a pouch");
		context.takeScreenshot(TestScreenshotOptions.of("pouch-enchanting").disableCounterPrefix());
		double[] button = context.computeOnClient(client -> screenPosition(client, 166, 110, 14 + 2 * 19 + 9));
		context.getInput().setCursorPos(button[0], button[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		ItemStack pouch = inSlot(0);
		check(pouch.isEnchanted() && pouch.hasFoil() && ShurikenPouchItem.getCount(pouch) == 12, "It should be enchanted: " + pouch);
		System.out.println("PLAYTHROUGH measured: the enchanting table gave " + pouch.getEnchantments());
		check(onServer(level -> player().experienceLevel) == before - 3, "It should cost three levels");
		context.takeScreenshot(TestScreenshotOptions.of("pouch-enchanted").disableCounterPrefix());
		context.setScreen(() -> null);
		server(level -> player().closeContainer());
	}

	private void addBookToPouch() {
		arena(Blocks.GRASS_BLOCK);
		BlockPos anvil = new BlockPos(0, FLOOR, 2);
		server(level -> {
			level.setBlockAndUpdate(anvil, Blocks.ANVIL.defaultBlockState());
			player().giveExperienceLevels(60);
			var power = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.POWER);
			player().getInventory().setItem(9, EnchantmentHelper.createBook(new EnchantmentInstance(power, 5)));
		});
		hold(pouch(12));
		placePlayer(0.5, 0.0, 0.0F, 35.0F);
		context.getInput().lookAt(anvil);
		context.waitTicks(3);
		use();
		context.waitTicks(5);
		// After the three slots of the anvil come the three rows of the inventory, and then the hotbar.
		click(30, 0);
		click(0, 0);
		click(3, 0);
		click(1, 0);
		context.waitTicks(5);
		context.takeScreenshot(TestScreenshotOptions.of("pouch-anvil").disableCounterPrefix());
		click(2, 0);
		ItemStack pouch = carried();
		check(pouch.is(Obsidian.SHURIKEN_POUCH) && pouch.isEnchanted() && ShurikenPouchItem.getCount(pouch) == 12, "The anvil gave " + pouch);
		check(inSlot(0).isEmpty() && inSlot(1).isEmpty(), "The book should be used up");
		click(30, 0);
		context.setScreen(() -> null);
		server(level -> player().closeContainer());
	}

	/** Each level adds as much as it does to a bow, so a shuriken always does one more than an arrow. */
	private void powerPouch() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 0.0F);

		for (int i = 0; i <= 5; i++) {
			int power = i;
			float arrow = healthLostTo(level -> level.addFreshEntity(arrow(level, enchanted(level, new ItemStack(Items.BOW), Enchantments.POWER, power))));
			float shuriken = healthLostTo(level -> level.addFreshEntity(shurikenFrom(level, enchanted(level, pouch(16), Enchantments.POWER, power), ObsidianShurikenItem.SPEED)));
			System.out.println("PLAYTHROUGH measured: power " + power + " arrow " + arrow + ", shuriken " + shuriken);
			check(shuriken == arrow + 1.0F && (power == 0 || arrow > 6.0F), "Power " + power + ": arrow " + arrow + ", shuriken " + shuriken);
		}

		// The same with real clicks.
		hold(onServer(level -> enchanted(level, pouch(16), Enchantments.POWER, 5)));
		clearEntities();
		server(level -> spawn(level, EntityTypes.IRON_GOLEM, new Vec3(0.5, FLOOR, 6.5), 180.0F).setNoAi(true));
		context.waitTicks(12);
		use();
		context.waitTicks(10);
		float lost = onServer(level -> 100.0F - all(level, IronGolem.class).getFirst().getHealth());
		System.out.println("PLAYTHROUGH measured: thrown from a power 5 pouch " + lost);
		// An arrow from a power 5 bow does 15, and a shuriken half a heart more.
		check(lost >= 16.0F, "Thrown from a power 5 pouch it did only " + lost);
	}

	/** How far a mob slides. */
	private double push(java.util.function.Function<ServerLevel, AbstractArrow> weapon) {
		clearEntities();
		server(level -> spawn(level, EntityTypes.HUSK, new Vec3(0.5, FLOOR, 4.5), 180.0F).removeFreeWill());
		context.waitTicks(5);
		server(level -> level.addFreshEntity(weapon.apply(level)));
		context.waitTicks(25);
		return onServer(level -> all(level, Zombie.class).getFirst().getZ()) - 4.5;
	}

	private void punchPouch() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 0.0F);
		double last = -1.0;

		for (int i = 0; i <= 2; i++) {
			int punch = i;
			double arrow = push(level -> arrow(level, enchanted(level, new ItemStack(Items.BOW), Enchantments.PUNCH, punch)));
			double shuriken = push(level -> shurikenFrom(level, enchanted(level, pouch(16), Enchantments.PUNCH, punch), ObsidianShurikenItem.SPEED));
			System.out.println("PLAYTHROUGH measured: punch " + punch + " arrow pushes " + arrow + ", shuriken " + shuriken);
			check(shuriken > last + (punch == 0 ? 0.0 : 0.8), "Punch " + punch + " pushes " + shuriken + ", the level below " + last);
			check(Math.abs(shuriken - arrow) < 0.7, "Punch " + punch + ": arrow pushes " + arrow + ", shuriken " + shuriken);
			last = shuriken;
		}
	}

	private void flamePouch() {
		for (boolean flame : new boolean[] {false, true}) {
			arena(Blocks.GRASS_BLOCK);
			placePlayer(0.5, 0.0, 0.0F, 4.0F);
			hold(onServer(level -> enchanted(level, pouch(16), Enchantments.FLAME, flame ? 1 : 0)));
			server(level -> spawn(level, EntityTypes.COW, new Vec3(0.5, FLOOR, 5.5), 180.0F).setNoAi(true));
			context.waitTicks(35);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTick();
			check(onServer(level -> shuriken(level).stream().allMatch(shuriken -> shuriken.isOnFire() == flame && shuriken.gleams() == flame)), "The shuriken should " + (flame ? "" : "not ") + "burn");
			context.waitTicks(8);
			check(onServer(level -> all(level, net.minecraft.world.entity.animal.cow.Cow.class).getFirst().isOnFire()) == flame, "The cow should " + (flame ? "" : "not ") + "burn");
		}
	}

	private void filmEnchantedPouch() {
		arena(Blocks.GRASS_BLOCK);
		command("fill -4 " + FLOOR + " 9 4 " + (FLOOR + 5) + " 9 spruce_planks");
		placePlayer(0.5, 0.0, 0.0F, -2.0F);
		hold(onServer(level -> enchanted(level, enchanted(level, pouch(16), Enchantments.PUNCH, 2), Enchantments.POWER, 5)));
		context.waitTicks(30);
		photographWithHud("holding-enchanted-pouch");
		context.getInput().holdKey(options -> options.keyUse);
		film("enchanted-pouch", 40, 1);
		context.getInput().releaseKey(options -> options.keyUse);

		// A gleaming one from close up, and a burning one, across the view.
		for (ResourceKey<Enchantment> enchantment : List.of(Enchantments.POWER, Enchantments.FLAME)) {
			arena(Blocks.GRASS_BLOCK);
			command("fill -5 " + FLOOR + " 2 -5 " + (FLOOR + 4) + " 6 spruce_planks");
			placePlayer(0.5, 0.0, 0.0F, 0.0F);
			context.getInput().pressKey(InputConstants.KEY_F1);
			server(level -> {
				ObsidianShuriken shuriken = new ObsidianShuriken(level, player(), new ItemStack(Obsidian.SHURIKEN), enchanted(level, pouch(16), enchantment, 1));
				shuriken.setPos(5.5, FLOOR + 1.6, 3.0);
				shuriken.shoot(-1.0, 0.03, 0.0, 1.6F, 0.0F);
				net.minecraft.world.entity.projectile.Projectile.spawnProjectile(shuriken, level, new ItemStack(Obsidian.SHURIKEN));
			});
			film(enchantment == Enchantments.FLAME ? "shuriken-flame" : "shuriken-gleam", 11, 8);
			context.getInput().pressKey(InputConstants.KEY_F1);
		}
	}

	private void photographObsidianItems() {
		openChest("obsidian-items", "Obsidian", List.of(new ItemStack(Items.IRON_INGOT), new ItemStack(Items.BLAZE_ROD), new ItemStack(Obsidian.CHIPPER),
				new ItemStack(Obsidian.CHIP, 12), new ItemStack(Obsidian.SHURIKEN, 3), new ItemStack(Items.BUNDLE), new ItemStack(Items.IRON_INGOT, 4),
				new ItemStack(Obsidian.SHURIKEN_POUCH), pouch(16), onServer(level -> enchanted(level, pouch(16), Enchantments.FLAME, 1))));
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 5.0F);

		for (Item item : List.of(Obsidian.CHIPPER, Obsidian.SHURIKEN, Obsidian.SHURIKEN_POUCH)) {
			hold(new ItemStack(item));
			context.waitTicks(20);
			photographWithHud("holding-" + BuiltInRegistries.ITEM.getKey(item).getPath());
		}

		server(level -> {
			for (int i = 0; i < 2; i++) {
				ArmorStand stand = spawn(level, EntityTypes.ARMOR_STAND, new Vec3(-0.6 + i * 2.2, FLOOR, 2.6), 180.0F);
				stand.setShowArms(true);
				stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(i == 0 ? Obsidian.CHIPPER : Obsidian.SHURIKEN));
			}
		});
		photograph("obsidian-tools-held");
	}

	// Dynamite

	/** With more ground than the other arenas have, because it digs deep. */
	private void deepArena(Block ground) {
		arena(ground);
		command("fill -15 " + (FLOOR - 10) + " -15 15 " + (FLOOR - 10) + " 15 bedrock");
		command("fill -15 " + (FLOOR - 9) + " -15 15 " + (FLOOR - 3) + " 15 stone");
	}

	/** Air and what lies around does not count, but the ground does. */
	private int blocksLeft() {
		return onServer(level -> (int) BlockPos.betweenClosedStream(-15, FLOOR - 9, -15, 15, FLOOR + 14, 15).filter(pos -> !level.getBlockState(pos).isAir()).count());
	}

	private void craftDynamite() {
		Item none = Items.AIR;
		Item blaze = Items.BLAZE_POWDER;
		Item soul = Items.SOUL_SAND;
		craft("crafting-dynamite", Dynamite.DYNAMITE, 4, none, none, none, none, Items.TNT);
		Item iron = Items.IRON_INGOT;
		craft("crafting-mining-tnt", Dynamite.MINING_TNT.asItem(), 1, none, iron, none, iron, Items.TNT, iron, none, iron);
		craft("crafting-mining-dynamite", Dynamite.MINING_DYNAMITE, 4, none, none, none, none, Dynamite.MINING_TNT.asItem());
		craft("crafting-fire-tnt", Dynamite.FIRE_TNT.asItem(), 1, none, blaze, none, blaze, Items.TNT, blaze, none, blaze);
		craft("crafting-soul-fire-tnt", Dynamite.SOUL_FIRE_TNT.asItem(), 1, none, soul, none, soul, Dynamite.FIRE_TNT.asItem(), soul, none, soul);
		craft("crafting-fire-dynamite", Dynamite.FIRE_DYNAMITE, 4, none, none, none, none, Dynamite.FIRE_TNT.asItem());
		craft("crafting-soul-fire-dynamite", Dynamite.SOUL_FIRE_DYNAMITE, 4, none, none, none, none, Dynamite.SOUL_FIRE_TNT.asItem());
	}

	/** Lays the ingredients out on a real table, from the upper left, and takes the result. */
	private void craft(String name, Item result, int amount, Item... ingredients) {
		arena(Blocks.GRASS_BLOCK);
		command("setblock 0 " + FLOOR + " 2 crafting_table");
		placePlayer(0.5, 0.0, 0.0F, 30.0F);
		hold(ItemStack.EMPTY);
		use();
		context.waitTicks(5);
		check(onServer(level -> player().containerMenu instanceof CraftingMenu), "The table did not open");
		server(level -> {
			for (int i = 0; i < ingredients.length; i++) {
				player().containerMenu.getSlot(i + 1).set(ingredients[i] == Items.AIR ? ItemStack.EMPTY : new ItemStack(ingredients[i]));
			}
		});
		context.waitTicks(5);
		context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix());
		ItemStack made = onServer(level -> player().containerMenu.getSlot(0).getItem().copy());
		check(made.is(result) && made.getCount() == amount, "The table offers " + made);
		server(level -> player().containerMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player()));
		context.waitTicks(3);
		check(onServer(level -> player().getInventory().countItem(result)) == amount, "It did not arrive");
		check(onServer(level -> java.util.stream.IntStream.rangeClosed(1, 9).allMatch(slot -> player().containerMenu.getSlot(slot).getItem().isEmpty())), "Something is left on the table");
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	private void photographDynamite() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 5.0F);
		hold(new ItemStack(Dynamite.DYNAMITE, 16));
		context.waitTicks(20);
		photographWithHud("holding-dynamite");
		server(level -> {
			ArmorStand stand = spawn(level, EntityTypes.ARMOR_STAND, new Vec3(1.2, FLOOR, 2.4), 180.0F);
			stand.setShowArms(true);
			stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Dynamite.DYNAMITE));
			ItemFrame frame = new ItemFrame(level, new BlockPos(-1, FLOOR + 1, 3), Direction.NORTH);
			level.setBlockAndUpdate(new BlockPos(-1, FLOOR + 1, 4), Blocks.SPRUCE_PLANKS.defaultBlockState());
			frame.setItem(new ItemStack(Dynamite.DYNAMITE));
			level.addFreshEntity(frame);
			ItemEntity lying = new ItemEntity(level, 0.3, FLOOR, 2.6, new ItemStack(Dynamite.DYNAMITE, 4), 0.0, 0.0, 0.0);
			lying.setNeverPickUp();
			level.addFreshEntity(lying);
		});
		photograph("dynamite-held-framed-and-lying");
	}

	private ThrownDynamite launch(ServerLevel level, Vec3 from, Vec3 way, float speed) {
		return launch(level, new ItemStack(Dynamite.DYNAMITE), from, way, speed);
	}

	private ThrownDynamite launch(ServerLevel level, ItemStack kind, Vec3 from, Vec3 way, float speed) {
		ThrownDynamite dynamite = new ThrownDynamite(level, player(), kind);
		dynamite.setPos(from);
		dynamite.shoot(way.x, way.y, way.z, speed, 0.0F);
		level.addFreshEntity(dynamite);
		return dynamite;
	}

	/** Close up, so that the burning fuse can be seen. */
	private void filmDynamiteFlight() {
		deepArena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, -5.0F);
		context.getInput().pressKey(InputConstants.KEY_F1);
		server(level -> launch(level, new Vec3(3.2, FLOOR + 1.5, 2.6), new Vec3(-1.0, 0.75, 0.0), 0.36F));
		film("dynamite-in-slow-motion", 20, 4);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	/** Flies past and tears a hole into a wall of dirt on stone. */
	private void filmDynamiteFromSide() {
		deepArena(Blocks.GRASS_BLOCK);
		command("fill -9 " + FLOOR + " 3 -4 " + (FLOOR + 5) + " 9 dirt");
		command("fill -9 " + FLOOR + " 3 -4 " + (FLOOR + 1) + " 9 stone");
		fly(-0.5, FLOOR + 1.2, -4.0, 8.0F);
		int before = blocksLeft();
		context.getInput().pressKey(InputConstants.KEY_F1);
		server(level -> launch(level, new Vec3(6.5, FLOOR + 1.6, 5.5), new Vec3(-1.0, 0.25, 0.0), 1.2F));
		film("dynamite-from-the-side", 40, 2);
		context.getInput().pressKey(InputConstants.KEY_F1);
		int gone = before - blocksLeft();
		System.out.println("PLAYTHROUGH measured: one stick of dynamite broke " + gone + " blocks of a wall of dirt and stone");
		check(gone >= 5 && gone <= 80, "It broke " + gone + " blocks");
		check(onServer(level -> all(level, ThrownDynamite.class).isEmpty()), "It is still there");
	}

	private void throwDynamiteAtHill() {
		deepArena(Blocks.GRASS_BLOCK);

		for (int i = 0; i < 5; i++) {
			command("fill -8 " + (FLOOR + i) + " " + (9 + i) + " 8 " + (FLOOR + i) + " 15 grass_block");
			command("fill -8 " + (FLOOR + i) + " " + (10 + i) + " 8 " + (FLOOR + i) + " 15 dirt");
		}

		placePlayer(0.5, 0.0, 0.0F, -2.0F);
		hold(new ItemStack(Dynamite.DYNAMITE, 16));
		context.waitTicks(10);
		int before = blocksLeft();
		context.getInput().pressKey(options -> options.keyUse);
		film("dynamite-through-your-eyes", 45, 1);
		int gone = before - blocksLeft();
		System.out.println("PLAYTHROUGH measured: one stick of dynamite broke " + gone + " blocks of a hill");
		check(treatsLeft() == 15, "One should be thrown, but there are " + treatsLeft());
		check(gone > 4, "It only broke " + gone + " blocks");

		// Holding the button throws two in a second.
		context.getInput().holdKeyFor(options -> options.keyUse, 38);
		check(treatsLeft() == 11, "Threw the wrong number: " + treatsLeft() + " left");
		context.waitTicks(30);
		photograph("dynamite-hill-afterwards");
	}

	private int oresLeft() {
		return onServer(level -> (int) BlockPos.betweenClosedStream(-15, FLOOR - 9, -15, 15, FLOOR + 14, 15).filter(pos -> level.getBlockState(pos).is(Dynamite.MINING_SPARES)).count());
	}

	/** A wall of stone with ores in it. Everything that breaks drops, and the next stick leaves it alone. The ones for mining leave the ores too. */
	private void mineWithDynamite(Item kind) {
		String name = kind == Dynamite.MINING_DYNAMITE ? "mining-dynamite" : "dynamite";
		deepArena(Blocks.STONE);
		command("fill -7 " + FLOOR + " 8 7 " + (FLOOR + 6) + " 14 stone");
		// Or they would dig through the wall, and the drops would fall out of the world.
		command("fill -15 " + (FLOOR - 10) + " 15 15 " + (FLOOR + 6) + " 15 bedrock");
		List<Block> ores = List.of(Blocks.IRON_ORE, Blocks.COAL_ORE, Blocks.DIAMOND_ORE, Blocks.GOLD_ORE);

		for (int i = 0; i < 40; i++) {
			command("setblock " + (i * 7 % 9 - 4) + " " + (FLOOR + i * 3 % 7) + " " + (8 + i * 3 % 5) + " " + BuiltInRegistries.BLOCK.getKey(ores.get(i % 4)));
		}

		placePlayer(0.5, -1.0, 0.0F, -10.0F);
		hold(new ItemStack(kind, 16));
		context.waitTicks(10);
		int before = blocksLeft();
		int ore = oresLeft();
		context.getInput().holdKey(options -> options.keyUse);
		film(kind == Dynamite.DYNAMITE ? "dynamite-mining" : "mining-dynamite-thrown", 110, 1);
		context.getInput().releaseKey(options -> options.keyUse);
		context.waitTicks(20);
		int thrown = 16 - treatsLeft();
		int gone = before - blocksLeft();
		// The blast can throw some of them to the player.
		int dropped = onServer(level -> all(level, ItemEntity.class).stream().mapToInt(item -> item.getItem().getCount()).sum()
				+ player().getInventory().getNonEquipmentItems().stream().filter(stack -> !stack.is(kind)).mapToInt(ItemStack::getCount).sum());
		System.out.println("PLAYTHROUGH measured: " + thrown + " sticks of " + name + " broke " + gone + " blocks of stone, " + dropped + " items lie around, and " + oresLeft() + " of " + ore + " ores are left");
		check(thrown >= 9 && thrown <= 12, thrown + " were thrown");
		check(gone > 2 * thrown, "They only broke " + gone + " blocks");
		check(dropped >= gone, "Some drops are gone");
		check(kind == Dynamite.DYNAMITE || oresLeft() == ore, "Only " + oresLeft() + " of " + ore + " ores are left");
		photograph(name + "-mine-afterwards");
	}

	private void photographMiningTnt() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 12.0F);
		command("setblock 1 " + FLOOR + " 4 tnt");
		command("setblock -1 " + FLOOR + " 4 quality_of_life:mining_tnt");
		photograph("mining-tnt-beside-tnt");

		for (Item kind : List.of(Dynamite.MINING_DYNAMITE, Dynamite.MINING_TNT.asItem())) {
			hold(new ItemStack(kind, 16));
			context.waitTicks(20);
			photographWithHud("holding-" + BuiltInRegistries.ITEM.getKey(kind).getPath());
		}

		openChest("mining-tnt-items", "Explosives", List.of(new ItemStack(Items.TNT), new ItemStack(Dynamite.DYNAMITE, 4), new ItemStack(Items.IRON_INGOT, 4),
				new ItemStack(Dynamite.MINING_TNT), new ItemStack(Dynamite.MINING_DYNAMITE, 4)));
	}

	/** The gleam on the iron, and then a stick in the air in slow motion. */
	private void filmMiningTntCloseUp() {
		deepArena(Blocks.GRASS_BLOCK);
		command("setblock 1 " + FLOOR + " 4 quality_of_life:mining_tnt");
		server(level -> {
			level.setBlockAndUpdate(new BlockPos(-1, FLOOR, 4), Blocks.SMOOTH_STONE.defaultBlockState());
			ItemEntity stick = new ItemEntity(level, -0.5, FLOOR + 1.0, 4.5, new ItemStack(Dynamite.MINING_DYNAMITE), 0.0, 0.0, 0.0);
			stick.setNeverPickUp();
			level.addFreshEntity(stick);
		});
		fly(0.5, FLOOR + 0.3, 1.2, 14.0F);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTicks(20);
		film("mining-tnt-close-up-dynamite", 72, 1);
		deepArena(Blocks.GRASS_BLOCK);
		fly(0.5, FLOOR + 0.8, 0.2, 0.0F);
		server(level -> launch(level, new ItemStack(Dynamite.MINING_DYNAMITE), new Vec3(0.5, FLOOR + 0.6, 3.6), new Vec3(0.0, 1.0, 0.0), 0.5F));
		film("mining-dynamite-tumbling", 20, 4);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	/** The same wall full of ores, once with TNT and once with the one for mining, lit with flint and steel. */
	private void blastWall() {
		int[] stone = new int[2];
		int[] ores = new int[2];
		int all = 0;
		List<Block> kinds = List.of(Blocks.COAL_ORE, Blocks.IRON_ORE, Blocks.GOLD_ORE, Blocks.DIAMOND_ORE, Blocks.REDSTONE_ORE, Blocks.LAPIS_ORE, Blocks.EMERALD_ORE, Blocks.COPPER_ORE);

		for (int i = 0; i < 2; i++) {
			Block kind = i == 0 ? Blocks.TNT : Dynamite.MINING_TNT;
			String name = i == 0 ? "usual-tnt" : "mining-tnt";
			deepArena(Blocks.STONE);
			command("fill -7 " + FLOOR + " 4 7 " + (FLOOR + 6) + " 12 stone");

			for (int ore = 0; ore < 70; ore++) {
				command("setblock " + (ore * 7 % 9 - 4) + " " + (FLOOR + ore * 3 % 5) + " " + (4 + ore * 5 % 4) + " " + BuiltInRegistries.BLOCK.getKey(kinds.get(ore % 8)));
			}

			command("fill 0 " + FLOOR + " 4 0 " + (FLOOR + 1) + " 4 air");
			placePlayer(0.5, 1.0, 0.0F, 25.0F);
			command("setblock 0 " + (FLOOR + 1) + " 4 " + BuiltInRegistries.BLOCK.getKey(kind));
			int before = blocksLeft() - 1;
			all = oresLeft();
			hold(new ItemStack(Items.FLINT_AND_STEEL));
			context.getInput().lookAt(new BlockPos(0, FLOOR + 1, 4));
			context.waitTicks(2);
			use();
			check(onServer(level -> all(level, PrimedTnt.class).size() == 1 && all(level, PrimedTnt.class).getFirst().getBlockState().is(kind)), "It was not lit");
			fly(0.5, FLOOR + 2.0, -4.5, 8.0F);
			context.getInput().pressKey(InputConstants.KEY_F1);
			server(level -> all(level, PrimedTnt.class).getFirst().setFuse(30));
			film(name + "-in-a-wall-dynamite", 90, 1);
			context.getInput().pressKey(InputConstants.KEY_F1);
			ores[i] = oresLeft();
			stone[i] = before - blocksLeft() - (all - ores[i]);
			fly(0.5, FLOOR + 1.6, -0.5, 8.0F);
			photograph(name + "-wall-afterwards");
		}

		System.out.println("PLAYTHROUGH measured: in a wall with " + all + " ores, tnt broke " + stone[0] + " blocks of stone and left " + ores[0] + " ores, and mining tnt broke " + stone[1] + " and left " + ores[1]);
		check(ores[1] == all && ores[0] < all, "Ores left: " + ores[0] + " and " + ores[1] + " of " + all);
		check(stone[1] > 2 * stone[0], "Stone broken: " + stone[0] + " and " + stone[1]);
	}

	private void compareWithTnt() {
		for (boolean hole : List.of(false, true)) {
			int[] broken = new int[2];

			for (int i = 0; i < 6; i++) {
				boolean tnt = i % 2 == 0;
				deepArena(Blocks.STONE);

				if (hole) {
					command("setblock 0 " + (FLOOR - 1) + " 0 air");
				}

				int before = blocksLeft();

				if (tnt) {
					command("summon tnt 0.5 " + (hole ? FLOOR - 1 : FLOOR) + " 0.5 {fuse:2}");
					context.waitTicks(8);
				} else {
					for (int stick = 0; stick < 4; stick++) {
						server(level -> launch(level, new Vec3(0.5, FLOOR + 2.0, 0.5), new Vec3(0.0, -1.0, 0.0), 1.2F));
						context.waitTicks(12);
					}
				}

				broken[tnt ? 0 : 1] += before - blocksLeft();
			}

			System.out.println("PLAYTHROUGH measured: " + (hole ? "in a hole" : "on the ground") + ", one tnt broke " + broken[0] / 3 + " blocks of stone, and four sticks of dynamite " + broken[1] / 3);
		}
	}

	private void throwDynamiteAtMobs() {
		deepArena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, -2.0, 0.0F, 0.0F);
		server(level -> {
			for (int i = 0; i < 3; i++) {
				Zombie husk = spawn(level, EntityTypes.HUSK, new Vec3(0.5 + (i - 1) * 1.1, FLOOR, 6.5 + (i == 1 ? 0.0 : 0.3)), 180.0F);
				husk.setNoAi(false);
				husk.removeFreeWill();
			}
		});
		hold(new ItemStack(Dynamite.DYNAMITE, 4));
		context.waitTicks(10);
		context.getInput().lookAt(0.0F, -1.0F);
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyUse);
		film("dynamite-hits-mobs", 40, 1);
		List<Float> left = onServer(level -> all(level, Zombie.class).stream().map(Zombie::getHealth).toList());
		System.out.println("PLAYTHROUGH measured: three husks have " + left + " health left after one stick of dynamite");
		check(left.size() == 3 && left.stream().allMatch(health -> health > 0.0F && health < 20.0F), "They have " + left);
		check(onServer(level -> player().getHealth()) == 20.0F, "It should not reach the thrower");
	}

	private void throwDynamiteBesideShield() {
		deepArena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, -10.0, 0.0F, -10.0F);
		hold(new ItemStack(Dynamite.DYNAMITE, 16));
		server(level -> player().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD)));
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUse);

		for (int i = 0; i < 30; i++) {
			context.waitTick();
			check(!onServer(level -> player().isUsingItem()), "The shield went up after " + i + " ticks");
		}

		context.getInput().releaseKey(options -> options.keyUse);
		server(level -> player().setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY));
		check(treatsLeft() <= 13 && treatsLeft() >= 12, treatsLeft() + " are left");
		context.waitTicks(30);
	}

	private void throwDynamiteInOtherModes() {
		deepArena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, -10.0, 0.0F, -10.0F);
		hold(new ItemStack(Dynamite.DYNAMITE, 3));
		context.waitTicks(10);
		server(level -> player().setGameMode(GameType.ADVENTURE));
		context.waitTicks(3);
		use();
		check(treatsLeft() == 3 && onServer(level -> all(level, ThrownDynamite.class).isEmpty()), "It was thrown in adventure mode");
		server(level -> player().setGameMode(GameType.SURVIVAL));
		command("gamerule tnt_explodes false");
		context.waitTicks(3);
		use();
		context.waitTicks(3);
		photographWithHud("dynamite-switched-off");
		check(treatsLeft() == 3 && onServer(level -> all(level, ThrownDynamite.class).isEmpty()), "It was thrown although explosives are off");
		command("gamerule tnt_explodes true");
		server(level -> player().setGameMode(GameType.CREATIVE));
		context.waitTicks(3);
		use();
		check(treatsLeft() == 3 && onServer(level -> all(level, ThrownDynamite.class).size()) == 1, "Creative throws should be free");
		waitUntil(level -> all(level, ThrownDynamite.class).isEmpty(), 100, "It never landed");
	}

	private void photographFireTnt() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 12.0F);
		command("setblock -2 " + FLOOR + " 4 tnt");
		command("setblock 0 " + FLOOR + " 4 quality_of_life:fire_tnt");
		command("setblock 2 " + FLOOR + " 4 quality_of_life:soul_fire_tnt");
		photograph("all-kinds-of-tnt");

		for (Item kind : List.of(Dynamite.FIRE_DYNAMITE, Dynamite.SOUL_FIRE_DYNAMITE, Dynamite.FIRE_TNT.asItem(), Dynamite.SOUL_FIRE_TNT.asItem())) {
			hold(new ItemStack(kind, 16));
			context.waitTicks(20);
			photographWithHud("holding-" + BuiltInRegistries.ITEM.getKey(kind).getPath());
		}

		openChest("dynamite-items", "Explosives", List.of(new ItemStack(Items.TNT), new ItemStack(Dynamite.DYNAMITE, 4), new ItemStack(Items.BLAZE_POWDER, 4),
				new ItemStack(Dynamite.FIRE_TNT), new ItemStack(Dynamite.FIRE_DYNAMITE, 4), new ItemStack(Items.SOUL_SAND, 4), new ItemStack(Dynamite.SOUL_FIRE_TNT),
				new ItemStack(Dynamite.SOUL_FIRE_DYNAMITE, 4)));
	}

	/** The burning textures and the sticks lying on them, then both kinds lit, then all sticks tumbling in slow motion. */
	private void filmExplosivesCloseUp() {
		List<Item> sticks = List.of(Dynamite.DYNAMITE, Dynamite.FIRE_DYNAMITE, Dynamite.SOUL_FIRE_DYNAMITE);
		List<Block> blocks = List.of(Blocks.TNT, Dynamite.FIRE_TNT, Dynamite.SOUL_FIRE_TNT);
		deepArena(Blocks.GRASS_BLOCK);
		server(level -> {
			for (int i = 0; i < 3; i++) {
				BlockPos pos = new BlockPos(2 - 2 * i, FLOOR, 4);
				level.setBlockAndUpdate(pos, blocks.get(i).defaultBlockState());
				ItemEntity stick = new ItemEntity(level, pos.getX() + 0.5, FLOOR + 1.0, pos.getZ() + 0.5, new ItemStack(sticks.get(i)), 0.0, 0.0, 0.0);
				stick.setNeverPickUp();
				level.addFreshEntity(stick);
			}
		});
		fly(0.5, FLOOR + 0.3, 0.7, 14.0F);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTicks(20);
		film("dynamite-and-tnt-close-up", 128, 1);
		deepArena(Blocks.GRASS_BLOCK);
		fly(0.5, FLOOR + 1.0, -2.0, 14.0F);
		server(level -> {
			Dynamite.FIRE_TNT.light(level, new BlockPos(2, FLOOR, 4), GameEvent.PRIME_FUSE);
			Dynamite.SOUL_FIRE_TNT.light(level, new BlockPos(-2, FLOOR, 4), GameEvent.PRIME_FUSE);
			all(level, PrimedTnt.class).forEach(tnt -> tnt.setFuse(60));
		});
		film("both-tnt-lit-dynamite", 128, 1);
		check(fires(Blocks.FIRE) > 0 && fires(Dynamite.FADING_SOUL_FIRE) > 0, "One of the fires is missing");
		deepArena(Blocks.GRASS_BLOCK);
		fly(0.5, FLOOR + 0.8, 0.2, 0.0F);
		server(level -> {
			for (int i = 0; i < 3; i++) {
				launch(level, new ItemStack(sticks.get(i)), new Vec3(2.1 - 1.6 * i, FLOOR + 0.6, 3.6), new Vec3(0.0, 1.0, 0.0), 0.5F);
			}
		});
		film("three-dynamite-tumbling", 34, 4);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	private int fires(Block fire) {
		return onServer(level -> (int) BlockPos.betweenClosedStream(-14, FLOOR - 9, -14, 14, FLOOR + 10, 14).filter(pos -> level.getBlockState(pos).is(fire)).count());
	}

	/** Lit with flint and steel, then filmed from some distance at dusk. */
	private void filmFireTnt(String name, FilledTntBlock kind, Block fire) {
		deepArena(Blocks.GRASS_BLOCK);
		command("time set 12800");
		placePlayer(0.5, 1.0, 0.0F, 25.0F);
		command("setblock 0 " + FLOOR + " 3 " + BuiltInRegistries.BLOCK.getKey(kind));
		hold(new ItemStack(Items.FLINT_AND_STEEL));
		context.getInput().lookAt(new BlockPos(0, FLOOR, 3));
		context.waitTicks(2);
		use();
		check(onServer(level -> all(level, PrimedTnt.class).size() == 1 && all(level, PrimedTnt.class).getFirst().getBlockState().is(kind)), "It was not lit");
		fly(0.5, FLOOR + 4.0, -7.5, 25.0F);
		context.getInput().pressKey(InputConstants.KEY_F1);
		server(level -> all(level, PrimedTnt.class).getFirst().setFuse(30));
		film(name, 90, 1);
		context.getInput().pressKey(InputConstants.KEY_F1);
		int fires = fires(fire);
		System.out.println("PLAYTHROUGH measured: " + name + " left " + fires + " blocks of fire");
		check(fires >= 8 && fires <= 70, "There are " + fires + " blocks of fire");
		photograph(name + "-afterwards");

		// Both kinds go out on ground that does not burn, so that nobody has to clean up.
		if (kind == Dynamite.SOUL_FIRE_TNT) {
			context.waitTicks(460);
			check(fires(fire) == 0, fires(fire) + " are still burning");
		}

		command("time set noon");
	}

	private void throwFireDynamite(String name, Item kind, Block fire) {
		deepArena(Blocks.GRASS_BLOCK);
		command("time set 12800");
		placePlayer(0.5, -4.0, 0.0F, 6.0F);
		hold(new ItemStack(kind, 8));
		context.waitTicks(20);
		context.getInput().pressKey(options -> options.keyUse);
		film(name + "-thrown", 60, 1);
		int fires = fires(fire);
		System.out.println("PLAYTHROUGH measured: one " + name + " left " + fires + " blocks of fire");
		check(treatsLeft() == 7, treatsLeft() + " are left");
		check(fires >= 3 && fires <= 30, "There are " + fires + " blocks of fire");
		placePlayer(0.5, -4.0, 0.0F, 6.0F);
		context.getInput().pressKey(InputConstants.KEY_F1);
		server(level -> launch(level, new ItemStack(kind), new Vec3(3.2, FLOOR + 1.6, 0.0), new Vec3(-1.0, 0.75, 0.0), 0.36F));
		film(name + "-in-slow-motion", 22, 4);
		context.getInput().pressKey(InputConstants.KEY_F1);
		command("time set noon");
	}

	// Smoke and nausea

	private void craftGas() {
		Item none = Items.AIR;

		for (boolean smoke : new boolean[] {true, false}) {
			String name = smoke ? "smoke" : "nausea";
			Item dust = smoke ? Dynamite.BASALT_DUST : Dynamite.SULFUR_POWDER;
			Item tnt = (smoke ? Dynamite.SMOKE_TNT : Dynamite.NAUSEA_TNT).asItem();
			craft("crafting-" + BuiltInRegistries.ITEM.getKey(dust).getPath(), dust, 4, none, none, none, none, smoke ? Items.BASALT : Items.SULFUR);
			craft("crafting-" + name + "-tnt", tnt, 1, none, dust, none, dust, Items.TNT, dust, none, dust);
			craft("crafting-" + name + "-dynamite", smoke ? Dynamite.SMOKE_DYNAMITE : Dynamite.NAUSEA_DYNAMITE, 4, none, none, none, none, tnt);
			craft("crafting-" + name + "-bomb", smoke ? Dynamite.SMOKE_BOMB : Dynamite.NAUSEA_BOMB, 1, dust, dust, dust, Items.GUNPOWDER, Items.SAND);
		}
	}

	private void photographGas() {
		arena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 12.0F);
		command("setblock 2 " + FLOOR + " 4 tnt");
		command("setblock 0 " + FLOOR + " 4 quality_of_life:smoke_tnt");
		command("setblock -2 " + FLOOR + " 4 quality_of_life:nausea_tnt");
		photograph("smoke-and-nausea-tnt");

		for (Item kind : List.of(Dynamite.SMOKE_BOMB, Dynamite.NAUSEA_BOMB, Dynamite.SMOKE_DYNAMITE, Dynamite.NAUSEA_DYNAMITE, Dynamite.BASALT_DUST, Dynamite.SULFUR_POWDER)) {
			hold(new ItemStack(kind, 16));
			context.waitTicks(20);
			photographWithHud("holding-" + BuiltInRegistries.ITEM.getKey(kind).getPath());
		}

		openChest("smoke-and-nausea-items", "Smoke and Nausea", List.of(new ItemStack(Items.BASALT), new ItemStack(Dynamite.BASALT_DUST, 4), new ItemStack(Dynamite.SMOKE_TNT),
				new ItemStack(Dynamite.SMOKE_DYNAMITE, 4), new ItemStack(Dynamite.SMOKE_BOMB), new ItemStack(Items.SULFUR), new ItemStack(Dynamite.SULFUR_POWDER, 4),
				new ItemStack(Dynamite.NAUSEA_TNT), new ItemStack(Dynamite.NAUSEA_DYNAMITE, 4), new ItemStack(Dynamite.NAUSEA_BOMB)));
	}

	private ThrownGasBomb launchBomb(ServerLevel level, Item kind, Vec3 from, Vec3 way, float speed) {
		ThrownGasBomb bomb = new ThrownGasBomb(level, player(), new ItemStack(kind));
		bomb.setPos(from);
		bomb.shoot(way.x, way.y, way.z, speed, 0.0F);
		level.addFreshEntity(bomb);
		return bomb;
	}

	/** What creeps up the blocks, and then the sticks and the bombs in the air in slow motion. */
	private void filmGasCloseUp() {
		deepArena(Blocks.GRASS_BLOCK);
		command("setblock 1 " + FLOOR + " 4 quality_of_life:smoke_tnt");
		command("setblock -1 " + FLOOR + " 4 quality_of_life:nausea_tnt");
		fly(0.5, FLOOR + 0.3, 1.2, 14.0F);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTicks(20);
		film("smoke-and-nausea-tnt-close-up-dynamite", 64, 1);
		deepArena(Blocks.GRASS_BLOCK);
		fly(0.5, FLOOR + 0.8, 0.2, 0.0F);
		server(level -> {
			Vec3 up = new Vec3(0.0, 1.0, 0.0);
			launch(level, new ItemStack(Dynamite.SMOKE_DYNAMITE), new Vec3(2.7, FLOOR + 0.6, 3.6), up, 0.5F);
			launchBomb(level, Dynamite.SMOKE_BOMB, new Vec3(1.2, FLOOR + 0.6, 3.6), up, 0.5F);
			launchBomb(level, Dynamite.NAUSEA_BOMB, new Vec3(-0.2, FLOOR + 0.6, 3.6), up, 0.5F);
			launch(level, new ItemStack(Dynamite.NAUSEA_DYNAMITE), new Vec3(-1.7, FLOOR + 0.6, 3.6), up, 0.5F);
		});
		film("smoke-and-nausea-flying-dynamite", 20, 4);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	private int filled() {
		return onServer(level -> all(level, GasCloud.class).stream().mapToInt(cloud -> cloud.filled().size()).sum());
	}

	/** Lit with flint and steel and filmed from some distance, until it is gone by itself. */
	private void filmGasTnt(String name, FilledTntBlock kind) {
		deepArena(Blocks.GRASS_BLOCK);
		command("fill 3 " + FLOOR + " 5 5 " + (FLOOR + 3) + " 5 oak_planks");
		placePlayer(0.5, 1.0, 0.0F, 25.0F);
		command("setblock 0 " + FLOOR + " 3 " + BuiltInRegistries.BLOCK.getKey(kind));
		hold(new ItemStack(Items.FLINT_AND_STEEL));
		context.getInput().lookAt(new BlockPos(0, FLOOR, 3));
		context.waitTicks(2);
		use();
		check(onServer(level -> all(level, PrimedTnt.class).size() == 1 && all(level, PrimedTnt.class).getFirst().getBlockState().is(kind)), "It was not lit");
		fly(0.5, FLOOR + 4.0, -11.0, 18.0F);
		context.getInput().pressKey(InputConstants.KEY_F1);
		server(level -> all(level, PrimedTnt.class).getFirst().setFuse(20));
		film(name + "-dynamite", 90, 1);
		context.getInput().pressKey(InputConstants.KEY_F1);
		int filled = filled();
		System.out.println("PLAYTHROUGH measured: " + name + " fills " + filled + " blocks, and shows " + context.computeOnClient(client -> client.particleEngine.countParticles()) + " particles");
		check(filled > 400 && filled < 1500, "It fills " + filled + " blocks");
		photograph(name + "-cloud");
		context.waitTicks(255);
		context.getInput().pressKey(InputConstants.KEY_F1);
		film(name + "-vanishing-dynamite", 90, 1);
		context.getInput().pressKey(InputConstants.KEY_F1);
		check(onServer(level -> all(level, GasCloud.class).isEmpty()), "It should be gone after 20 seconds");
		photograph(name + "-crater");
	}

	/** At a pillar of planks, out of the own hand. */
	private void throwGas(String name, Item kind, boolean breaks) {
		deepArena(Blocks.GRASS_BLOCK);
		command("fill -1 " + FLOOR + " 5 1 " + (FLOOR + 3) + " 5 oak_planks");
		int before = blocksLeft();
		placePlayer(0.5, -5.0, 0.0F, 4.0F);
		hold(new ItemStack(kind, 8));
		context.waitTicks(20);
		context.getInput().pressKey(options -> options.keyUse);
		film(name + (name.endsWith("dynamite") ? "" : "-dynamite") + "-thrown", 60, 1);
		int gone = before - blocksLeft();
		int filled = filled();
		System.out.println("PLAYTHROUGH measured: one " + name + " broke " + gone + " blocks and fills " + filled);
		check(treatsLeft() == 7, treatsLeft() + " are left");
		check(breaks ? gone > 3 : gone == 0, "It broke " + gone + " blocks");
		check(filled > 60 && filled < 700, "It fills " + filled + " blocks");
		fly(0.5, FLOOR + 3.0, -7.0, 14.0F);
		photograph(name + "-cloud");
	}

	/** Something to look at, or nobody could tell what the smoke hides. */
	private void landmarks() {
		command("fill -2 " + FLOOR + " 2 -2 " + (FLOOR + 1) + " 2 red_wool");
		command("fill 2 " + FLOOR + " 4 2 " + (FLOOR + 2) + " 4 yellow_wool");
		command("fill -1 " + FLOOR + " 16 1 " + (FLOOR + 5) + " 16 lime_wool");
		command("fill 5 " + FLOOR + " 9 7 " + (FLOOR + 5) + " 9 oak_log");
	}

	/** Dropped at the own feet, by day, in the dark and with a torch, and then out of it. */
	private void standInSmoke() {
		deepArena(Blocks.GRASS_BLOCK);
		landmarks();
		placePlayer(0.5, 0.0, 0.0F, 80.0F);
		hold(new ItemStack(Dynamite.SMOKE_BOMB, 8));
		context.waitTicks(20);
		context.getInput().lookAt(0.0F, 4.0F);
		context.waitTicks(3);
		photographWithHud("before-the-smoke");
		context.getInput().lookAt(0.0F, 80.0F);
		context.waitTick();
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		context.getInput().lookAt(0.0F, 4.0F);
		film("inside-the-smoke-dynamite", 60, 1);
		photographWithHud("inside-the-smoke");
		check(!onServer(level -> player().hasEffect(MobEffects.NAUSEA)), "Smoke should not make dizzy");
		check(onServer(level -> all(level, GasCloud.class).size() == 1 && all(level, GasCloud.class).getFirst().fills(BlockPos.containing(player().getEyePosition()))), "The eyes are not in it");
		context.getInput().holdKey(options -> options.keyUp);
		film("out-of-the-smoke-dynamite", 50, 1);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(20);
		// Back at it from outside.
		context.getInput().lookAt(180.0F, 2.0F);
		context.waitTicks(3);
		photographWithHud("out-of-the-smoke");

		deepArena(Blocks.GRASS_BLOCK);
		landmarks();
		command("time set midnight");
		placePlayer(0.5, 0.0, 0.0F, 4.0F);
		server(level -> launchBomb(level, Dynamite.SMOKE_BOMB, new Vec3(0.5, FLOOR + 1.0, 1.0), new Vec3(0.0, -1.0, 0.0), 1.0F));
		context.waitTicks(50);
		photographWithHud("inside-the-smoke-at-night");
		command("setblock 1 " + FLOOR + " 1 torch");
		context.waitTicks(40);
		photographWithHud("inside-the-smoke-with-a-torch");
		command("time set noon");
	}

	private void standInFumes() {
		deepArena(Blocks.GRASS_BLOCK);
		landmarks();
		placePlayer(0.5, 0.0, 0.0F, 80.0F);
		// The dynamite of the steps before may have hurt.
		server(level -> {
			player().setHealth(20.0F);
			player().getFoodData().setFoodLevel(20);
		});
		hold(new ItemStack(Dynamite.NAUSEA_BOMB, 8));
		context.waitTicks(20);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		context.getInput().lookAt(0.0F, 4.0F);
		film("inside-the-fumes-dynamite", 120, 1);
		photographWithHud("inside-the-fumes");
		check(onServer(level -> player().hasEffect(MobEffects.NAUSEA) && player().getEffect(MobEffects.NAUSEA).getDuration() > 60), "The player is not dizzy");
		check(onServer(level -> player().getHealth()) == 20.0F, "It should not hurt");
		placePlayer(12.5, 0.0, 0.0F, 4.0F);
		context.waitTicks(40);
		check(onServer(level -> player().hasEffect(MobEffects.NAUSEA)), "It ended too early");
		photographWithHud("out-of-the-fumes");
		context.waitTicks(45);
		check(!onServer(level -> player().hasEffect(MobEffects.NAUSEA)), "It should end about four seconds after leaving");
		// The arena ends before this one.
		command("fill -1 " + FLOOR + " 16 1 " + (FLOOR + 5) + " 16 air");
	}

	/** It fills the room, comes out of the open door, and does not show through the walls. */
	private void fillHouse() {
		deepArena(Blocks.GRASS_BLOCK);
		command("fill -4 " + FLOOR + " 2 4 " + (FLOOR + 5) + " 10 oak_planks hollow");
		command("fill -4 " + FLOOR + " 2 4 " + FLOOR + " 10 stone_bricks");
		command("fill 0 " + (FLOOR + 1) + " 2 0 " + (FLOOR + 2) + " 2 air");
		command("fill -3 " + (FLOOR + 2) + " 2 -2 " + (FLOOR + 3) + " 2 glass");
		command("fill 2 " + (FLOOR + 2) + " 2 3 " + (FLOOR + 3) + " 2 glass");
		fly(0.5, FLOOR + 2.5, -7.0, 8.0F);
		server(level -> launchBomb(level, Dynamite.SMOKE_BOMB, new Vec3(0.5, FLOOR + 2.5, 5.0), new Vec3(0.0, -1.0, 0.0), 1.0F));
		context.getInput().pressKey(InputConstants.KEY_F1);
		film("smoke-in-a-house-dynamite", 80, 1);
		context.getInput().pressKey(InputConstants.KEY_F1);
		photograph("smoke-in-a-house");
		fly(9.5, FLOOR + 5.0, -5.0, 20.0F);
		context.getInput().lookAt(35.0F, 20.0F);
		context.waitTicks(20);
		photograph("smoke-in-a-house-from-the-side");
		check(!onServer(level -> all(level, GasCloud.class).getFirst().fills(new BlockPos(0, FLOOR + 6, 4))), "It got through the roof");
		check(onServer(level -> all(level, GasCloud.class).getFirst().fills(new BlockPos(0, FLOOR + 1, 1))), "It did not get out of the door");
	}

	/** Neither the moon nor the sky of the End shows through it. */
	private void hideEndSky() {
		deepArena(Blocks.GRASS_BLOCK);
		command("time set midnight");
		placePlayer(0.5, 0.0, 0.0F, -80.0F);
		photographWithHud("moon-without-smoke");
		server(level -> launchBomb(level, Dynamite.SMOKE_BOMB, new Vec3(0.5, FLOOR + 1.0, 1.0), new Vec3(0.0, -1.0, 0.0), 1.0F));
		context.waitTicks(50);
		photographWithHud("moon-in-the-smoke");
		command("time set noon");
		// Commands can't fill what is not loaded.
		server(level -> {
			ServerLevel end = level.getServer().getLevel(Level.END);
			BlockPos.betweenClosed(95, 99, -5, 105, 99, 5).forEach(pos -> end.setBlockAndUpdate(pos, Blocks.END_STONE.defaultBlockState()));
		});
		command("execute in minecraft:the_end run tp @a 100.5 100 0.5 0 -15");
		context.waitTicks(80);

		try {
			photographWithHud("the-end-without-smoke");
			server(level -> launchBomb((ServerLevel) player().level(), Dynamite.SMOKE_BOMB, new Vec3(100.5, 101.0, -2.0), new Vec3(0.0, -1.0, 0.0), 1.0F));
			context.waitTicks(50);
			photographWithHud("the-end-in-the-smoke");
			check(onServer(level -> player().level().dimension() == Level.END && player().onGround() && player().level().getEntitiesOfClass(GasCloud.class, new AABB(90, 95, -10, 110, 115, 10)).size() == 1), "There is no smoke in the End, or no ground");
		} finally {
			command("execute in minecraft:overworld run tp @a 0.5 " + FLOOR + " 0.5");
			context.waitTicks(60);
		}
	}

	/** A skeleton keeps shooting without smoke, and stops with it. */
	private void hideFromSkeleton() {
		int[] arrows = new int[2];

		for (int round = 0; round < 2; round++) {
			deepArena(Blocks.GRASS_BLOCK);
			command("difficulty normal");
			placePlayer(0.5, -5.0, 0.0F, 4.0F);
			hold(new ItemStack(Dynamite.SMOKE_BOMB, 8));
			Skeleton skeleton = onServer(level -> {
				Skeleton archer = spawn(level, EntityTypes.SKELETON, new Vec3(0.5, FLOOR, 5.5), 180.0F);
				archer.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
				archer.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
				archer.setPersistenceRequired();
				// This is only about what it sees. Otherwise it would walk to where it saw the player, and could get close enough.
				archer.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
				return archer;
			});
			waitUntil(level -> !all(level, AbstractArrow.class).isEmpty(), 200, "The skeleton never shot");

			if (round == 1) {
				server(level -> launchBomb(level, Dynamite.SMOKE_BOMB, player().getEyePosition(), new Vec3(0.0, -1.0, 0.3), 0.6F));
			}

			// Until it has spread, and the last arrow has landed.
			context.waitTicks(25);

			for (int i = 0; i < 160; i++) {
				server(level -> player().setHealth(20.0F));
				int shot = onServer(level -> {
					List<AbstractArrow> fresh = all(level, AbstractArrow.class);
					fresh.forEach(Entity::discard);
					return fresh.size();
				});
				arrows[round] += shot;
				context.waitTick();
			}

			if (round == 1) {
				photographWithHud("hidden-from-a-skeleton");
				System.out.println("PLAYTHROUGH measured: in 8 seconds a skeleton shot " + arrows[0] + " arrows without smoke and " + arrows[1] + " with it, and then its target was " + onServer(level -> skeleton.getTarget()));
				check(onServer(level -> skeleton.getTarget()) == null, "It still knows where the player is");
			}
		}

		check(arrows[0] >= 2 && arrows[1] <= 1, "It shot " + arrows[0] + " arrows without smoke and " + arrows[1] + " with it");
	}

	// Gunpowder on the ground

	/** By hand, block for block, and then lit by hand. */
	private void pourFuse() {
		deepArena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 40.0F);
		hold(new ItemStack(Items.GUNPOWDER, 8));

		// At the middle of the top of three blocks in a row.
		for (float pitch : new float[] {47.2F, 32.9F, 24.8F}) {
			context.getInput().lookAt(0.0F, pitch);
			context.waitTicks(5);
			use();
		}

		check(treatsLeft() == 5, treatsLeft() + " are left");
		check(onServer(level -> BlockPos.betweenClosedStream(0, FLOOR, 1, 0, FLOOR, 3).allMatch(pos -> level.getBlockState(pos).is(Dynamite.GUNPOWDER_FUSE))), "Some is missing");
		context.getInput().lookAt(0.0F, 40.0F);
		context.waitTicks(3);
		photographWithHud("gunpowder-poured");
		ItemStack flint = new ItemStack(Items.FLINT_AND_STEEL);
		hold(flint);
		context.getInput().lookAt(0.0F, 47.2F);
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyUse);
		film("gunpowder-lit-by-hand-dynamite", 50, 1);
		check(onServer(level -> player().getMainHandItem().getDamageValue()) == 1, "The flint and steel should wear out");
		check(onServer(level -> BlockPos.betweenClosedStream(0, FLOOR, 1, 0, FLOOR, 3).allMatch(pos -> level.getBlockState(pos).isAir())), "Some is left");
	}

	/** The last of it, with flint and steel in the other hand and the button held down. */
	private void pourLastGunpowder() {
		deepArena(Blocks.GRASS_BLOCK);
		placePlayer(0.5, 0.0, 0.0F, 47.2F);
		hold(new ItemStack(Items.GUNPOWDER));
		server(level -> player().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.FLINT_AND_STEEL)));
		context.waitTicks(5);
		BlockPos place = new BlockPos(0, FLOOR, 1);
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(40);
		context.getInput().releaseKey(options -> options.keyUse);
		check(treatsLeft() == 0, "It was not poured");
		BlockState state = onServer(level -> level.getBlockState(place));
		check(state.is(Dynamite.GUNPOWDER_FUSE) && state.getValue(GunpowderFuseBlock.BURNING) == 0, "The other hand lit it: " + state);
		// But it can light it when the button is pressed again.
		context.waitTicks(15);
		use();
		context.waitTicks(3);
		BlockState lit = onServer(level -> level.getBlockState(place));
		check(!lit.is(Dynamite.GUNPOWDER_FUSE) || lit.getValue(GunpowderFuseBlock.BURNING) > 0, "The other hand can't light it: " + lit);
		server(level -> player().setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY));
	}

	private void layFuse() {
		command("fill 4 " + FLOOR + " 2 6 " + FLOOR + " 6 stone");
		command("fill -6 " + FLOOR + " 2 -6 " + FLOOR + " 5 quality_of_life:gunpowder_fuse");
		command("fill -6 " + FLOOR + " 5 3 " + FLOOR + " 5 quality_of_life:gunpowder_fuse");
		command("fill 4 " + (FLOOR + 1) + " 5 5 " + (FLOOR + 1) + " 5 quality_of_life:gunpowder_fuse");
		command("setblock 0 " + FLOOR + " 6 quality_of_life:gunpowder_fuse");
	}

	/** Around a corner, past a branch and up a step to TNT with smoke in it, at dusk. */
	private void filmFuse() {
		deepArena(Blocks.GRASS_BLOCK);
		command("time set 13000");
		layFuse();
		command("setblock 6 " + (FLOOR + 1) + " 5 quality_of_life:smoke_tnt");
		fly(0.5, FLOOR + 3.0, -1.5, 32.0F);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTicks(20);
		photographWithHud("gunpowder-fuse");
		server(level -> GunpowderFuseBlock.ignite(level, new BlockPos(-6, FLOOR, 2)));
		film("gunpowder-fuse-dynamite", 190, 1);
		context.getInput().pressKey(InputConstants.KEY_F1);
		check(onServer(level -> all(level, GasCloud.class).size()) == 1, "The TNT at its end did not go off");
		command("time set noon");
	}

	private void filmFuseCloseUp() {
		deepArena(Blocks.GRASS_BLOCK);
		command("fill -4 " + FLOOR + " 3 4 " + FLOOR + " 3 quality_of_life:gunpowder_fuse");
		fly(0.5, FLOOR + 0.6, 0.6, 28.0F);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTicks(20);
		server(level -> GunpowderFuseBlock.ignite(level, new BlockPos(4, FLOOR, 3)));
		film("gunpowder-fuse-close-up-dynamite", 70, 2);
		context.getInput().pressKey(InputConstants.KEY_F1);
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

		// Running up to the gap from outside dives into it, and runs on behind it.
		startSprint(-12.0);
		waitUntil(level -> player().getZ() > -4.0, 60, "Did not get into the low gap: " + movement());
		check(isSwimmingOnBothSides(), "Should swim in the low gap: " + movement());
		waitUntil(level -> player().getZ() > 9.0, 120, "Did not get out of the low gap: " + movement());
		check(isRunning(), "Should run again behind the low gap: " + movement());
		stopSprint();
	}

	/** Even the shortest tap on the jump key counts on both sides. */
	private void tapJumpOnSeabed() {
		arena(Blocks.SMOOTH_STONE);
		wear("iron", "sea");
		pool();

		for (int i = 0; i < 6; i++) {
			startSprint(-12.0);
			context.waitTicks(i);
			context.getInput().pressKey(options -> options.keyJump);
			context.waitTicks(4);
			check(isSwimmingOnBothSides() || isRunning(), "The two sides disagree: " + movement());
			stopSprint();
		}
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
		server(level -> {
			GrowingPlant.finishAll();
			player().setGameMode(GameType.CREATIVE);
		});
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
			player().getFoodData().setFoodLevel(20);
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

	/** Films a clip at the real speed, with extra pictures between ticks for slow motion. The build puts them together on one sheet. */
	private void film(String name, int ticks, int picturesPerTick) {
		film(name, ticks, picturesPerTick, level -> false);
	}

	/** Films until something happens, or the time is over. */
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
