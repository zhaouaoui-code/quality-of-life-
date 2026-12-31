package qualityoflife.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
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
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.BrokenItems;
import qualityoflife.client.lightning.HammerKey;
import qualityoflife.lightning.BatteryBlock;
import qualityoflife.lightning.BatteryBlockEntity;
import qualityoflife.lightning.ChargedWeapons;
import qualityoflife.lightning.CopperWireBlock;
import qualityoflife.lightning.ElectrifiedFloor;
import qualityoflife.lightning.GroundSlam;
import qualityoflife.lightning.HammerBolt;
import qualityoflife.lightning.HammerLeap;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.LightningBall;
import qualityoflife.lightning.LightningCharge;
import qualityoflife.lightning.LightningNetwork;
import qualityoflife.lightning.ResistorBlock;
import qualityoflife.lightning.ShockEffect;
import qualityoflife.lightning.TeslaCoilBlock;
import qualityoflife.lightning.ThorsHammerBlock;
import qualityoflife.lightning.ThorsHammerItem;
import qualityoflife.lightning.ThrownHammer;
import qualityoflife.lightning.WireSide;

/**
 * Builds a lightning rod with wires, a tesla coil, a battery and a copper floor block by block in survival mode, uses
 * all of it with real clicks, and comes back after saving and quitting.
 */
public class LightningPlaythroughTest implements FabricClientGameTest {
	private static final int FLOOR = 100;

	private static final Block COPPER = Blocks.COPPER_BLOCK.weathering().unaffected();
	private static final Block ROD = Blocks.LIGHTNING_ROD.weathering().unaffected();

	// The machine: wires lead east from the rod to the battery, and from there to the copper floor in the south.
	private static final BlockPos ROD_POS = new BlockPos(-8, FLOOR, 0);
	private static final BlockPos COIL_POS = new BlockPos(-3, FLOOR, 2);
	private static final BlockPos BATTERY_POS = new BlockPos(2, FLOOR, 0);
	private static final BlockPos LEVER_POS = new BlockPos(4, FLOOR, 0);
	private static final BlockPos RESISTOR_POS = new BlockPos(6, FLOOR, 1);
	/** Dust leads from it to the resistor. */
	private static final BlockPos BUTTON_POS = new BlockPos(8, FLOOR, 1);
	private static final BlockPos COPPER_CORNER = new BlockPos(4, FLOOR - 1, 2);

	private final List<String> failures = new ArrayList<>();
	/** From the rod to the coil and the battery. */
	private final List<BlockPos> inputWires = new ArrayList<>();
	/** From the battery to the floor. */
	private final List<BlockPos> outputWires = List.of(BATTERY_POS.east(), LEVER_POS.east(), RESISTOR_POS.north(), RESISTOR_POS.south());
	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	private int chargeBeforeLeaving;

	private interface Step {
		void run() throws Exception;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");
		this.context = context;

		for (int x = ROD_POS.getX() + 1; x < BATTERY_POS.getX(); x++) {
			this.inputWires.add(new BlockPos(x, FLOOR, 0));
		}

		this.inputWires.add(COIL_POS.north());

		if (part == null || part.equals("lightning")) {
			play(this::playWithLightning, () -> step("coming back", this::comeBack));
		}

		if (part == null || part.equals("hammer")) {
			play(this::playWithHammer, () -> step("coming back with the hammer", this::comeBackWithHammer));
		}

		if (!this.failures.isEmpty()) {
			throw new AssertionError("Lightning problems:\n" + String.join("\n", this.failures));
		}
	}

	/** In a new world, which is then saved and opened again. */
	private void play(Runnable steps, Runnable stepsAfterLoading) {
		TestWorldSave save;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			this.world = singleplayer;
			save = singleplayer.getWorldSave();
			singleplayer.getConnection().waitForChunksRender();
			context.getInput().resizeWindow(1280, 720);
			context.waitTicks(5);
			command("difficulty normal");
			steps.run();
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			stepsAfterLoading.run();
		}
	}

	private void playWithLightning() {
		step("lightning items", this::photographItems);
		step("crafting at a table", this::craftEverything);
		step("charged weapons in hand", this::filmWeapons);
		step("charged weapons in the inventory", this::filmSlots);
		step("lightning in a long wire", this::filmPulses);
		step("being stunned with all keys down", this::beStunnedWithKeysDown);
		step("being stunned with a bow", this::beStunnedWithBow);
		step("being stunned while digging", this::beStunnedWhileDigging);
		step("being stunned in a boat", this::beStunnedInBoat);
		step("being stunned on a horse", this::beStunnedOnHorse);
		step("being stunned in the air", this::beStunnedInAir);
		step("what being stunned looks like", this::filmBeingStunned);
		step("mobs on an electrified floor", this::walkMobsOverFloor);
		step("a mob that stays on an electrified floor", this::walkMobToDeath);
		step("copper, gold and netherite floors", this::compareMetals);
		step("building the machine", this::buildMachine);
		step("throwing the ball at the rod", this::throwBallAtRod);
		step("the charged coil", this::filmCoil);
		step("charging a sword", this::chargeSword);
		step("fighting zombies", this::fightZombies);
		step("lever and resistor", this::switchLeverAndResistor);
		step("the battery by hand", this::switchBattery);
		step("walking over the floor", this::walkOverFloor);
		step("getting ready to leave", this::prepareToLeave);
	}

	private void playWithHammer() {
		step("crafting the hammer", this::craftHammer);
		step("what the hammer looks like", this::photographHammer);
		step("throwing the hammer", this::throwHammer);
		step("throwing the hammer at nothing", this::throwHammerAtNothing);
		step("putting the hammer down", this::putHammerDown);
		step("charging the hammer at a coil", this::chargeHammerInHand);
		step("charging the hammer with a battery and a coil", this::chargeHammerThroughCoil);
		step("taking the charge of a coil with the key", this::chargeHammerWithKey);
		step("the chat without a charge", this::openChatWithHammer);
		step("holding the key down", this::holdKeyDown);
		step("a slow tap", this::tapSlowly);
		step("taking the hammer and using it at once", this::useKeyAtOnce);
		step("throwing on a slow server", this::throwHammerOnSlowServer);
		step("slamming the ground", this::slamGround);
		step("slamming the ground from a jump", this::slamGroundFromJump);
		step("shooting a bolt", this::shootBolt);
		step("shooting a bolt from far away", this::shootFar);
		step("shooting an end crystal", this::shootCrystal);
		step("holding the key too soon", this::holdTooSoon);
		step("a bolt seen from the side", this::filmBoltFromTheSide);
		step("letting go too early", this::letGoTooEarly);
		step("leaping with the hammer", this::leapWithHammer);
		step("landing on somebody after a leap", this::landOnSomebody);
		step("leaping from a horse", this::leapFromHorse);
		step("tapping very quickly", this::tapVeryQuickly);
		step("leaping on a ladder", this::leapOnLadder);
		step("what a broken hammer looks like", this::photographBrokenHammer);
		step("a broken hammer can do nothing", this::useBrokenHammer);
		step("the last throw of a hammer", this::breakHammer);
		step("repairing the hammer in an anvil", this::repairHammer);
		step("dying with the hammer", this::dieWithHammer);
		step("leaving while the hammer is in the air", this::leaveWithoutHammer);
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
			releaseKeys();
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			context.setScreen(() -> null);
		}
	}

	// Items

	private static ItemStack charged(Item item) {
		ItemStack stack = new ItemStack(item);
		ChargedWeapons.charge(stack);
		return stack;
	}

	/** A worn weapon that has some of its strikes left. */
	private static ItemStack worn(Item item, float left) {
		ItemStack stack = charged(item);
		int full = stack.get(Lightning.CHARGE).full();
		stack.setDamageValue(stack.getMaxDamage() / 3);
		stack.set(Lightning.CHARGE, new LightningCharge(Math.max(1, Math.round(full * left)), full));
		return stack;
	}

	private void photographItems() {
		List<ItemStack> stacks = new ArrayList<>(List.of(new ItemStack(Lightning.COPPER_WIRE, 3), new ItemStack(Lightning.TESLA_COIL), new ItemStack(Lightning.RESISTOR),
				new ItemStack(Lightning.BATTERY), new ItemStack(Lightning.THORS_HAMMER), charged(Lightning.THORS_HAMMER.asItem()), new ItemStack(Lightning.LIGHTNING_BALL), new ItemStack(ROD), new ItemStack(Items.LEVER)));

		for (Item item : List.of(Items.COPPER_SWORD, Items.COPPER_AXE, Items.COPPER_SPEAR, Items.IRON_SWORD, Items.IRON_AXE, Items.IRON_SPEAR,
				Items.GOLDEN_SWORD, Items.GOLDEN_AXE, Items.GOLDEN_SPEAR, Items.NETHERITE_SWORD, Items.NETHERITE_AXE, Items.NETHERITE_SPEAR)) {
			stacks.add(charged(item));
		}

		arena();
		server(level -> {
			SimpleContainer container = new SimpleContainer(54);

			for (int i = 0; i < stacks.size(); i++) {
				container.setItem(i, stacks.get(i));
			}

			player().openMenu(new SimpleMenuProvider((id, inventory, user) -> ChestMenu.sixRows(id, inventory, container), Component.literal("Lightning")));
		});
		context.waitTicks(10);
		photographWithHud("lightning-items");
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	/** Makes everything that has a recipe at a crafting table, with the real mouse. */
	private void craftEverything() {
		arena();
		craft(Lightning.COPPER_WIRE, 3, List.of(new ItemStack(Items.COPPER_NUGGET, 3)), () -> lay(Items.COPPER_NUGGET, 1, 2, 3));
		craft(Lightning.TESLA_COIL, 1, List.of(new ItemStack(Items.IRON_INGOT, 3), new ItemStack(Items.DIAMOND), new ItemStack(COPPER, 3)), () -> {
			lay(Items.IRON_INGOT, 2, 4, 6);
			lay(Items.DIAMOND, 5);
			lay(COPPER.asItem(), 7, 8, 9);
		});
		craft(Lightning.BATTERY, 1, List.of(new ItemStack(Items.GOLD_INGOT, 4), new ItemStack(Items.COPPER_INGOT, 4), new ItemStack(Items.HOPPER)), () -> {
			lay(Items.GOLD_INGOT, 1, 3, 7, 9);
			lay(Items.COPPER_INGOT, 2, 4, 6, 8);
			lay(Items.HOPPER, 5);
		});
		craft(Lightning.RESISTOR, 1, List.of(new ItemStack(Lightning.COPPER_WIRE), new ItemStack(Items.REDSTONE), new ItemStack(Items.GOLD_NUGGET)), () -> {
			lay(Lightning.COPPER_WIRE.asItem(), 4);
			lay(Items.REDSTONE, 5);
			lay(Items.GOLD_NUGGET, 6);
		});
	}

	private void craft(Block result, int count, List<ItemStack> ingredients, Runnable lay) {
		context.setScreen(() -> null);
		server(level -> {
			player().getInventory().clearContent();
			ingredients.forEach(stack -> player().getInventory().add(stack.copy()));
		});
		BlockPos table = new BlockPos(0, FLOOR, 2);
		server(level -> level.setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState()));
		stand(table.north(2));
		clickOn(Vec3.atCenterOf(table));
		context.waitTicks(3);
		check(onServer(level -> player().containerMenu instanceof CraftingMenu), "The table did not open");
		lay.run();
		ItemStack offered = onServer(level -> player().containerMenu.getSlot(0).getItem().copy());
		check(offered.is(result.asItem()) && offered.getCount() == count, "The table offers " + offered + " instead of " + result);
		photographWithHud("crafting-" + BuiltInRegistries.BLOCK.getKey(result).getPath());
		click(0, false);
		click(slot(ItemStack::isEmpty), false);
		check(onServer(level -> player().getInventory().countItem(result.asItem())) == count, "It did not get into the inventory: " + result);
		check(onServer(level -> ingredients.stream().allMatch(stack -> player().getInventory().countItem(stack.getItem()) == 0)), "Something is left of the ingredients for " + result);
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	private ItemStack loyalTrident() {
		return onServer(level -> {
			ItemStack trident = new ItemStack(Items.TRIDENT);
			trident.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOYALTY), 1);
			return trident;
		});
	}

	private void craftHammer() {
		arena();
		// The client has to find out by itself what can be crafted.
		for (boolean loyal : new boolean[] {false, true}) {
			ItemStack trident = loyal ? loyalTrident() : new ItemStack(Items.TRIDENT);
			server(level -> {
				player().getInventory().clearContent();

				for (ItemStack stack : List.of(new ItemStack(Items.IRON_BLOCK, 2), new ItemStack(Items.NETHERITE_INGOT), new ItemStack(Items.WIND_CHARGE, 2), new ItemStack(Items.BREEZE_ROD), trident)) {
					player().getInventory().add(stack.copy());
				}
			});
			context.waitTicks(5);
			List<Boolean> craftable = context.computeOnClient(client -> {
				StackedItemContents contents = new StackedItemContents();
				client.player.getInventory().fillStackedContents(contents);
				return client.player.getRecipeBook().getCollections().stream().flatMap(collection -> collection.getRecipes().stream())
						.filter(entry -> entry.display().result() instanceof SlotDisplay.ItemStackSlotDisplay result && result.stack().item().value() == Lightning.THORS_HAMMER.asItem())
						.map(entry -> entry.canCraft(contents)).toList();
			});
			check(craftable.equals(List.of(loyal)), (loyal ? "With" : "Without") + " loyalty the recipe book says " + craftable);
		}

		craft(Lightning.THORS_HAMMER, 1, List.of(new ItemStack(Items.IRON_BLOCK, 2), new ItemStack(Items.NETHERITE_INGOT), new ItemStack(Items.WIND_CHARGE, 2),
				new ItemStack(Items.BREEZE_ROD), loyalTrident()), () -> {
			lay(Items.IRON_BLOCK, 1, 3);
			lay(Items.NETHERITE_INGOT, 2);
			lay(Items.WIND_CHARGE, 4, 6);
			lay(Items.BREEZE_ROD, 5);
			lay(Items.TRIDENT, 8);
		});
	}

	private void filmWeapons() {
		arena();
		command("fill -4 " + FLOOR + " 6 4 " + (FLOOR + 5) + " 6 spruce_planks");
		stand(new BlockPos(0, FLOOR, 0));

		for (Item item : List.of(Items.IRON_SWORD, Items.GOLDEN_AXE, Items.NETHERITE_SPEAR)) {
			String name = BuiltInRegistries.ITEM.getKey(item).getPath();
			hold(charged(item));
			context.getInput().lookAt(0.0F, 5.0F);
			context.waitTicks(20);
			film("charged-" + name, 30, 1);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			context.getInput().lookAt(140.0F, 0.0F);
			context.waitTicks(10);
			photographWithHud("charged-" + name + "-from-outside");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		}
	}

	private void filmSlots() {
		arena();
		stand(new BlockPos(0, FLOOR, 0));
		List<ItemStack> stacks = List.of(charged(Items.COPPER_SWORD), worn(Items.IRON_SWORD, 0.75F), worn(Items.GOLDEN_SWORD, 0.5F), worn(Items.NETHERITE_SWORD, 0.1F),
				charged(Items.IRON_AXE), worn(Items.GOLDEN_AXE, 0.6F), charged(Items.IRON_SPEAR), worn(Items.NETHERITE_SPEAR, 0.3F), charged(Lightning.THORS_HAMMER.asItem()), new ItemStack(Lightning.THORS_HAMMER));
		server(level -> {
			for (int i = 0; i < stacks.size(); i++) {
				player().getInventory().setItem(i, stacks.get(i));
			}
		});
		context.waitTicks(5);
		photographWithHud("charged-hotbar");
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		check(onServer(level -> player().containerMenu instanceof InventoryMenu), "The inventory did not open");
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(2);
		film("charged-slots", 30, 1);

		for (Item item : List.of(Items.IRON_SWORD, Lightning.THORS_HAMMER.asItem())) {
			double[] position = slotPosition(slot(stack -> stack.is(item)));
			context.getInput().setCursorPos(position[0], position[1]);
			context.waitTicks(3);
			photographWithHud("tooltip-" + BuiltInRegistries.ITEM.getKey(item).getPath());
		}

		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	// A long wire

	/** Three rows, just short enough for lightning to go one block per tick. */
	private void filmPulses() {
		arena();
		List<BlockPos> wires = new ArrayList<>();

		for (int row = 0; row < 3; row++) {
			for (int i = 0; i < 12; i++) {
				wires.add(new BlockPos(row % 2 == 0 ? i - 5 : 6 - i, FLOOR, 3 + row * 2));
			}

			if (row < 2) {
				wires.add(new BlockPos(row % 2 == 0 ? 6 : -5, FLOOR, 4 + row * 2));
			}
		}

		BlockPos rod = new BlockPos(-6, FLOOR, 3);
		BlockPos coil = new BlockPos(7, FLOOR, 7);
		server(level -> {
			level.setBlockAndUpdate(rod, ROD.defaultBlockState());

			for (BlockPos wire : wires) {
				level.setBlockAndUpdate(wire, Block.updateFromNeighbourShapes(Lightning.COPPER_WIRE.defaultBlockState(), level, wire));
			}
		});

		for (String time : List.of("noon", "midnight")) {
			server(level -> level.setBlockAndUpdate(coil, Lightning.TESLA_COIL.defaultBlockState()));
			command("time set " + time);
			fly(0.5, FLOOR + 6.0, -3.0, 45.0F);
			context.waitTicks(10);
			context.getInput().pressKey(InputConstants.KEY_F1);
			server(level -> {
				LightningBall ball = new LightningBall(Lightning.THROWN_LIGHTNING_BALL, level);
				ball.setPos(Vec3.atBottomCenterOf(rod.above(3)));
				ball.shoot(0.0, -1.0, 0.0, 1.0F, 0.0F);
				level.addFreshEntity(ball);
			});
			film(time.equals("noon") ? "pulse-by-day" : "pulse-at-night", 48, 2);
			context.getInput().pressKey(InputConstants.KEY_F1);
			waitUntil(level -> level.getBlockState(coil).getValue(TeslaCoilBlock.LIT), 20, "It did not get to the coil");
			context.waitTicks(15);
			check(onServer(level -> isDark(level, wires)), "Some wires stay lit");
		}
	}

	private static boolean isDark(ServerLevel level, List<BlockPos> wires) {
		return wires.stream().noneMatch(pos -> level.getBlockState(pos).getValue(CopperWireBlock.LIT));
	}

	// The machine

	private void buildMachine() {
		arena();
		BlockPos lastCorner = COPPER_CORNER.offset(ElectrifiedFloor.SIZE - 1, 0, ElectrifiedFloor.SIZE - 1);
		command("fill %d %d %d %d %d %d air".formatted(COPPER_CORNER.getX(), COPPER_CORNER.getY(), COPPER_CORNER.getZ(), lastCorner.getX(), lastCorner.getY(), lastCorner.getZ()));

		// From north to south, so that there is always something to stand on.
		for (int z = 0; z < ElectrifiedFloor.SIZE; z++) {
			for (int x = 0; x < ElectrifiedFloor.SIZE; x++) {
				build(COPPER, COPPER_CORNER.offset(x, 0, z));
			}
		}

		build(ROD, ROD_POS);

		for (BlockPos wire : this.inputWires) {
			build(Lightning.COPPER_WIRE, wire);
		}

		build(Lightning.TESLA_COIL, COIL_POS);
		build(Lightning.BATTERY, BATTERY_POS);
		build(Blocks.LEVER, LEVER_POS);

		for (BlockPos wire : this.outputWires) {
			build(Lightning.COPPER_WIRE, wire);
		}

		build(Lightning.RESISTOR, RESISTOR_POS);
		build(Blocks.REDSTONE_WIRE, RESISTOR_POS.east());
		build(Blocks.STONE_BUTTON, BUTTON_POS);

		BlockState first = blockAt(ROD_POS.east());
		check(first.getValue(CopperWireBlock.WEST) == WireSide.FAR && first.getValue(CopperWireBlock.EAST) == WireSide.SIDE, "The wire at the rod is " + first);
		BlockState branch = blockAt(new BlockPos(COIL_POS.getX(), FLOOR, 0));
		check(branch.getValue(CopperWireBlock.SOUTH) == WireSide.SIDE && branch.getValue(CopperWireBlock.EAST) == WireSide.SIDE, "The wire to the coil is " + branch);
		BlockState last = blockAt(BATTERY_POS.east());
		check(last.getValue(CopperWireBlock.WEST) == WireSide.SIDE && last.getValue(CopperWireBlock.EAST) == WireSide.FAR, "The wire between battery and lever is " + last);
		BlockState resistor = blockAt(RESISTOR_POS);
		check(resistor.getValue(ResistorBlock.AXIS) == Direction.Axis.Z && !resistor.getValue(ResistorBlock.OPEN), "The resistor is " + resistor);
		BlockState dust = blockAt(RESISTOR_POS.east());
		check(dust.getValue(RedstoneWireBlock.WEST).isConnected() && dust.getValue(RedstoneWireBlock.EAST).isConnected(), "The dust between button and resistor is " + dust);
		fly(0.5, FLOOR + 6.0, -8.0, 38.0F);
		photograph("lightning-machine");
		fly(-5.0, FLOOR + 1.0, -2.5, 35.0F);
		photograph("lightning-machine-rod-and-coil");
		fly(5.0, FLOOR + 1.0, -2.5, 35.0F);
		photograph("lightning-machine-battery-and-floor");
	}

	/** Places a block with a real click, from one block further north. */
	private void build(Block block, BlockPos pos) {
		stand(new BlockPos(pos.getX(), FLOOR, pos.getZ() - 1));
		hold(new ItemStack(block));
		clickOn(Vec3.atBottomCenterOf(pos));
		check(blockAt(pos).is(block), "At " + pos.toShortString() + " there is " + blockAt(pos) + " instead of " + block);
		check(onServer(level -> player().getMainHandItem().isEmpty()), "The block is still in the hand: " + block);
	}

	private void throwBallAtRod() {
		command("time set noon");
		stand(new BlockPos(-6, FLOOR, -7));
		hold(new ItemStack(Lightning.LIGHTNING_BALL, 2));
		server(level -> player().setHealth(player().getMaxHealth()));
		// It drops a little on its way, down to the foot of the rod.
		lookAt(Vec3.atCenterOf(ROD_POS));
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyUse);
		film("ball-at-rod", 40, 2);
		waitUntil(level -> level.getBlockState(COIL_POS).getValue(TeslaCoilBlock.LIT), 20, "The coil has no charge");
		context.waitTicks(20);
		check(onServer(level -> player().getMainHandItem().getCount()) == 1, "It should cost one ball");
		check(charge() == BatteryBlockEntity.STRIKE, "The battery got " + charge());
		check(blockAt(BATTERY_POS).getValue(BatteryBlock.CHARGE) == 2, "The battery shows " + blockAt(BATTERY_POS));
		check(onServer(level -> isDark(level, this.inputWires) && isDark(level, this.outputWires)), "Some wires stay lit");
		check(onServer(level -> all(level, ElectrifiedFloor.class).isEmpty()), "Lever and resistor should keep it away from the floor");
		check(onServer(level -> player().getHealth() == player().getMaxHealth()), "It hurt the player");
	}

	private void filmCoil() {
		for (String time : List.of("noon", "midnight")) {
			command("time set " + time);
			fly(COIL_POS.getX() + 0.5, FLOOR + 0.2, COIL_POS.getZ() - 2.0, 27.0F);
			context.waitTicks(10);

			if (time.equals("noon")) {
				photograph("charged-coil-by-day");
			} else {
				film("charged-coil", 40, 1);
			}
		}

		command("time set noon");
	}

	/** One that is almost used up, so that it only gets a few strikes. */
	private void chargeSword() {
		stand(COIL_POS.north(2));
		ItemStack diamond = new ItemStack(Items.DIAMOND_SWORD);
		hold(diamond);
		clickOn(Vec3.atCenterOf(COIL_POS));
		photographWithHud("coil-refuses-diamond");
		check(blockAt(COIL_POS).getValue(TeslaCoilBlock.LIT) && !onServer(level -> player().getMainHandItem().has(Lightning.CHARGE)), "Diamond took the charge");
		// Or it would charge the coil again right away.
		setBatteryOn(false);

		ItemStack enchanted = charged(Items.NETHERITE_SWORD);
		server(level -> enchanted.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 1));
		hold(enchanted);
		clickOn(Vec3.atCenterOf(COIL_POS));
		photographWithHud("coil-refuses-enchanted");
		check(blockAt(COIL_POS).getValue(TeslaCoilBlock.LIT) && !onServer(level -> ChargedWeapons.canCharge(player().getMainHandItem())), "An enchanted sword took the charge");

		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		sword.setDamageValue(sword.getMaxDamage() - 10);
		hold(sword);
		clickOn(Vec3.atCenterOf(COIL_POS));
		check(strikes() == 5, "The sword got " + strikes() + " strikes");
		check(!blockAt(COIL_POS).getValue(TeslaCoilBlock.LIT), "The coil still has its charge");
		photographWithHud("sword-charged-at-coil");
		clickOn(Vec3.atCenterOf(COIL_POS));
		photographWithHud("coil-is-empty");
		check(strikes() == 5, "An empty coil changed the sword");
		context.waitTicks(45);
		check(!blockAt(COIL_POS).getValue(TeslaCoilBlock.LIT) && charge() == BatteryBlockEntity.STRIKE, "A battery that is off charged the coil");

		// The strike set the ground around the rod on fire.
		command("fill -15 " + FLOOR + " -15 15 " + (FLOOR + 3) + " 15 air replace fire");
		fly(-0.5, FLOOR + 3.0, -4.5, 35.0F);
		context.waitTicks(10);
		context.getInput().pressKey(InputConstants.KEY_F1);
		setBatteryOn(true);
		film("battery-charges-coil", 60, 1);
		context.getInput().pressKey(InputConstants.KEY_F1);
		check(blockAt(COIL_POS).getValue(TeslaCoilBlock.LIT) && charge() == 0, "The coil is " + blockAt(COIL_POS) + ", and the battery has " + charge());
		// For the floor.
		server(level -> LightningNetwork.strike(level, BATTERY_POS));
	}

	private void setBatteryOn(boolean on) {
		server(level -> level.setBlockAndUpdate(BATTERY_POS, level.getBlockState(BATTERY_POS).setValue(BatteryBlock.ON, on)));
	}

	/** Hits the zombie as soon as it is close enough. */
	private void hitZombie() {
		waitUntil(level -> zombie(level).distanceTo(player()) < 2.6F, 100, "The zombie does not come");
		lookAt(onServer(level -> zombie(level).getBoundingBox().getCenter()));
		context.waitTick();
		context.getInput().pressKey(options -> options.keyAttack);
	}

	/** One zombie after the other, until there is no lightning left in the sword. */
	private void fightZombies() {
		check(strikes() == 5, "There is no charged sword");
		stand(new BlockPos(0, FLOOR, -11));
		server(level -> player().setHealth(player().getMaxHealth()));
		int damage = onServer(level -> player().getMainHandItem().getDamageValue());

		for (int left = 5; left > 0; left--) {
			// A new one each time, because the last one can't be stunned again so soon.
			server(level -> {
				all(level, Zombie.class).forEach(Entity::discard);
				player().setHealth(player().getMaxHealth());
				Zombie zombie = spawn(level, EntityTypes.ZOMBIE, new Vec3(0.5, FLOOR, -7.5), 180.0F);
				// Or it would burn.
				zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
				zombie.setTarget(player());
			});
			hitZombie();

			if (left == 5) {
				filmStun();
				float health = onServer(level -> zombie(level).getHealth());
				hitZombie();
				context.waitTicks(5);
				check(onServer(level -> zombie(level).getHealth() < health && !zombie(level).hasEffect(Lightning.SHOCKED)), "The second blow should only hurt");
			}

			context.waitTicks(14);

			check(strikes() == left - 1, strikes() + " strikes left after a blow instead of " + (left - 1));
		}

		check(!onServer(level -> player().getMainHandItem().has(Lightning.CHARGE)), "The charge should be gone");
		check(onServer(level -> player().getMainHandItem().getDamageValue()) == damage + 6, "The sword should wear out as always");
		photographWithHud("sword-without-charge");
		server(level -> all(level, Zombie.class).forEach(Entity::discard));
	}

	private void filmStun() {
		Vec3[] place = {null};
		double[] moved = {0.0};
		int[] ticks = {0};
		float health = onServer(level -> player().getHealth());
		boolean[] hurt = {false};
		film("stunned-zombie", 40, 2, level -> {
			Zombie zombie = zombie(level);

			if (zombie.hasEffect(Lightning.SHOCKED)) {
				place[0] = place[0] == null ? zombie.position() : place[0];
				moved[0] = Math.max(moved[0], zombie.position().distanceTo(place[0]));
				hurt[0] |= player().getHealth() < health;
				ticks[0]++;
			}

			return false;
		});
		System.out.println("PLAYTHROUGH measured: the zombie was stunned for " + ticks[0] + " ticks and moved " + moved[0] + " blocks");
		check(ticks[0] >= ChargedWeapons.SHOCK_TICKS - 3 && ticks[0] <= ChargedWeapons.SHOCK_TICKS + 1, "It was stunned for " + ticks[0] + " ticks");
		check(moved[0] < 0.1, "It moved " + moved[0] + " blocks");
		check(!hurt[0], "It attacked");
	}

	// Being hit by a charged sword

	private static final List<Function<Options, KeyMapping>> KEYS = List.of(options -> options.keyUp, options -> options.keySprint, options -> options.keyJump,
			options -> options.keyUse, options -> options.keyAttack);

	private void releaseKeys() {
		KEYS.forEach(key -> context.getInput().releaseKey(key));
		context.getInput().releaseKey(InputConstants.KEY_T);
	}

	/** Another player hits this one, who then is stunned. */
	private void beHit() {
		server(level -> {
			FakePlayer attacker = FakePlayer.get(level);
			attacker.snapTo(player().position().add(1.5, 0.0, 0.0));
			attacker.setItemInHand(InteractionHand.MAIN_HAND, charged(Items.IRON_SWORD));
			player().setHealth(player().getMaxHealth());
			player().damageCooldownTime = 0;
			attacker.attack(player());
			check(player().getHealth() < player().getMaxHealth(), "The blow did not hurt");
			check(ShockEffect.isShocked(player()), "The player was not stunned");
		});
	}

	/** Until the player can be stunned again. */
	private void recover() {
		releaseKeys();
		context.waitTicks(ChargedWeapons.SHOCK_TICKS + ChargedWeapons.RECOVERY_TICKS + 5);
	}

	private Vec3 clientPosition() {
		return context.computeOnClient(client -> client.player.position());
	}

	private static double distance(Vec3 from, Vec3 to) {
		return Math.max(from.subtract(to).horizontalDistance(), to.y - from.y);
	}

	/** Runs, jumps, throws and punches all at once. */
	private void beStunnedWithKeysDown() {
		arena();
		stand(new BlockPos(0, FLOOR, -13));
		context.getInput().lookAt(0.0F, 0.0F);
		hold(new ItemStack(Items.SNOWBALL, 16));
		KEYS.forEach(key -> context.getInput().holdKey(key));
		context.waitTicks(15);
		check(clientPosition().z > -11.5, "The player did not run");
		check(onServer(level -> player().getMainHandItem().getCount()) < 16, "The player did not throw anything");
		float view = context.computeOnClient(client -> client.player.getFieldOfViewModifier(true, 1.0F));
		beHit();
		Vec3 hit = clientPosition();
		context.waitTicks(3);
		Vec3 start = clientPosition();
		int count = onServer(level -> player().getMainHandItem().getCount());
		double moved = 0.0;
		int ticks = 3;

		while (context.computeOnClient(client -> ShockEffect.isShocked(client.player)) && ticks < 60) {
			moved = Math.max(moved, distance(start, clientPosition()));
			int now = onServer(level -> player().getMainHandItem().getCount());
			int seen = context.computeOnClient(client -> client.player.getMainHandItem().getCount());
			float stunnedView = context.computeOnClient(client -> client.player.getFieldOfViewModifier(true, 1.0F));
			check(now == count && seen == count, "There were " + count + " snowballs, and now " + now + " on the server and " + seen + " on the client");
			check(stunnedView == 1.0F, "The view is zoomed by " + stunnedView);
			check(!context.computeOnClient(client -> client.player.isSprinting()), "The player still sprints");
			context.waitTick();
			ticks++;
		}

		System.out.println("PLAYTHROUGH measured: a running player slid " + distance(hit, start) + " blocks, stood still for " + ticks + " ticks and moved " + moved + " blocks. The view was zoomed by " + view + " before");
		check(ticks >= ChargedWeapons.SHOCK_TICKS - 2 && ticks <= ChargedWeapons.SHOCK_TICKS + 4, "It took " + ticks + " ticks");
		check(distance(hit, start) < 0.5 && moved < 0.01, "The player moved " + distance(hit, start) + " blocks and then " + moved);
		check(onServer(level -> player().position()).distanceTo(clientPosition()) < 0.5, "The server thinks the player is somewhere else");
		context.waitTicks(15);
		check(clientPosition().z > start.z + 1.0, "The player does not run again");
		check(onServer(level -> player().getMainHandItem().getCount()) < count, "The player does not throw again");
		recover();
	}

	private void beStunnedWithBow() {
		arena();
		stand(new BlockPos(0, FLOOR, -5));
		context.getInput().lookAt(0.0F, 0.0F);
		hold(new ItemStack(Items.BOW));
		server(level -> player().getInventory().add(new ItemStack(Items.ARROW, 8)));
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(15);
		check(onServer(level -> player().isUsingItem()), "The player did not draw the bow");
		beHit();
		context.waitTicks(3);
		// As if the bow had been drawn just before the news arrived.
		context.runOnClient(client -> client.player.startUsingItem(InteractionHand.MAIN_HAND));
		context.waitTicks(2);

		for (int i = 0; i < 20; i++) {
			check(!onServer(level -> player().isUsingItem()) && !context.computeOnClient(client -> client.player.isUsingItem()), "The bow is still drawn");
			context.waitTick();
		}

		// The player never let go of the key, and draws it again as soon as possible.
		context.waitTicks(35);
		check(onServer(level -> player().isUsingItem() && all(level, AbstractArrow.class).isEmpty()), "The bow should be drawn again, and not have shot yet");
		context.getInput().releaseKey(options -> options.keyUse);
		context.waitTicks(3);
		check(onServer(level -> all(level, AbstractArrow.class).size() == 1), "The bow did not shoot");
		check(onServer(level -> player().getInventory().countItem(Items.ARROW)) == 7 && context.computeOnClient(client -> client.player.getInventory().countItem(Items.ARROW)) == 7, "There should be 7 arrows left");
		recover();
	}

	private void beStunnedWhileDigging() {
		arena();
		stand(new BlockPos(0, FLOOR, 0));
		BlockPos dirt = new BlockPos(0, FLOOR, 2);
		server(level -> level.setBlockAndUpdate(dirt, Blocks.DIRT.defaultBlockState()));
		lookAt(Vec3.atCenterOf(dirt));
		context.waitTicks(3);
		context.getInput().holdKey(options -> options.keyAttack);
		context.waitTicks(5);
		beHit();
		context.waitTicks(ChargedWeapons.SHOCK_TICKS - 3);
		check(blockAt(dirt).is(Blocks.DIRT) && context.computeOnClient(client -> client.level.getBlockState(dirt)).is(Blocks.DIRT), "The player dug on");
		check(!context.computeOnClient(client -> client.gameMode.isDestroying()), "The player still digs");
		context.waitTicks(30);
		check(blockAt(dirt).isAir(), "The player does not dig again");
		recover();
	}

	/** Boats listen to the keys on their own. */
	private void beStunnedInBoat() {
		arena();
		command("fill -3 " + (FLOOR - 1) + " -15 3 " + (FLOOR - 1) + " 15 packed_ice");
		stand(new BlockPos(0, FLOOR, -13));
		server(level -> check(player().startRiding(spawn(level, EntityTypes.OAK_BOAT, new Vec3(0.5, FLOOR, -12.5), 0.0F)), "The player did not get into the boat"));
		context.waitTicks(3);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(8);
		check(isRowing(), "The player does not row");
		beHit();
		context.waitTicks(3);

		for (int i = 0; i < 20; i++) {
			check(!isRowing(), "The player still rows");
			context.waitTick();
		}

		context.waitTicks(15);
		check(isRowing(), "The player does not row again");
		server(level -> player().stopRiding());
		recover();
	}

	private boolean isRowing() {
		return context.computeOnClient(client -> client.player.getVehicle() instanceof AbstractBoat boat && boat.getPaddleState(AbstractBoat.PADDLE_LEFT));
	}

	/** A horse that was about to jump must not do so by itself, no matter which of the two is stunned. */
	private void beStunnedOnHorse() {
		for (boolean hitRider : List.of(true, false)) {
			arena();
			stand(new BlockPos(0, FLOOR, -5));
			server(level -> {
				Horse horse = spawn(level, EntityTypes.HORSE, new Vec3(0.5, FLOOR, -4.5), 0.0F);
				horse.setTamed(true);
				horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
				check(player().startRiding(horse), "The player did not get onto the horse");
			});
			context.waitTicks(10);
			context.getInput().holdKey(options -> options.keyJump);
			context.waitTicks(8);
			check(context.computeOnClient(client -> client.player.getJumpRidingScale()) > 0.0F, "The horse does not get ready to jump");

			if (hitRider) {
				beHit();
			} else {
				server(level -> {
					FakePlayer attacker = FakePlayer.get(level);
					attacker.snapTo(player().position().add(1.5, 0.0, 0.0));
					attacker.setItemInHand(InteractionHand.MAIN_HAND, charged(Items.IRON_SWORD));
					attacker.attack(player().getVehicle());
					check(player().getVehicle() instanceof Horse horse && ShockEffect.isShocked(horse), "The horse was not stunned");
				});
			}

			context.waitTicks(5);
			context.getInput().releaseKey(options -> options.keyJump);
			double start = clientPosition().y;
			double highest = highestDuring(60);
			check(highest < start + 0.1, (hitRider ? "Its rider was stunned" : "It was stunned") + ", and then the horse jumped " + (highest - start) + " blocks by itself");
			context.getInput().holdKey(options -> options.keyJump);
			context.waitTicks(10);
			context.getInput().releaseKey(options -> options.keyJump);
			highest = highestDuring(20);
			check(highest > start + 0.5, "The horse does not jump any more");
			server(level -> player().stopRiding());
			recover();
		}
	}

	private double highestDuring(int ticks) {
		double highest = clientPosition().y;

		for (int i = 0; i < ticks; i++) {
			context.waitTick();
			highest = Math.max(highest, clientPosition().y);
		}

		return highest;
	}

	private void beStunnedInAir() {
		arena();
		stand(new BlockPos(0, FLOOR + 5, 0));
		beHit();
		context.waitTicks(ChargedWeapons.SHOCK_TICKS - 5);
		check(context.computeOnClient(client -> client.player.onGround() && ShockEffect.isShocked(client.player)), "The player hangs in the air at " + clientPosition());
		recover();
	}

	private void filmBeingStunned() {
		arena();

		for (CameraType camera : List.of(CameraType.FIRST_PERSON, CameraType.THIRD_PERSON_FRONT)) {
			stand(new BlockPos(0, FLOOR, 0));
			context.getInput().lookAt(0.0F, 10.0F);
			context.runOnClient(client -> client.options.setCameraType(camera));
			context.waitTicks(3);
			beHit();
			context.waitTicks(3);
			photographWithHud("stunned-player-" + camera.name().toLowerCase(Locale.ROOT).replace('_', '-'));
			film("stunned-player-" + camera.name().toLowerCase(Locale.ROOT).replace('_', '-'), 36, 1);
			recover();
		}

		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));

		// The inventory still opens, and shows what is going on.
		beHit();
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(3);
		check(context.computeOnClient(client -> client.gui.screen() != null), "The inventory did not open");
		photographWithHud("stunned-player-inventory");
		context.setScreen(() -> null);
		recover();
	}

	private static Zombie zombie(ServerLevel level) {
		return all(level, Zombie.class).stream().filter(Entity::isAlive).findFirst().orElseThrow(() -> new AssertionError("There is no zombie"));
	}

	/** From where the lever, the button and the floor behind them are all in view. */
	private void switchLeverAndResistor() {
		command("time set noon");
		hold(ItemStack.EMPTY);
		stand(LEVER_POS.offset(1, 0, -3));
		Vec3 lever = Vec3.atBottomCenterOf(LEVER_POS).add(0.0, 0.2, 0.0);
		Vec3 button = Vec3.atBottomCenterOf(BUTTON_POS).add(0.0, 0.05, 0.0);
		int full = charge();
		clickOn(lever);
		check(blockAt(LEVER_POS).getValue(LeverBlock.POWERED), "The lever is off");
		context.waitTicks(30);
		check(!isElectrified(), "The resistor should be closed");
		check(charge() == full, "The battery runs down for nothing");
		photographResistor("resistor-closed");

		stand(BUTTON_POS.offset(-1, 0, -3));
		clickOnAndFilm(button, "resistor-button");
		check(blockAt(RESISTOR_POS).getValue(ResistorBlock.OPEN), "The button did not open the resistor");
		check(isElectrified(), "The floor should be electrified");
		check(charge() < full, "The battery does not run down");
		context.waitTicks(20);
		check(blockAt(RESISTOR_POS).getValue(ResistorBlock.OPEN), "It should stay open when the button comes up again");
		clickOn(button);
		check(!blockAt(RESISTOR_POS).getValue(ResistorBlock.OPEN), "The second press should close it");
		waitUntil(level -> all(level, ElectrifiedFloor.class).isEmpty(), 40, "The floor stays electrified");
		context.waitTicks(25);
		clickOn(button);
		// While the button is still down, so that the dust and the redstone sides glow.
		photographResistor("resistor-open");
		waitUntil(level -> !all(level, ElectrifiedFloor.class).isEmpty(), 40, "The third press should open it again");

		stand(LEVER_POS.offset(1, 0, -3));
		clickOnAndFilm(lever, "lever-off");
		check(!isElectrified(), "The floor stays electrified without the lever");
		check(onServer(level -> isDark(level, this.outputWires)), "Some wires stay lit");
		clickOnAndFilm(lever, "lever-on");
		check(isElectrified(), "The lever should switch it on again");
	}

	/** Close up, with the wire and the dust beside it. */
	private void photographResistor(String name) {
		fly(RESISTOR_POS.getX() + 1.9, FLOOR, RESISTOR_POS.getZ() - 1.4, 35.0F);
		lookAt(Vec3.atBottomCenterOf(RESISTOR_POS).add(0.0, 0.2, 0.0));
		photograph(name);
	}

	private void clickOnAndFilm(Vec3 target, String clip) {
		lookAt(target);
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyUse);
		film(clip, 40, 1);
	}

	private void switchBattery() {
		stand(BATTERY_POS.north(3));
		Vec3 battery = Vec3.atCenterOf(BATTERY_POS);
		// A block in the hand is placed instead.
		hold(new ItemStack(Items.COBBLESTONE));
		clickOn(battery);
		check(blockAt(BATTERY_POS.north()).is(Blocks.COBBLESTONE) && blockAt(BATTERY_POS).getValue(BatteryBlock.ON), "Blocks can't be placed against it");
		server(level -> level.removeBlock(BATTERY_POS.north(), false));
		hold(ItemStack.EMPTY);
		clickOn(battery);
		photographWithHud("battery-off");
		check(!blockAt(BATTERY_POS).getValue(BatteryBlock.ON), "It is still on");
		waitUntil(level -> all(level, ElectrifiedFloor.class).isEmpty(), 40, "The floor stays electrified");
		int left = charge();
		context.waitTicks(20);
		check(charge() == left, "It runs down while it is off");
		check(onServer(level -> isDark(level, this.outputWires)), "Some wires stay lit");
		clickOn(battery);
		photographWithHud("battery-on");
		check(blockAt(BATTERY_POS).getValue(BatteryBlock.ON), "It is still off");
		waitUntil(level -> !all(level, ElectrifiedFloor.class).isEmpty(), 40, "The floor should be electrified again");
	}

	private void walkOverFloor() {
		fly(COPPER_CORNER.getX() + 3.0, FLOOR + 4.0, 0.5, 60.0F);
		context.waitTicks(5);
		context.getInput().pressKey(InputConstants.KEY_F1);
		film("floor-from-above", 50, 1);
		context.getInput().pressKey(InputConstants.KEY_F1);

		// In survival it hurts, and it may freeze the player for a moment.
		stand(new BlockPos(8, FLOOR, 0));
		server(level -> {
			player().setHealth(player().getMaxHealth());
			player().getFoodData().setFoodLevel(20);
		});
		context.getInput().lookAt(0.0F, 30.0F);
		context.waitTicks(2);
		float[] health = {20.0F};
		int[] frozen = {0};
		double[] last = {0.0};
		double[] slowest = {1.0};
		// For how long nothing should have held the player back. It takes a moment to get going.
		int[] free = {0};
		context.getInput().holdKey(options -> options.keyUp);
		film("walking-over-floor", 80, 1, level -> {
			health[0] = Math.min(health[0], player().getHealth());
			double z = Minecraft.getInstance().player.getZ();
			boolean isFrozen = ShockEffect.isShocked(player());
			frozen[0] += isFrozen ? 1 : 0;
			free[0] = isFrozen ? 0 : free[0] + 1;

			if (free[0] > 12) {
				slowest[0] = Math.min(slowest[0], z - last[0]);
			}

			last[0] = z;
			// Someone who is never frozen would walk over the edge.
			return z > 14.5;
		});
		context.getInput().releaseKey(options -> options.keyUp);
		double z = onServer(level -> player().getZ());
		System.out.println("PLAYTHROUGH measured: walked to z=" + z + ", was frozen for " + frozen[0] + " ticks and had " + health[0] + " health at worst. Without being frozen it was never slower than " + slowest[0] + " blocks in a tick");
		// Nobody walks faster than 0.216 blocks in a tick.
		check(slowest[0] > 0.2, "The hits slow down to " + slowest[0]);
		check(z > 8.0, "The player only got to z=" + z);
		check(health[0] < 20.0F && health[0] > 8.0F, "The floor left " + health[0] + " health");

		// In creative mode it does nothing.
		stand(new BlockPos(6, FLOOR, 5));
		server(level -> {
			player().setGameMode(GameType.CREATIVE);
			player().setHealth(player().getMaxHealth());
			player().removeAllEffects();
		});

		for (int i = 0; i < 50; i++) {
			context.waitTick();
			check(onServer(level -> player().getHealth() == player().getMaxHealth() && !ShockEffect.isShocked(player())), "It hurts in creative mode");
		}
	}

	private record FloorFilm(String name, String block, boolean night) {
	}

	/** Seen from the side: it walks on, gets hurt again and again, and sometimes can't move for a moment. */
	private void walkMobsOverFloor() {
		for (FloorFilm film : List.of(new FloorFilm("mob-on-floor", "copper_block", false), new FloorFilm("mob-on-floor-at-night", "copper_block", true),
				new FloorFilm("mob-on-iron-floor", "iron_block", false), new FloorFilm("mob-on-gold-floor", "gold_block", false), new FloorFilm("mob-on-netherite-floor", "netherite_block", false))) {
			arena();
			command("time set " + (film.night() ? "midnight" : "noon"));
			command("fill -3 " + (FLOOR - 1) + " 1 2 " + (FLOOR - 1) + " 6 " + film.block());
			fly(0.0, FLOOR + 1.2, -1.6, 25.0F);
			server(level -> {
				// Zombies burn in the sun.
				EntityType<? extends Zombie> type = film.night() ? EntityTypes.ZOMBIE : EntityTypes.HUSK;
				spawn(level, type, new Vec3(-5.0, FLOOR, 3.5), -90.0F);
				ElectrifiedFloor.power(level, List.of(new BlockPos(0, FLOOR - 1, 3)), 1000);
			});
			context.waitTicks(5);
			context.getInput().pressKey(InputConstants.KEY_F1);
			float[] health = {20.0F};
			double[] farthest = {-5.0};
			int[] frozen = {0};
			boolean[] died = {false};
			film(film.name(), 160, 1, level -> {
				if (all(level, Zombie.class).stream().noneMatch(Entity::isAlive)) {
					died[0] = true;
					return true;
				}

				Zombie zombie = zombie(level);
				zombie.getNavigation().moveTo(5.5, FLOOR, 3.5, 1.0);
				health[0] = Math.min(health[0], zombie.getHealth());
				farthest[0] = Math.max(farthest[0], zombie.getX());
				frozen[0] += ShockEffect.isShocked(zombie) ? 1 : 0;
				return farthest[0] > 5.0;
			});
			context.getInput().pressKey(InputConstants.KEY_F1);
			System.out.println("PLAYTHROUGH measured: a mob on a floor of " + film.block() + " got to x=" + farthest[0] + ", was frozen for " + frozen[0] + " ticks and had " + health[0] + " health at worst");
			check(health[0] < 20.0F, "The floor did not hurt the mob");
			check(farthest[0] > 2.0 || died[0], "It only got to x=" + farthest[0]);
		}
	}

	/** Close up, with its health above its head: it walks up and down on the floor until that kills it. */
	private void walkMobToDeath() {
		arena();
		command("fill -3 " + (FLOOR - 1) + " 1 2 " + (FLOOR - 1) + " 6 copper_block");
		fly(0.0, FLOOR + 0.9, -0.6, 18.0F);
		server(level -> {
			spawn(level, EntityTypes.HUSK, new Vec3(-4.0, FLOOR, 3.0), -90.0F).setCustomNameVisible(true);
			ElectrifiedFloor.power(level, List.of(new BlockPos(0, FLOOR - 1, 3)), 1000);
		});
		context.waitTicks(5);
		int[] frozen = {0};
		boolean[] back = {false};
		double[] moved = {0.0};
		Vec3[] place = {null};
		film("damage-on-floor", 300, 1, level -> {
			List<Zombie> zombies = all(level, Zombie.class);

			// Until it has fallen over.
			if (zombies.isEmpty()) {
				return true;
			}

			Zombie zombie = zombies.getFirst();
			boolean isFrozen = zombie.isAlive() && ShockEffect.isShocked(zombie);
			back[0] = back[0] ? zombie.getX() > -1.8 : zombie.getX() > 1.3;
			zombie.getNavigation().moveTo(back[0] ? -2.5 : 2.0, FLOOR, 3.0, 1.0);
			zombie.setCustomName(Component.literal("%.1f / 20".formatted(zombie.getHealth()) + (isFrozen ? "  FROZEN" : "")).withStyle(isFrozen ? ChatFormatting.AQUA : ChatFormatting.WHITE));
			frozen[0] += isFrozen ? 1 : 0;
			place[0] = isFrozen ? place[0] == null ? zombie.position() : place[0] : null;
			moved[0] = isFrozen ? Math.max(moved[0], place[0].distanceTo(zombie.position())) : moved[0];
			return false;
		});
		System.out.println("PLAYTHROUGH measured: a mob that stayed on the floor was frozen for " + frozen[0] + " ticks and moved " + moved[0] + " blocks meanwhile");
		check(onServer(level -> all(level, Zombie.class).isEmpty()), "It survived");
		check(moved[0] < 0.1, "It moved " + moved[0] + " blocks while it was frozen");
	}

	/** One husk on each, which can neither walk nor die. Above its head stands how many times it was stunned. */
	private void compareMetals() {
		arena();
		List<String> metals = List.of("copper", "gold", "netherite");

		for (int i = 0; i < metals.size(); i++) {
			command("fill %d %d 1 %d %d 4 %s_block".formatted(1 - 2 * i, FLOOR - 1, 2 - 2 * i, FLOOR - 1, metals.get(i)));
		}

		fly(0.0, FLOOR + 0.6, -1.3, 17.0F);
		server(level -> {
			for (int i = 0; i < metals.size(); i++) {
				Zombie husk = spawn(level, EntityTypes.HUSK, new Vec3(2.0 - 2 * i, FLOOR, 2.6), 180.0F);
				husk.removeFreeWill();
				husk.setCustomNameVisible(true);
			}

			ElectrifiedFloor.power(level, List.of(new BlockPos(0, FLOOR - 1, 3)), 1000);
		});
		context.waitTicks(3);
		int[] times = new int[metals.size()];
		boolean[] was = new boolean[metals.size()];
		film("metals-on-floor", 200, 1, level -> {
			for (Zombie husk : all(level, Zombie.class)) {
				int i = (int) Math.round((2.0 - husk.getX()) / 2.0);
				boolean now = ShockEffect.isShocked(husk);
				times[i] += now && !was[i] ? 1 : 0;
				was[i] = now;
				husk.setHealth(husk.getMaxHealth());
				husk.setCustomName(Component.literal(metals.get(i) + ": " + times[i]).withStyle(now ? ChatFormatting.AQUA : ChatFormatting.WHITE));
			}

			return false;
		});
		System.out.println("PLAYTHROUGH measured: in ten seconds copper, gold and netherite stunned " + times[0] + ", " + times[1] + " and " + times[2] + " times");
		check(times[0] + times[1] + times[2] > 0, "Nobody was stunned");
	}

	// The hammer

	private static ItemStack hammer(int slams) {
		ItemStack hammer = new ItemStack(Lightning.THORS_HAMMER);

		if (slams > 0) {
			hammer.set(Lightning.CHARGE, new LightningCharge(slams, ThorsHammerItem.MOST_SLAMS));
		}

		return hammer;
	}

	private int slams() {
		return onServer(level -> ThorsHammerItem.slamsIn(player().getMainHandItem()));
	}

	private boolean holdsHammer() {
		return onServer(level -> player().getMainHandItem().is(Lightning.THORS_HAMMER.asItem()));
	}

	/** Husks that only fall and get pushed. */
	private void spawnHusks(Vec3... places) {
		server(level -> {
			for (Vec3 place : places) {
				spawn(level, EntityTypes.HUSK, place, 180.0F).removeFreeWill();
			}
		});
		context.waitTicks(5);
	}

	private int hurtHusks() {
		return onServer(level -> (int) all(level, Husk.class).stream().filter(husk -> husk.getHealth() < husk.getMaxHealth()).count());
	}

	private void setCamera(CameraType camera) {
		context.runOnClient(client -> client.options.setCameraType(camera));
		context.waitTicks(2);
	}

	private boolean isChatOpen() {
		return context.computeOnClient(client -> client.gui.screen() instanceof ChatScreen);
	}

	/** In first person, from outside, on the ground, in a frame, and as a block. */
	private void photographHammer() {
		arena();
		command("fill -4 " + FLOOR + " 6 4 " + (FLOOR + 5) + " 6 spruce_planks");
		stand(new BlockPos(0, FLOOR, 0));

		for (int slams : new int[] {0, ThorsHammerItem.MOST_SLAMS}) {
			String name = slams == 0 ? "hammer" : "hammer-charged";
			hold(hammer(slams));
			context.getInput().lookAt(0.0F, 5.0F);
			context.waitTicks(20);

			if (slams == 0) {
				photographWithHud(name + "-in-hand");
			} else {
				film(name + "-in-hand", 30, 1);
			}

			context.getInput().lookAt(140.0F, 0.0F);
			setCamera(CameraType.THIRD_PERSON_FRONT);
			context.waitTicks(10);
			photographWithHud(name + "-from-the-front");
			setCamera(CameraType.THIRD_PERSON_BACK);
			context.getInput().lookAt(20.0F, 10.0F);
			context.waitTicks(10);
			photographWithHud(name + "-from-behind");
			setCamera(CameraType.FIRST_PERSON);
		}

		arena();
		command("fill -4 " + FLOOR + " 4 4 " + (FLOOR + 3) + " 4 spruce_planks");
		server(level -> {
			show(level, hammer(0), 1);
			show(level, hammer(ThorsHammerItem.MOST_SLAMS), -1);
		});
		check(blockAt(new BlockPos(2, FLOOR, 1)).is(Lightning.THORS_HAMMER) && blockAt(new BlockPos(-2, FLOOR, 1)).getValue(ThorsHammerBlock.LIT), "The hammers do not stand there");
		fly(0.5, FLOOR, -2.0, 15.0F);
		context.waitTicks(10);
		film("hammers-in-the-world", 24, 1);
		command("time set midnight");
		fly(-0.9, FLOOR - 0.4, -0.7, 28.0F);
		context.waitTicks(15);
		context.getInput().pressKey(InputConstants.KEY_F1);
		film("hammer-charged-at-night", 30, 1);
		context.getInput().pressKey(InputConstants.KEY_F1);
		command("time set noon");
	}

	/** On the ground, in a frame, and as a block. The wall for the frame is there already. */
	private static void show(ServerLevel level, ItemStack hammer, int x) {
		ItemEntity dropped = new ItemEntity(level, x + 0.5, FLOOR, 2.0, hammer.copy(), 0.0, 0.0, 0.0);
		dropped.setNeverPickUp();
		level.addFreshEntity(dropped);
		ItemFrame frame = new ItemFrame(level, new BlockPos(x, FLOOR + 1, 3), Direction.NORTH);
		frame.setItem(hammer.copy(), false);
		level.addFreshEntity(frame);
		BlockPos below = new BlockPos(2 * x, FLOOR - 1, 1);

		// Nobody can put a broken one down, but in an older world one may still stand there.
		if (BrokenItems.isBroken(hammer)) {
			level.setBlockAndUpdate(below.above(), Lightning.THORS_HAMMER.defaultBlockState());
			level.getBlockEntity(below.above()).applyComponentsFromItemStack(hammer);
			return;
		}

		hammer.useOn(new UseOnContext(level, null, InteractionHand.MAIN_HAND, hammer, new BlockHitResult(Vec3.upFromBottomCenterOf(below, 1.0), Direction.UP, below, false)));
	}

	private void throwHammer() {
		for (CameraType camera : List.of(CameraType.FIRST_PERSON, CameraType.THIRD_PERSON_BACK)) {
			arena();
			boolean first = camera == CameraType.FIRST_PERSON;
			spawnHusks(new Vec3(0.5, FLOOR, 2.5), new Vec3(4.5, FLOOR, 4.5), new Vec3(-3.5, FLOOR, 5.5), new Vec3(-8.5, FLOOR, 6.5));
			stand(new BlockPos(0, FLOOR, -5));
			hold(hammer(first ? 0 : 1));
			setCamera(camera);
			lookAt(new Vec3(0.5, FLOOR + 1.2, 2.5));
			context.waitTicks(5);
			context.getInput().pressKey(options -> options.keyUse);
			boolean[] flew = {false};
			int[] back = {0};
			film(first ? "hammer-throw" : "hammer-throw-from-behind", 45, 2, level -> {
				flew[0] |= !all(level, ThrownHammer.class).isEmpty();
				// Clients see it a little later, and then it still flies into the hand.
				return flew[0] && all(level, ThrownHammer.class).isEmpty() && ++back[0] > 7;
			});
			context.waitTicks(3);
			photographWithHud(first ? "hammer-is-back" : "hammer-is-back-from-behind");
			setCamera(CameraType.FIRST_PERSON);
			check(flew[0], "It was not thrown");
			check(hurtHusks() == ThrownHammer.MOST_HITS, "It hit " + hurtHusks() + " husks");
			check(holdsHammer() && slams() == (first ? 0 : 1), "It did not come back: " + onServer(level -> player().getMainHandItem()));
			check(context.computeOnClient(client -> client.player.getMainHandItem().is(Lightning.THORS_HAMMER.asItem())), "The client does not know that it is back");
		}
	}

	/** Up into the sky, at the ground in front of a wall, and over and over again with the button held down. */
	private void throwHammerAtNothing() {
		arena();
		command("fill -4 " + FLOOR + " 3 4 " + (FLOOR + 4) + " 3 stone");
		stand(new BlockPos(0, FLOOR, -5));
		hold(hammer(0));

		for (float pitch : new float[] {-80.0F, 5.0F}) {
			context.getInput().lookAt(0.0F, pitch);
			context.waitTicks(12);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(3);
			check(!holdsHammer(), "It was not thrown");
			waitUntil(level -> holdsHammer(), 150, "It did not come back from " + pitch);
			context.waitTicks(25);
		}

		// The other hand must not put down a torch while the hammer is away.
		server(level -> player().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH, 8)));
		context.getInput().lookAt(0.0F, 35.0F);
		context.waitTicks(3);
		context.getInput().holdKeyFor(options -> options.keyUse, 50);
		waitUntil(level -> holdsHammer(), 100, "It did not come back");
		context.waitTicks(2);
		check(context.computeOnClient(client -> client.player.getCooldowns().isOnCooldown(client.player.getMainHandItem())), "It does not rest when it is back");
		photographWithHud("hammer-rests");
		int torches = onServer(level -> player().getOffhandItem().getCount());
		check(torches == 8, "It put down " + (8 - torches) + " torches");
		check(onServer(level -> player().getInventory().countItem(Lightning.THORS_HAMMER.asItem())) == 1, "There are several hammers now");
		int wear = onServer(level -> player().getMainHandItem().getDamageValue());
		System.out.println("PLAYTHROUGH measured: thrown " + wear + " times altogether");
		// Two times alone, and two times while the button was held.
		check(wear == 4, "It was thrown " + wear + " times");
		context.waitTicks(20);
	}

	/** With real lightning, a rod beside it, and real clicks. */
	private void putHammerDown() {
		arena();
		BlockPos pos = new BlockPos(0, FLOOR, -2);
		build(ROD, pos.east());
		stand(new BlockPos(0, FLOOR, -5));
		hold(hammer(0));
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		clickOn(Vec3.atBottomCenterOf(pos));
		context.getInput().releaseKey(options -> options.keyShift);
		check(blockAt(pos).is(Lightning.THORS_HAMMER) && !holdsHammer(), "It was not put down");
		photographWithHud("hammer-put-down");
		server(level -> {
			player().setGameMode(GameType.CREATIVE);
			LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.COMMAND);
			bolt.snapTo(Vec3.atBottomCenterOf(pos.east().above()));
			level.addFreshEntity(bolt);
		});
		film("hammer-struck-by-lightning", 30, 1);
		check(blockAt(pos).getValue(ThorsHammerBlock.LIT), "It got no charge");
		stand(new BlockPos(0, FLOOR, -5));
		command("fill -15 " + FLOOR + " -15 15 " + (FLOOR + 1) + " 15 air replace fire");
		hold(ItemStack.EMPTY);
		clickOn(Vec3.atBottomCenterOf(pos).add(0.0, 0.3, 0.0));
		check(blockAt(pos).isAir() && holdsHammer() && slams() == ThorsHammerItem.MOST_SLAMS, "It was picked up as " + onServer(level -> player().getMainHandItem()));
		photographWithHud("hammer-picked-up");
	}

	private void chargeHammerInHand() {
		arena();
		BlockPos battery = new BlockPos(-1, FLOOR, -2);
		BlockPos coil = new BlockPos(1, FLOOR, -2);
		build(Lightning.BATTERY, battery);
		build(Lightning.TESLA_COIL, coil);
		server(level -> {
			LightningNetwork.strike(level, battery);
			LightningNetwork.strike(level, coil);
		});
		stand(new BlockPos(0, FLOOR, -4));
		hold(hammer(0));
		clickOn(Vec3.atCenterOf(battery));
		photographWithHud("hammer-at-battery");
		check(holdsHammer() && slams() == 0, "The battery charged it with " + slams());
		check(onServer(level -> ((BatteryBlockEntity) level.getBlockEntity(battery)).getCharge()) == BatteryBlockEntity.STRIKE, "The battery lost its charge");
		clickOn(Vec3.atCenterOf(coil));
		photographWithHud("hammer-charged-at-coil");
		check(slams() == ThorsHammerItem.MOST_SLAMS, "It has " + slams() + " slams");
		check(!blockAt(coil).getValue(TeslaCoilBlock.LIT), "The coil should be empty");
		server(level -> LightningNetwork.strike(level, coil));
		clickOn(Vec3.atCenterOf(coil));
		photographWithHud("hammer-is-full");
		check(blockAt(coil).getValue(TeslaCoilBlock.LIT), "A full hammer took more");
	}

	/** From the battery through wires into the coil, and from there into a hammer that stands on the ground. */
	private void chargeHammerThroughCoil() {
		arena();
		BlockPos battery = new BlockPos(3, FLOOR, 0);
		BlockPos coil = new BlockPos(0, FLOOR, 0);
		BlockPos hammer = new BlockPos(-3, FLOOR, 0);
		build(Lightning.BATTERY, battery);
		build(Lightning.TESLA_COIL, coil);
		List<BlockPos> wires = List.of(battery.west(), coil.east(), coil.west(), hammer.east());
		wires.forEach(wire -> build(Lightning.COPPER_WIRE, wire));
		stand(hammer.north(2));
		hold(hammer(0));
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		clickOn(Vec3.atBottomCenterOf(hammer));
		context.getInput().releaseKey(options -> options.keyShift);
		check(blockAt(hammer).is(Lightning.THORS_HAMMER) && !holdsHammer(), "It was not put down");
		fly(0.5, FLOOR + 0.5, -2.1, 35.0F);
		context.waitTicks(10);
		context.getInput().pressKey(InputConstants.KEY_F1);
		server(level -> LightningNetwork.strike(level, battery));
		film("battery-coil-hammer", 100, 1);
		context.getInput().pressKey(InputConstants.KEY_F1);
		check(blockAt(hammer).getValue(ThorsHammerBlock.LIT), "The hammer has no charge");
		check(!blockAt(coil).getValue(TeslaCoilBlock.LIT), "The coil should be empty again");
		check(onServer(level -> ((BatteryBlockEntity) level.getBlockEntity(battery)).getCharge()) == 0, "The battery should be empty");
		check(onServer(level -> isDark(level, wires)), "Some wires stay lit");
	}

	/** The key moves the charge into the hammer, and only the next press slams the ground. */
	private void chargeHammerWithKey() {
		arena();
		BlockPos coil = new BlockPos(0, FLOOR, -1);
		build(Lightning.TESLA_COIL, coil);
		stand(new BlockPos(0, FLOOR, -4));
		hold(hammer(0));
		lookAt(Vec3.atCenterOf(coil));
		context.waitTicks(3);
		context.getInput().pressKey(InputConstants.KEY_T);
		context.waitTicks(3);
		photographWithHud("key-at-empty-coil");
		check(!isChatOpen() && slams() == 0, "An empty coil opened the chat or gave " + slams() + " slams");

		server(level -> LightningNetwork.strike(level, coil));
		// Until the message is gone.
		context.waitTicks(70);
		film("before-with-key", 16, 1);
		context.getInput().holdKey(InputConstants.KEY_T);
		film("charge-with-key", 40, 1);
		check(!isChatOpen(), "The chat opened");
		check(slams() == ThorsHammerItem.MOST_SLAMS, "It has " + slams() + " slams");
		check(!blockAt(coil).getValue(TeslaCoilBlock.LIT), "The coil should be empty");
		context.getInput().releaseKey(InputConstants.KEY_T);
		context.waitTicks(3);
		context.getInput().pressKey(InputConstants.KEY_T);
		film("slam-with-key", 40, 1);
		check(!isChatOpen() && slams() == ThorsHammerItem.MOST_SLAMS - 1, "The next press should slam the ground, but it has " + slams() + " slams");

		// Without a hammer the coil does not matter.
		context.waitTicks(40);
		hold(ItemStack.EMPTY);
		context.getInput().pressKey(InputConstants.KEY_T);
		context.waitTicks(2);
		check(isChatOpen(), "The chat did not open without a hammer");
		context.setScreen(() -> null);
		context.waitTicks(2);
	}

	/** The same key as always, unless a charged hammer is in the hand. */
	private void openChatWithHammer() {
		arena();
		stand(new BlockPos(0, FLOOR, -4));

		for (ItemStack stack : List.of(ItemStack.EMPTY, hammer(0))) {
			hold(stack);
			context.getInput().pressKey(InputConstants.KEY_T);
			context.waitTicks(2);
			check(isChatOpen(), "The chat did not open with " + stack);
			context.setScreen(() -> null);
			context.waitTicks(2);
		}

		// Right after a throw too.
		command("fill -2 " + FLOOR + " -1 2 " + (FLOOR + 3) + " -1 stone");
		context.getInput().lookAt(0.0F, 0.0F);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(3);
		check(!holdsHammer(), "It was not thrown");
		waitUntil(level -> holdsHammer(), 60, "It did not come back");
		context.waitTicks(2);
		check(context.computeOnClient(client -> ThorsHammerItem.rests(client.player)), "It came back too late for this test");
		context.getInput().pressKey(InputConstants.KEY_T);
		context.waitTicks(2);
		check(isChatOpen(), "The chat did not open after a throw");
		context.setScreen(() -> null);
		context.waitTicks(2);
	}

	/** Keyboards repeat a key that is held down. That is only one bolt, and it does not open the chat, not even right after the last charge. */
	private void holdKeyDown() {
		for (int slams : new int[] {2, 1}) {
			arena();
			stand(new BlockPos(0, FLOOR, -4));
			hold(hammer(slams));
			context.waitTicks(40);
			context.getInput().holdKey(InputConstants.KEY_T);

			for (int tick = 0; tick < 80; tick++) {
				context.runOnClient(client -> client.keyboardHandler.keyPress(client.getWindow().handle(), InputConstants.REPEAT, new KeyEvent(InputConstants.KEY_T, InputConstants.KEY_T, 0)));
				context.waitTick();
				check(!isChatOpen(), "The chat opened after " + tick + " ticks with " + slams);
			}

			check(slams() == slams, "It should wait until the key is let go, but it has " + slams() + " charges left of " + slams);
			context.getInput().releaseKey(InputConstants.KEY_T);
			context.waitTicks(5);
			check(slams() == slams - 1, "It has " + slams() + " charges left of " + slams);
			context.getInput().pressKey(InputConstants.KEY_T);
			context.waitTicks(3);
			check(!isChatOpen() && slams() == slams - 1, "The hammer should rest, and the chat should stay closed for a moment");
			context.waitTicks(40);
			context.getInput().pressKey(InputConstants.KEY_T);
			context.waitTicks(GroundSlam.WINDUP + 4);
			check(isChatOpen() == (slams == 1) && slams() == 0, "The next press did not work with " + slams);
			context.setScreen(() -> null);
			context.waitTicks(2);
		}
	}

	/** The hammer is taken in the hand and used in the same tick. The game only then changes the slot. */
	private void useKeyAtOnce() {
		arena();
		stand(new BlockPos(0, FLOOR, -4));

		for (int slams : new int[] {1, 0}) {
			context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
			context.waitTicks(3);
			server(level -> {
				player().getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
				player().getInventory().setItem(1, hammer(slams));
			});
			context.waitTicks(40);
			context.runOnClient(client -> {
				KeyMapping.click(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_2));
				KeyMapping.click(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_T));
			});
			context.waitTicks(GroundSlam.WINDUP + 5);
			check(holdsHammer(), "The hammer should be in the hand");
			check(isChatOpen() == (slams == 0) && slams() == 0, "With " + slams + " charges the chat is " + (isChatOpen() ? "open" : "closed") + ", and it has " + slams() + " left");
			context.setScreen(() -> null);
			context.waitTicks(2);
		}

		// The same in front of a tesla coil.
		BlockPos coil = new BlockPos(0, FLOOR, -1);
		build(Lightning.TESLA_COIL, coil);
		stand(new BlockPos(0, FLOOR, -4));
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(3);
		server(level -> {
			LightningNetwork.strike(level, coil);
			player().getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
			player().getInventory().setItem(1, hammer(0));
		});
		lookAt(Vec3.atCenterOf(coil));
		context.waitTicks(5);
		context.runOnClient(client -> {
			KeyMapping.click(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_2));
			KeyMapping.click(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_T));
		});
		context.waitTicks(5);
		check(!isChatOpen() && holdsHammer() && slams() == ThorsHammerItem.MOST_SLAMS, "At a coil the chat is " + (isChatOpen() ? "open" : "closed") + ", and the hammer has " + slams());
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(2);
		server(level -> player().getInventory().clearContent());
		context.waitTicks(2);
	}

	/** A tap may take a moment. Whoever holds the key longer than that, but not long enough for a bolt, keeps the charge. */
	private void tapSlowly() {
		arena();
		stand(new BlockPos(0, FLOOR, -4));
		hold(hammer(ThorsHammerItem.MOST_SLAMS));
		context.waitTicks(40);
		int left = ThorsHammerItem.MOST_SLAMS;

		for (int ticks : new int[] {1, HammerKey.HOLD_TICKS - 2, HammerKey.HOLD_TICKS + 4}) {
			context.getInput().holdKey(InputConstants.KEY_T);
			context.waitTicks(ticks);
			context.getInput().releaseKey(InputConstants.KEY_T);
			context.waitTicks(GroundSlam.WINDUP + 5);
			left -= ticks < HammerKey.HOLD_TICKS ? 1 : 0;
			check(slams() == left && !isChatOpen(), "After " + ticks + " ticks it has " + slams() + " charges instead of " + left);
			check(onServer(level -> !player().hasAttached(HammerBolt.CHARGING) && all(level, HammerBolt.class).isEmpty()), "After " + ticks + " ticks there is a bolt");
			context.waitTicks(40);
		}
	}

	/** The client thinks that the pause is over, but for the server it is not. */
	private void throwHammerOnSlowServer() {
		arena();
		stand(new BlockPos(0, FLOOR, -5));
		hold(hammer(0));
		context.getInput().lookAt(0.0F, 0.0F);
		server(level -> player().getCooldowns().addCooldown(new ItemStack(Lightning.THORS_HAMMER), 60));
		context.waitTicks(3);
		context.runOnClient(client -> client.player.getCooldowns().removeCooldown(client.player.getCooldowns().getCooldownGroup(new ItemStack(Lightning.THORS_HAMMER))));
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(6);
		check(holdsHammer() && onServer(level -> all(level, ThrownHammer.class).isEmpty()), "The server should not have thrown it");
		check(context.computeOnClient(client -> client.player.getMainHandItem().is(Lightning.THORS_HAMMER.asItem())), "The client does not know that it was not thrown");
		context.waitTicks(60);
	}

	private void slamGround() {
		for (CameraType camera : List.of(CameraType.THIRD_PERSON_BACK, CameraType.FIRST_PERSON)) {
			arena();
			boolean first = camera == CameraType.FIRST_PERSON;
			command("time set " + (first ? "midnight" : "noon"));
			spawnHusks(new Vec3(0.5, FLOOR, 0.0), new Vec3(3.0, FLOOR, -1.0), new Vec3(-2.5, FLOOR, -0.5), new Vec3(0.5, FLOOR, 6.5));
			stand(new BlockPos(0, FLOOR, -3));
			hold(hammer(2));
			setCamera(camera);
			context.getInput().lookAt(first ? 0.0F : 20.0F, 25.0F);
			context.waitTicks(10);
			context.getInput().pressKey(InputConstants.KEY_T);
			film(first ? "ground-slam-at-night" : "ground-slam", 25, 2);
			check(!isChatOpen(), "The chat opened");
			check(slams() == 1, "It has " + slams() + " slams left");
			check(hurtHusks() == 3, "It hurt " + hurtHusks() + " husks");
			check(onServer(level -> player().getHealth() == player().getMaxHealth()), "It hurt the player");
			// Pressed once more too early: neither a slam nor the chat.
			context.getInput().pressKey(InputConstants.KEY_T);
			context.waitTicks(2);
			check(!isChatOpen() && slams() == 1, "It should need a pause");
			context.waitTicks(20);
			context.getInput().pressKey(InputConstants.KEY_T);
			context.waitTicks(GroundSlam.WINDUP + 3);
			check(!isChatOpen() && slams() == 0 && holdsHammer(), "The second slam did not work");
			photographWithHud(first ? "ground-slam-seen-at-night" : "ground-slam-seen");
			context.waitTicks(35);
			context.getInput().pressKey(InputConstants.KEY_T);
			context.waitTicks(2);
			check(isChatOpen(), "Without a charge the chat should open again");
			context.setScreen(() -> null);
			setCamera(CameraType.FIRST_PERSON);
		}

		command("time set noon");
	}

	private void slamGroundFromJump() {
		arena();
		spawnHusks(new Vec3(0.5, FLOOR, 0.0));
		stand(new BlockPos(0, FLOOR, -3));
		hold(hammer(1));
		setCamera(CameraType.THIRD_PERSON_BACK);
		context.getInput().lookAt(20.0F, 20.0F);
		context.waitTicks(5);
		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		context.waitTicks(3);
		check(onServer(level -> player().getY()) > FLOOR + 0.5, "The player should be in the air");
		context.getInput().pressKey(InputConstants.KEY_T);
		film("ground-slam-from-a-jump", 20, 2);
		setCamera(CameraType.FIRST_PERSON);
		check(hurtHusks() == 1 && slams() == 0, "It did not work");
		check(onServer(level -> player().getHealth() == player().getMaxHealth()), "It hurt the player");
		check(onServer(level -> player().onGround()), "The player should be back on the ground");
	}

	/** A leader of zombies in armor, with others around it. */
	private void spawnLeader(double z) {
		server(level -> {
			Husk leader = spawn(level, EntityTypes.HUSK, new Vec3(0.5, FLOOR, z), 180.0F);
			leader.removeFreeWill();
			leader.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100.0);
			leader.setHealth(100.0F);
			leader.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			leader.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
			spawn(level, EntityTypes.COW, new Vec3(-0.5, FLOOR, z + 2.5), 90.0F).removeFreeWill();
		});
		spawnHusks(new Vec3(2.5, FLOOR, z + 0.5), new Vec3(-1.8, FLOOR, z + 0.8), new Vec3(8.5, FLOOR, z));
	}

	private boolean isLeaderDead() {
		return onServer(level -> all(level, Husk.class).stream().noneMatch(husk -> husk.isAlive() && husk.getMaxHealth() > 50.0F));
	}

	private void holdBoltKey(int ticks) {
		context.getInput().holdKey(InputConstants.KEY_T);
		context.waitTicks(ticks);
	}

	private void shootBolt() {
		String keys = context.computeOnClient(client -> java.util.Arrays.stream(client.options.keyMappings)
				.filter(key -> key.getDefaultKey().getValue() == InputConstants.KEY_T && key.getCategory() != KeyMapping.Category.DEBUG).map(KeyMapping::getName).sorted().toList().toString());
		check(keys.equals("[key.chat, key.quality_of_life.ground_slam]"), "The key is used for " + keys);

		for (CameraType camera : List.of(CameraType.FIRST_PERSON, CameraType.THIRD_PERSON_FRONT, CameraType.THIRD_PERSON_BACK)) {
			arena();
			boolean first = camera == CameraType.FIRST_PERSON;
			String name = first ? "hammer-bolt" : camera == CameraType.THIRD_PERSON_BACK ? "hammer-bolt-from-behind" : "hammer-bolt-from-the-front";
			spawnLeader(9.0);
			stand(new BlockPos(0, FLOOR, -8));
			hold(hammer(ThorsHammerItem.MOST_SLAMS));
			lookAt(new Vec3(0.5, FLOOR + 1.2, 9.0));
			setCamera(camera);
			context.waitTicks(10);
			context.getInput().holdKey(InputConstants.KEY_T);
			film(name + "-charging", 48, 1);
			check(onServer(level -> player().hasAttached(HammerBolt.CHARGING)), "It does not gather lightning");
			check(slams() == ThorsHammerItem.MOST_SLAMS && !isLeaderDead(), "It should wait until the key is let go");
			photographWithHud(name + "-ready");
			context.getInput().releaseKey(InputConstants.KEY_T);
			film(name, 18, 2);
			setCamera(CameraType.FIRST_PERSON);
			check(isLeaderDead(), "The leader is still alive");
			check(slams() == ThorsHammerItem.MOST_SLAMS - 1 && holdsHammer(), "It has " + slams() + " charges left");
			check(hurtHusks() == (onServer(level -> all(level, Husk.class).size()) == 3 ? 2 : 3), "It hurt " + hurtHusks() + " husks");
			check(onServer(level -> all(level, Husk.class).stream().filter(husk -> husk.getHealth() == husk.getMaxHealth() - HammerBolt.ARC_DAMAGE).count()) == 2, "It should jump to two others");
			check(onServer(level -> all(level, Cow.class).stream().allMatch(cow -> cow.getHealth() == cow.getMaxHealth())), "The cow should not be hurt");
			check(!isChatOpen() && onServer(level -> player().getHealth() == player().getMaxHealth()), "Something happened to the player");
		}

		// The last charge, in a cave or at night.
		arena();
		command("time set midnight");
		spawnLeader(9.0);
		stand(new BlockPos(0, FLOOR, -8));
		hold(hammer(1));
		lookAt(new Vec3(0.5, FLOOR + 1.2, 9.0));
		holdBoltKey(46);
		context.getInput().releaseKey(InputConstants.KEY_T);
		film("hammer-bolt-at-night", 18, 2);
		check(isLeaderDead() && slams() == 0, "It did not work at night");
		command("time set noon");
	}

	/** As far as an arrow. */
	private void shootFar() {
		arena();
		command("fill -3 " + (FLOOR - 1) + " 57 9 " + (FLOOR - 1) + " 63 smooth_stone");
		server(level -> level.getEntitiesOfClass(Husk.class, new AABB(-20.0, FLOOR - 10.0, 40.0, 20.0, FLOOR + 20.0, 80.0)).forEach(Entity::discard));
		spawnLeader(60.0);
		stand(new BlockPos(0, FLOOR, -8));
		hold(hammer(2));
		lookAt(new Vec3(0.5, FLOOR + 1.2, 60.0));
		holdBoltKey(46);
		film("hammer-bolt-far-ready", 2, 1);
		context.getInput().releaseKey(InputConstants.KEY_T);
		film("hammer-bolt-far", 18, 2);
		float left = onServer(level -> level.getEntitiesOfClass(Husk.class, new AABB(-20.0, FLOOR - 10.0, 40.0, 20.0, FLOOR + 20.0, 80.0)).stream()
				.filter(husk -> husk.getMaxHealth() > 50.0F).map(LivingEntity::getHealth).findFirst().orElse(0.0F));
		check(left <= 0.0F && slams() == 1, "The leader has " + left + " health, and the hammer " + slams() + " charges");

		// Into the empty sky.
		context.waitTicks(40);
		context.getInput().lookAt(0.0F, -35.0F);
		holdBoltKey(46);
		context.getInput().releaseKey(InputConstants.KEY_T);
		context.waitTicks(4);
		double length = onServer(level -> (double) all(level, HammerBolt.class).getFirst().getWay().length());
		System.out.println("PLAYTHROUGH measured: a bolt into the sky is " + length + " blocks long");
		check(length > 60.0 && length < HammerBolt.RANGE + 2.0, "It is " + length + " blocks long");
		check(slams() == 0, "It should cost a charge anyway");
		server(level -> level.getEntitiesOfClass(LivingEntity.class, new AABB(-20.0, FLOOR - 10.0, 40.0, 20.0, FLOOR + 20.0, 80.0)).forEach(Entity::discard));
		command("fill -3 " + (FLOOR - 1) + " 57 9 " + (FLOOR - 1) + " 63 air");
	}

	private void shootCrystal() {
		arena();
		server(level -> spawn(level, EntityTypes.END_CRYSTAL, new Vec3(0.5, FLOOR, 12.0), 0.0F));
		stand(new BlockPos(0, FLOOR, -10));
		hold(hammer(1));
		lookAt(new Vec3(0.5, FLOOR + 1.0, 12.0));
		// The hammer still rests from the last one.
		context.waitTicks(40);
		holdBoltKey(46);
		context.getInput().releaseKey(InputConstants.KEY_T);
		context.waitTicks(6);
		check(onServer(level -> all(level, EndCrystal.class).isEmpty()) && slams() == 0, "The crystal is still there, and the hammer has " + slams() + " charges");
	}

	/** Whoever holds the key already while the hammer rests or while they are stunned doesn't have to press it again. */
	private void holdTooSoon() {
		arena();
		spawnHusks(new Vec3(0.5, FLOOR, 4.0));
		stand(new BlockPos(0, FLOOR, -4));
		hold(hammer(2));
		lookAt(new Vec3(0.5, FLOOR + 1.2, 4.0));
		context.waitTicks(40);
		holdBoltKey(46);
		context.getInput().releaseKey(InputConstants.KEY_T);
		// Before the server answers.
		context.waitTick();
		context.getInput().holdKey(InputConstants.KEY_T);
		// The first charge ends in the same tick.
		waitUntil(level -> slams() == 1, 20, "The first bolt did not come");
		waitUntil(level -> player().hasAttached(HammerBolt.CHARGING), 60, "The key does not wait for the hammer");
		check(slams() == 1, "The first bolt did not come, the hammer has " + slams() + " charges");
		// Only on the server, so that the client can't know it.
		server(level -> player().addEffect(new MobEffectInstance(Lightning.SHOCKED, 15)));
		context.waitTicks(3);
		check(onServer(level -> !player().hasAttached(HammerBolt.CHARGING)), "The stun should interrupt it");
		context.waitTicks(40);
		check(onServer(level -> !player().hasAttached(HammerBolt.CHARGING)), "It begins again by itself");
		context.getInput().releaseKey(InputConstants.KEY_T);
		context.waitTicks(3);
		server(level -> player().addEffect(new MobEffectInstance(Lightning.SHOCKED, 15)));
		context.waitTick();
		context.getInput().holdKey(InputConstants.KEY_T);
		waitUntil(level -> player().hasAttached(HammerBolt.CHARGING), 60, "The key does not wait for the end of the stun");
		context.waitTicks(46);
		context.getInput().releaseKey(InputConstants.KEY_T);
		context.waitTicks(6);
		check(slams() == 0, "The second bolt did not come, the hammer has " + slams() + " charges");
	}

	/** The camera is a stand beside the way of the bolt. */
	private void filmBoltFromTheSide() {
		arena();
		spawnLeader(9.0);
		int stand = onServer(level -> {
			ArmorStand camera = spawn(level, EntityTypes.ARMOR_STAND, new Vec3(-11.0, FLOOR + 0.5, 0.0), -90.0F);
			camera.setNoGravity(true);
			camera.setInvisible(true);
			return camera.getId();
		});
		stand(new BlockPos(0, FLOOR, -8));
		hold(hammer(1));
		lookAt(new Vec3(0.5, FLOOR + 1.2, 9.0));
		context.waitTicks(5);
		context.runOnClient(client -> client.setCameraEntity(client.level.getEntity(stand)));
		context.waitTicks(5);
		context.getInput().holdKey(InputConstants.KEY_T);
		film("hammer-bolt-from-the-side-charging", 46, 1);
		context.getInput().releaseKey(InputConstants.KEY_T);
		film("hammer-bolt-from-the-side", 24, 2);
		context.runOnClient(client -> client.setCameraEntity(client.player));
		check(isLeaderDead(), "The leader is still alive");
	}

	/** Neither that nor opening the inventory shoots. */
	private void letGoTooEarly() {
		arena();
		spawnHusks(new Vec3(0.5, FLOOR, 4.0));
		stand(new BlockPos(0, FLOOR, -4));
		hold(hammer(2));
		lookAt(new Vec3(0.5, FLOOR + 1.2, 4.0));
		holdBoltKey(25);
		check(onServer(level -> player().hasAttached(HammerBolt.CHARGING)), "It does not gather lightning");
		context.getInput().releaseKey(InputConstants.KEY_T);
		context.waitTicks(30);
		check(slams() == 2 && hurtHusks() == 0 && !onServer(level -> player().hasAttached(HammerBolt.CHARGING)), "It went on after 25 ticks");

		holdBoltKey(50);
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		context.getInput().releaseKey(InputConstants.KEY_T);
		context.setScreen(() -> null);
		context.waitTicks(10);
		check(slams() == 2 && hurtHusks() == 0 && !onServer(level -> player().hasAttached(HammerBolt.CHARGING)), "Opening the inventory should not shoot");

		// Whoever closes it while they still hold the key does not begin again, and does not slam the ground.
		holdBoltKey(20);
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		context.setScreen(() -> null);
		context.waitTicks(3);
		context.getInput().releaseKey(InputConstants.KEY_T);
		context.waitTicks(GroundSlam.WINDUP + 5);
		check(slams() == 2 && !isChatOpen() && !onServer(level -> player().hasAttached(HammerBolt.CHARGING)), "Closing the inventory did something, it has " + slams() + " charges");
	}

	private void tapTwice() {
		context.getInput().pressKey(InputConstants.KEY_T);
		context.waitTicks(1);
		context.getInput().pressKey(InputConstants.KEY_T);
	}

	/** From behind, from the front, and through the eyes of the player. */
	private void leapWithHammer() {
		for (String view : List.of("from-behind", "from-the-front", "through-your-eyes")) {
			arena();
			spawnHusks(new Vec3(3.0, FLOOR, 1.0));
			stand(new BlockPos(0, FLOOR, 0));
			hold(hammer(3));
			context.getInput().lookAt(0.0F, view.equals("through-your-eyes") ? 5.0F : 0.0F);
			setCamera(view.equals("from-behind") ? CameraType.THIRD_PERSON_BACK : view.equals("from-the-front") ? CameraType.THIRD_PERSON_FRONT : CameraType.FIRST_PERSON);
			context.waitTicks(10);
			tapTwice();
			double[] top = {0.0};
			boolean[] landed = {false};
			film("hammer-leap-" + view, 50, 2, level -> {
				top[0] = Math.max(top[0], player().getY() - FLOOR);
				landed[0] |= top[0] > 5.0 && player().onGround();
				return landed[0];
			});
			System.out.println("PLAYTHROUGH measured: the hammer pulled the player " + top[0] + " blocks up");
			check(top[0] > 11.0 && top[0] < 13.5, "It pulled the player " + top[0] + " blocks up");
			float lost = onServer(level -> player().getMaxHealth() - player().getHealth());
			// The husk is too far away to land on it.
			check(landed[0] && lost >= 7.0F && lost <= 10.0F, "The way down cost " + lost);
			check(slams() == 2 && hurtHusks() == 0 && !isChatOpen(), "It has " + slams() + " charges, and hurt " + hurtHusks() + " husks");
			// Right after the landing the hammer can slam the ground, and a slow second tap is one for itself.
			context.getInput().pressKey(InputConstants.KEY_T);
			context.waitTicks(GroundSlam.WINDUP + 5);
			check(slams() == 1 && hurtHusks() == 1 && onServer(level -> player().getY()) < FLOOR + 1.0, "One tap should slam the ground, but there are " + slams() + " charges");
			setCamera(CameraType.FIRST_PERSON);
		}
	}

	/** Down onto one of them, who stands there with others around. It is the same from behind and from the front. */
	private void landOnSomebody() {
		// Four around the place where the player comes down, and one who is too far away.
		List<Vec3> places = List.of(new Vec3(0.6, FLOOR, 0.6), new Vec3(1.8, FLOOR, 0.9), new Vec3(-0.9, FLOOR, 0.3), new Vec3(0.3, FLOOR, 2.0), new Vec3(4.5, FLOOR, 1.5));

		for (String view : List.of("from-the-front", "from-behind")) {
			arena();
			stand(new BlockPos(0, FLOOR, 0));
			hold(hammer(3));
			context.getInput().lookAt(0.0F, 12.0F);
			setCamera(view.equals("from-behind") ? CameraType.THIRD_PERSON_BACK : CameraType.THIRD_PERSON_FRONT);
			context.waitTicks(10);
			tapTwice();
			int[] ticks = {0};
			boolean[] landed = {false};
			film("hammer-landing-" + view, 60, 2, level -> {
				if (++ticks[0] == HammerLeap.RISE_TICKS) {
					for (Vec3 place : places) {
						spawn(level, EntityTypes.HUSK, place, 180.0F).removeFreeWill();
					}
				}

				if (ticks[0] > HammerLeap.RISE_TICKS && player().onGround()) {
					landed[0] = true;
				}

				return false;
			});
			float lost = onServer(level -> player().getMaxHealth() - player().getHealth());
			List<Float> theirs = onServer(level -> all(level, Husk.class).stream().map(husk -> husk.getMaxHealth() - husk.getHealth()).toList());
			// Those who stand inside of each other make room, but nobody flies away.
			double moved = onServer(level -> all(level, Husk.class).stream().mapToDouble(husk -> places.stream().mapToDouble(place -> place.distanceTo(husk.position())).min().orElseThrow()).max().orElseThrow());
			System.out.println("PLAYTHROUGH measured: landing on somebody cost the player " + lost + " health, and the husks " + theirs + ", and moved them " + moved + " blocks at most");
			check(moved < 1.0, "It pushed somebody " + moved + " blocks away");
			check(landed[0] && lost == 0.0F, "It cost the player " + lost);
			check(hurtHusks() == 4 && theirs.stream().allMatch(health -> health <= HammerLeap.MOST_DAMAGE), "The husks lost " + theirs);
			check(slams() == 2, "It has " + slams() + " charges");
			setCamera(CameraType.FIRST_PERSON);
		}
	}

	/** Whoever taps very quickly lets go and presses again between two ticks, or does all of it within one. */
	private void tapVeryQuickly() {
		for (int pause = 0; pause < 2; pause++) {
			arena();
			spawnHusks(new Vec3(3.0, FLOOR, 1.0));
			stand(new BlockPos(0, FLOOR, 0));
			hold(hammer(3));
			context.waitTicks(10);
			context.getInput().holdKey(InputConstants.KEY_T);

			if (pause > 0) {
				context.waitTick();
			}

			context.getInput().releaseKey(InputConstants.KEY_T);
			context.getInput().holdKey(InputConstants.KEY_T);
			context.waitTick();
			context.getInput().releaseKey(InputConstants.KEY_T);
			double top = highest(50);
			check(top > 11.0 && slams() == 2 && hurtHusks() == 0 && !isChatOpen(), "With " + pause + " ticks in between it is " + top + " blocks, with " + slams() + " charges left");
		}
	}

	/** Climbing would slow the player down. */
	private void leapOnLadder() {
		arena();
		command("fill 0 " + FLOOR + " 1 0 " + (FLOOR + 25) + " 1 stone");
		command("fill 0 " + FLOOR + " 0 0 " + (FLOOR + 25) + " 0 ladder[facing=north]");
		stand(new BlockPos(0, FLOOR, 0));
		hold(hammer(1));
		context.getInput().lookAt(0.0F, 0.0F);
		context.waitTicks(10);
		context.getInput().holdKey(InputConstants.KEY_W);
		tapTwice();
		double top = highest(HammerLeap.RISE_TICKS + 5);
		context.getInput().releaseKey(InputConstants.KEY_W);
		System.out.println("PLAYTHROUGH measured: the hammer pulled the player " + top + " blocks up on a ladder");
		check(top > 9.0 && slams() == 0, "On a ladder it is " + top + " blocks, with " + slams() + " charges left");
	}

	/** How high the player gets within this many ticks, in blocks. */
	private double highest(int ticks) {
		double top = 0.0;

		for (int i = 0; i < ticks; i++) {
			context.waitTick();
			top = Math.max(top, onServer(level -> player().getY() - FLOOR));
		}

		return top;
	}

	private void leapFromHorse() {
		arena();
		stand(new BlockPos(0, FLOOR, 0));
		hold(hammer(1));
		server(level -> {
			Horse horse = spawn(level, EntityTypes.HORSE, new Vec3(0.5, FLOOR, 0.5), 0.0F);
			horse.setTamed(true);
			horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
			check(player().startRiding(horse), "The player did not get onto the horse");
		});
		context.waitTicks(10);
		tapTwice();
		double top = highest(50);
		System.out.println("PLAYTHROUGH measured: the hammer pulled the player " + top + " blocks up from a horse");
		check(top > 9.0 && slams() == 0 && onServer(level -> !player().isPassenger() && player().isAlive()), "From a horse it is " + top + " blocks, with " + slams() + " charges left");
	}

	/** Once with the hammer in the hand, and once while it is in the air. Everything else stays where they died. */
	private static ItemStack broken(int slams) {
		ItemStack hammer = hammer(slams);
		hammer.setDamageValue(hammer.getMaxDamage() - 1);
		return hammer;
	}

	/** Whether the hammer in the hand is broken, for the server and for the client, and still has this charge. */
	private boolean holdsBroken(int slams) {
		return onServer(level -> ItemStack.isSameItemSameComponents(player().getMainHandItem(), broken(slams)))
				&& context.computeOnClient(client -> BrokenItems.isBroken(client.player.getMainHandItem()));
	}

	/** What the client says about it. */
	private List<String> tooltip(ItemStack stack) {
		return context.computeOnClient(client -> stack.getTooltipLines(Item.TooltipContext.of(client.level), client.player, TooltipFlag.NORMAL).stream()
				.map(Component::getContents).filter(TranslatableContents.class::isInstance).map(line -> ((TranslatableContents) line).getKey()).toList());
	}

	/** Beside whole ones: in the inventory, in the hands, on the ground, in a frame, and as a block. */
	private void photographBrokenHammer() {
		arena();
		command("fill -4 " + FLOOR + " 6 4 " + (FLOOR + 5) + " 6 spruce_planks");
		stand(new BlockPos(0, FLOOR, 0));
		List<ItemStack> stacks = List.of(hammer(0), broken(0), hammer(3), broken(3));
		server(level -> {
			for (int i = 0; i < stacks.size(); i++) {
				player().getInventory().setItem(i, stacks.get(i).copy());
			}
		});
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(2);
		photographWithHud("hammer-broken-in-the-inventory");
		double[] position = slotPosition(slot(stack -> BrokenItems.isBroken(stack) && stack.has(Lightning.CHARGE)));
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTicks(3);
		photographWithHud("hammer-broken-tooltip");
		context.setScreen(() -> null);
		context.waitTicks(3);

		for (ItemStack stack : stacks) {
			List<String> lines = tooltip(stack);
			boolean broken = BrokenItems.isBroken(stack);
			check(lines.stream().anyMatch(line -> line.startsWith("tooltip.quality_of_life.broken")) == broken, stack + " says " + lines);
			check(lines.stream().anyMatch(line -> line.contains(".hint_")) == !broken, "What " + stack + " can do: " + lines);
			check(lines.contains("tooltip.quality_of_life.ground_slams") == stack.has(Lightning.CHARGE), "The charge of " + stack + ": " + lines);
		}

		// First alone, and then with a whole one in the other hand.
		for (boolean both : new boolean[] {false, true}) {
			String name = both ? "hammer-broken-and-whole" : "hammer-broken";
			hold(broken(2));
			server(level -> player().setItemInHand(InteractionHand.OFF_HAND, both ? hammer(0) : ItemStack.EMPTY));
			context.getInput().lookAt(0.0F, 5.0F);
			context.waitTicks(20);
			photographWithHud(name + "-in-hand");
			context.getInput().lookAt(140.0F, 0.0F);
			setCamera(CameraType.THIRD_PERSON_FRONT);
			context.waitTicks(10);
			photographWithHud(name + "-from-the-front");
			setCamera(CameraType.THIRD_PERSON_BACK);
			context.getInput().lookAt(20.0F, 10.0F);
			context.waitTicks(10);
			photographWithHud(name + "-from-behind");
			setCamera(CameraType.FIRST_PERSON);
		}

		arena();
		command("fill -4 " + FLOOR + " 4 4 " + (FLOOR + 3) + " 4 spruce_planks");
		server(level -> {
			show(level, hammer(0), 1);
			show(level, broken(3), -1);
		});
		// It takes a look at itself in its first tick.
		context.waitTicks(3);
		BlockState lying = blockAt(new BlockPos(-2, FLOOR, 1));
		check(lying.is(Lightning.THORS_HAMMER) && lying.getValue(ThorsHammerBlock.BROKEN) && !lying.getValue(ThorsHammerBlock.LIT), "There stands " + lying);
		fly(0.5, FLOOR, -2.0, 15.0F);
		context.waitTicks(10);
		photograph("hammer-broken-in-the-world");
		fly(-0.9, FLOOR - 0.4, -0.7, 28.0F);
		photograph("hammer-broken-on-the-ground");
		// In the dark nothing of its charge should be seen.
		command("time set midnight");
		context.waitTicks(15);
		photograph("hammer-broken-at-night");
		command("time set noon");
	}

	/** A click only says what is wrong, the key opens the chat, a coil keeps its charge, and it can not be put down. */
	private void useBrokenHammer() {
		arena();
		stand(new BlockPos(0, FLOOR, -4));
		hold(broken(2));
		context.getInput().lookAt(0.0F, 0.0F);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(3);
		photographWithHud("hammer-broken-is-not-thrown");
		check(holdsBroken(2) && onServer(level -> all(level, ThrownHammer.class).isEmpty()), "It was thrown");
		context.getInput().pressKey(InputConstants.KEY_T);
		context.waitTicks(2);
		check(isChatOpen(), "The chat did not open");
		context.setScreen(() -> null);
		context.waitTicks(GroundSlam.WINDUP + 3);
		check(holdsBroken(2), "The key did something with it: " + onServer(level -> player().getMainHandItem()));

		BlockPos coil = new BlockPos(1, FLOOR, -2);
		build(Lightning.TESLA_COIL, coil);
		server(level -> LightningNetwork.strike(level, coil));
		stand(new BlockPos(0, FLOOR, -4));
		hold(broken(2));
		clickOn(Vec3.atCenterOf(coil));
		photographWithHud("hammer-broken-at-coil");
		check(holdsBroken(2) && blockAt(coil).getValue(TeslaCoilBlock.LIT), "The coil charged it");

		BlockPos pos = new BlockPos(-1, FLOOR, -2);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		clickOn(Vec3.atBottomCenterOf(pos));
		photographWithHud("hammer-broken-is-not-put-down");
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(3);
		check(blockAt(pos).isAir() && context.computeOnClient(client -> client.level.getBlockState(pos).isAir()) && holdsBroken(2), "It was put down");
	}

	/** It still hits, and comes back broken. */
	private void breakHammer() {
		arena();
		spawnHusks(new Vec3(0.5, FLOOR, 2.5));
		stand(new BlockPos(0, FLOOR, -5));
		ItemStack last = broken(1);
		last.setDamageValue(last.getDamageValue() - 1);
		hold(last);
		lookAt(new Vec3(0.5, FLOOR + 1.2, 2.5));
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyUse);
		boolean[] flew = {false};
		int[] back = {0};
		film("hammer-breaks", 45, 2, level -> {
			flew[0] |= !all(level, ThrownHammer.class).isEmpty();
			return flew[0] && all(level, ThrownHammer.class).isEmpty() && ++back[0] > 7;
		});
		photographWithHud("hammer-broke");
		check(flew[0] && hurtHusks() == 1, "It did not hit");
		check(holdsBroken(1), "It came back as " + onServer(level -> player().getMainHandItem()));
	}

	/** In survival mode and with real clicks, first with one end rod and then with more than it takes. */
	private void repairHammer() {
		arena();
		BlockPos anvil = new BlockPos(0, FLOOR, -2);
		server(level -> {
			level.setBlockAndUpdate(anvil, Blocks.ANVIL.defaultBlockState());
			player().getInventory().setItem(9, broken(2));
			player().getInventory().setItem(10, new ItemStack(Items.END_ROD));
			player().getInventory().setItem(11, new ItemStack(Items.END_ROD, 8));
			player().giveExperienceLevels(10);
		});
		int levels = onServer(level -> player().experienceLevel);
		stand(new BlockPos(0, FLOOR, -4));
		clickOn(Vec3.atCenterOf(anvil));
		waitUntil(level -> player().containerMenu instanceof AnvilMenu, 20, "The anvil did not open");
		context.waitTicks(5);

		// After the three slots of the anvil come the three rows of the inventory.
		click(3, false);
		click(AnvilMenu.INPUT_SLOT, false);
		click(4, false);
		click(AnvilMenu.ADDITIONAL_SLOT, false);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		photographWithHud("hammer-anvil-with-one-end-rod");
		int most = broken(2).getMaxDamage();
		check(wearIn(AnvilMenu.RESULT_SLOT) == most - 1 - most / 8, "One end rod leaves a damage of " + wearIn(AnvilMenu.RESULT_SLOT));
		click(5, false);
		click(AnvilMenu.ADDITIONAL_SLOT, false);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		photographWithHud("hammer-anvil-with-nine-end-rods");
		check(wearIn(AnvilMenu.RESULT_SLOT) == 0, "Nine end rods leave a damage of " + wearIn(AnvilMenu.RESULT_SLOT));
		click(AnvilMenu.RESULT_SLOT, false);
		click(3, false);
		context.waitTicks(3);
		photographWithHud("hammer-repaired");
		check(wearIn(3) == 0, "It was not taken out of the anvil");
		int left = onServer(level -> player().containerMenu.getSlot(AnvilMenu.ADDITIONAL_SLOT).getItem().getCount());
		int cost = levels - onServer(level -> player().experienceLevel);
		check(left == 1 && cost == 8, left + " end rods are left, and it cost " + cost + " levels");
		context.setScreen(() -> null);
		server(level -> {
			player().closeContainer();
			player().giveExperienceLevels(-player().experienceLevel);
			ItemStack repaired = player().getInventory().removeItemNoUpdate(9);
			player().setItemInHand(InteractionHand.MAIN_HAND, repaired);
		});
		context.waitTicks(3);

		// Its charge works again.
		check(slams() == 2, "The repaired one has " + slams() + " slams");
		context.getInput().lookAt(180.0F, 20.0F);
		context.waitTicks(10);
		photographWithHud("hammer-repaired-in-hand");
		context.getInput().pressKey(InputConstants.KEY_T);
		context.waitTicks(GroundSlam.WINDUP + 3);
		check(!isChatOpen() && slams() == 1, "The repaired one did not slam the ground");
	}

	/** Of the hammer in this slot, or -1 if there is none. */
	private int wearIn(int slot) {
		return onServer(level -> {
			ItemStack stack = player().containerMenu.getSlot(slot).getItem();
			return stack.is(Lightning.THORS_HAMMER.asItem()) ? stack.getDamageValue() : -1;
		});
	}

	private void dieWithHammer() {
		for (boolean thrown : new boolean[] {false, true}) {
			String name = thrown ? "hammer-comes-back-from-behind" : "hammer-comes-back";
			arena();
			command("spawnpoint @a 0 " + FLOOR + " -10");
			stand(new BlockPos(2, FLOOR, 12));
			context.getInput().pressKey(options -> options.keyHotbarSlots[4]);
			context.waitTicks(3);
			hold(hammer(2));
			server(level -> player().getInventory().setItem(0, new ItemStack(Items.IRON_SWORD)));

			if (thrown) {
				context.getInput().lookAt(0.0F, -60.0F);
				context.waitTicks(3);
				context.getInput().pressKey(options -> options.keyUse);
				context.waitTicks(4);
				check(onServer(level -> all(level, ThrownHammer.class).size() == 1), "It should be in the air");
			}

			server(level -> player().hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE));
			context.waitFor(client -> client.gui.screen() instanceof DeathScreen);
			context.waitTicks(10);
			check(onServer(level -> all(level, ItemEntity.class).stream().map(item -> item.getItem().getItem()).toList()).equals(List.of(Items.IRON_SWORD)),
					"These lie on the ground: " + onServer(level -> all(level, ItemEntity.class).stream().map(ItemEntity::getItem).toList()));
			context.runOnClient(client -> client.player.respawn());
			context.waitFor(client -> client.player.isAlive() && client.gui.screen() == null);
			setCamera(thrown ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON);
			context.getInput().lookAt(0.0F, thrown ? 0.0F : -6.0F);
			check(onServer(level -> player().getInventory().isEmpty()), "It should not be there yet");
			boolean[] flew = {false};
			int[] back = {0};
			film(name, 110, 1, level -> {
				flew[0] |= !all(level, ThrownHammer.class).isEmpty();
				return flew[0] && all(level, ThrownHammer.class).isEmpty() && ++back[0] > 12;
			});
			photographWithHud(name + "-is-back");
			setCamera(CameraType.FIRST_PERSON);
			check(flew[0], "It did not fly");
			ItemStack found = onServer(level -> player().getInventory().getItem(4).copy());
			check(ThorsHammerItem.slamsIn(found) == 2 && onServer(level -> player().getInventory().countItem(Lightning.THORS_HAMMER.asItem())) == 1, "Its slot has " + found);
		}
	}

	private void leaveWithoutHammer() {
		arena();
		stand(new BlockPos(0, FLOOR, -4));
		context.getInput().pressKey(options -> options.keyHotbarSlots[4]);
		context.waitTicks(3);
		hold(hammer(1));
		context.getInput().lookAt(0.0F, -70.0F);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		check(onServer(level -> all(level, ThrownHammer.class).size() == 1 && player().getInventory().isEmpty()), "It should be in the air");
	}

	private void comeBackWithHammer() {
		world.getConnection().waitForChunksRender();
		context.waitTicks(20);
		ItemStack found = onServer(level -> player().getInventory().getItem(4).copy());
		check(ThorsHammerItem.slamsIn(found) == 1 && found.getDamageValue() == 1, "Its slot has " + found + found.getComponentsPatch());
		check(onServer(level -> all(level, ThrownHammer.class).isEmpty() && player().getInventory().countItem(Lightning.THORS_HAMMER.asItem()) == 1), "There are several hammers now");
	}

	// Saving

	/** Lightning is still on its way when the game is closed. */
	private void prepareToLeave() {
		stand(new BlockPos(0, FLOOR, -4));
		context.getInput().lookAt(0.0F, 25.0F);
		check(isElectrified(), "The floor should still be electrified");
		check(blockAt(COIL_POS).getValue(TeslaCoilBlock.LIT), "The coil should still be charged");
		server(level -> {
			player().getInventory().clearContent();
			player().getInventory().setItem(0, worn(Items.IRON_AXE, 0.5F));
		});
		context.waitTicks(5);
		server(level -> {
			this.chargeBeforeLeaving = batteryEntity(level).getCharge();
			LightningNetwork.strike(level, ROD_POS);
		});
	}

	private void comeBack() {
		world.getConnection().waitForChunksRender();
		context.waitTicks(40);
		ItemStack axe = onServer(level -> player().getInventory().getItem(0).copy());
		check(ItemStack.isSameItemSameComponents(axe, worn(Items.IRON_AXE, 0.5F)), "The axe came back as " + axe.getComponentsPatch());
		check(blockAt(COIL_POS).getValue(TeslaCoilBlock.LIT), "The coil lost its charge");
		int expected = this.chargeBeforeLeaving + BatteryBlockEntity.STRIKE;
		check(charge() <= expected && charge() > expected - 1200, "The battery came back with " + charge() + " instead of " + expected);
		check(blockAt(LEVER_POS).getValue(LeverBlock.POWERED) && blockAt(RESISTOR_POS).getValue(ResistorBlock.OPEN) && blockAt(BATTERY_POS).getValue(BatteryBlock.ON), "The switches changed");
		check(isElectrified(), "The floor is not electrified any more");
		check(onServer(level -> isDark(level, this.inputWires)), "Some wires stay lit");
		fly(0.5, FLOOR + 6.0, -8.0, 38.0F);
		photograph("lightning-machine-after-loading");

		stand(BATTERY_POS.north(3));
		server(level -> player().getInventory().clearContent());
		clickOn(Vec3.atCenterOf(BATTERY_POS));
		waitUntil(level -> all(level, ElectrifiedFloor.class).isEmpty(), 40, "The battery can't be switched off any more");
		context.waitTicks(20);
		check(onServer(level -> isDark(level, this.outputWires)), "Some wires stay lit without the battery");
	}

	// Helpers

	private BlockState blockAt(BlockPos pos) {
		return onServer(level -> level.getBlockState(pos));
	}

	private static BatteryBlockEntity batteryEntity(ServerLevel level) {
		return (BatteryBlockEntity) level.getBlockEntity(BATTERY_POS);
	}

	private int charge() {
		return onServer(level -> batteryEntity(level).getCharge());
	}

	private int strikes() {
		return onServer(level -> {
			LightningCharge charge = player().getMainHandItem().get(Lightning.CHARGE);
			return charge == null ? 0 : charge.left();
		});
	}

	private boolean isElectrified() {
		return onServer(level -> all(level, ElectrifiedFloor.class).size() == 1);
	}

	private void arena() {
		context.setScreen(() -> null);
		server(level -> {
			LightningNetwork.finishAll();
			player().setGameMode(GameType.CREATIVE);
		});
		command("time set noon");
		command("weather clear");
		clearEntities();
		command("fill -15 " + FLOOR + " -15 15 " + (FLOOR + 14) + " 15 air");
		command("fill -15 " + (FLOOR - 2) + " -15 15 " + (FLOOR - 1) + " 15 smooth_stone");
		clearEntities();
		server(level -> {
			player().getInventory().clearContent();
			player().removeAllEffects();
			player().setHealth(player().getMaxHealth());
		});
		context.waitTicks(5);
	}

	private void clearEntities() {
		server(level -> all(level, Entity.class).stream().filter(entity -> !(entity instanceof ServerPlayer)).toList().forEach(Entity::discard));
	}

	/** In survival mode, in the middle of this block. */
	private void stand(BlockPos pos) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().getAbilities().flying = false;
			player().onUpdateAbilities();
			player().teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
			player().resetFallDistance();
		});
		context.waitTicks(3);
	}

	private void hold(ItemStack stack) {
		server(level -> player().setItemInHand(InteractionHand.MAIN_HAND, stack));
		context.waitTicks(2);
	}

	private void clickOn(Vec3 target) {
		lookAt(target);
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(3);
	}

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

	/** Takes a stack from the inventory, puts one into each of these slots, and puts back the rest. */
	private void lay(Item item, int... slots) {
		int from = slot(stack -> stack.is(item));
		click(from, false);

		for (int slot : slots) {
			click(slot, true);
		}

		if (!onServer(level -> player().containerMenu.getCarried().isEmpty())) {
			click(from, false);
		}
	}

	/** The first slot of the inventory with something like that in it. */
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

	/** Clicks on a slot with the real mouse. */
	private void click(int slot, boolean right) {
		double[] position = slotPosition(slot);
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTick();
		context.getInput().pressMouse(right ? InputConstants.MOUSE_BUTTON_RIGHT : InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	/** In a crafting table or the inventory, which have the same size. */
	private double[] slotPosition(int slot) {
		return context.computeOnClient(client -> {
			Slot target = client.player.containerMenu.getSlot(slot);
			int left = (client.getWindow().getGuiScaledWidth() - 176) / 2;
			int top = (client.getWindow().getGuiScaledHeight() - 166) / 2;
			int scale = client.getWindow().getGuiScale();
			return new double[] {(left + target.x + 8.5) * scale, (top + target.y + 8.5) * scale};
		});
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
