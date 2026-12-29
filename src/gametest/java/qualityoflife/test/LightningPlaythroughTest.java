package qualityoflife.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.lightning.BatteryBlock;
import qualityoflife.lightning.BatteryBlockEntity;
import qualityoflife.lightning.ChargedWeapons;
import qualityoflife.lightning.CopperWireBlock;
import qualityoflife.lightning.ElectrifiedFloor;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.LightningBall;
import qualityoflife.lightning.LightningCharge;
import qualityoflife.lightning.LightningNetwork;
import qualityoflife.lightning.ResistorBlock;
import qualityoflife.lightning.TeslaCoilBlock;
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

		if (part != null && !part.equals("lightning")) {
			return;
		}

		for (int x = ROD_POS.getX() + 1; x < BATTERY_POS.getX(); x++) {
			this.inputWires.add(new BlockPos(x, FLOOR, 0));
		}

		this.inputWires.add(COIL_POS.north());
		this.context = context;
		TestWorldSave save;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			this.world = singleplayer;
			save = singleplayer.getWorldSave();
			singleplayer.getConnection().waitForChunksRender();
			context.getInput().resizeWindow(1280, 720);
			context.waitTicks(5);
			command("difficulty normal");
			step("lightning items", this::photographItems);
			step("crafting at a table", this::craftEverything);
			step("charged weapons in hand", this::filmWeapons);
			step("charged weapons in the inventory", this::filmSlots);
			step("lightning in a long wire", this::filmPulses);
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

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			step("coming back", this::comeBack);
		}

		if (!this.failures.isEmpty()) {
			throw new AssertionError("Lightning problems:\n" + String.join("\n", this.failures));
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
			context.getInput().releaseKey(options -> options.keyUp);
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

	private static ItemStack battery(int charge) {
		ItemStack stack = new ItemStack(Lightning.BATTERY);

		if (charge > 0) {
			stack.set(Lightning.BATTERY_CHARGE, charge);
		}

		return stack;
	}

	private void photographItems() {
		List<ItemStack> stacks = new ArrayList<>(List.of(new ItemStack(Lightning.COPPER_WIRE, 3), new ItemStack(Lightning.TESLA_COIL), new ItemStack(Lightning.RESISTOR),
				battery(0), battery(BatteryBlockEntity.STRIKE), battery(BatteryBlockEntity.FULL), new ItemStack(Lightning.LIGHTNING_BALL), new ItemStack(ROD), new ItemStack(Items.LEVER)));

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
				charged(Items.IRON_AXE), worn(Items.GOLDEN_AXE, 0.6F), charged(Items.IRON_SPEAR), worn(Items.NETHERITE_SPEAR, 0.3F), battery(BatteryBlockEntity.STRIKE / 2));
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

		for (Item item : List.of(Items.IRON_SWORD, Lightning.BATTERY.asItem())) {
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
	}

	/** One zombie after the other, until there is no lightning left in the sword. */
	private void fightZombies() {
		check(strikes() == 5, "There is no charged sword");
		stand(new BlockPos(0, FLOOR, -11));
		server(level -> player().setHealth(player().getMaxHealth()));
		int damage = onServer(level -> player().getMainHandItem().getDamageValue());

		for (int left = 5; left > 0; left--) {
			if (onServer(level -> all(level, Zombie.class).stream().noneMatch(Entity::isAlive))) {
				// The last one would be in the way until it has fallen over.
				waitUntil(level -> all(level, Zombie.class).isEmpty(), 40, "The dead zombie is still there");
				server(level -> {
					Zombie zombie = spawn(level, EntityTypes.ZOMBIE, new Vec3(0.5, FLOOR, -7.5), 180.0F);
					// Or it would burn.
					zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
					zombie.setTarget(player());
				});
			}

			waitUntil(level -> zombie(level).distanceTo(player()) < 2.6F, 100, "The zombie does not come");
			lookAt(onServer(level -> zombie(level).getBoundingBox().getCenter()));
			context.waitTick();
			context.getInput().pressKey(options -> options.keyAttack);

			if (left == 5) {
				filmStun();
			} else {
				context.waitTicks(14);
			}

			check(strikes() == left - 1, strikes() + " strikes left after a blow instead of " + (left - 1));
		}

		check(!onServer(level -> player().getMainHandItem().has(Lightning.CHARGE)), "The charge should be gone");
		check(onServer(level -> player().getMainHandItem().getDamageValue()) == damage + 5, "The sword should wear out as always");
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

		// In survival it hurts and slows down.
		stand(new BlockPos(8, FLOOR, 0));
		server(level -> {
			player().setHealth(player().getMaxHealth());
			player().getFoodData().setFoodLevel(20);
		});
		context.getInput().lookAt(0.0F, 30.0F);
		context.waitTicks(2);
		float[] health = {20.0F};
		boolean[] slow = {false};
		context.getInput().holdKey(options -> options.keyUp);
		film("walking-over-floor", 65, 1, level -> {
			health[0] = Math.min(health[0], player().getHealth());
			slow[0] |= player().hasEffect(MobEffects.SLOWNESS);
			return false;
		});
		context.getInput().releaseKey(options -> options.keyUp);
		double z = onServer(level -> player().getZ());
		System.out.println("PLAYTHROUGH measured: walked to z=" + z + " and had " + health[0] + " health at worst");
		check(z > 8.0, "The player only got to z=" + z);
		check(health[0] < 20.0F && health[0] > 8.0F, "The floor left " + health[0] + " health");
		check(slow[0], "The floor should slow down");

		// In creative mode it does nothing.
		stand(new BlockPos(6, FLOOR, 5));
		server(level -> {
			player().setGameMode(GameType.CREATIVE);
			player().setHealth(player().getMaxHealth());
			player().removeAllEffects();
		});

		for (int i = 0; i < 50; i++) {
			context.waitTick();
			check(onServer(level -> player().getHealth() == player().getMaxHealth() && !player().hasEffect(MobEffects.SLOWNESS)), "It hurts in creative mode");
		}
	}

	// Saving

	/** Lightning is still on its way when the game is closed. */
	private void prepareToLeave() {
		stand(new BlockPos(0, FLOOR, -4));
		context.getInput().lookAt(0.0F, 25.0F);
		check(isElectrified(), "The floor should still be electrified");
		check(!blockAt(COIL_POS).getValue(TeslaCoilBlock.LIT), "The coil should be empty");
		server(level -> {
			player().getInventory().clearContent();
			player().getInventory().setItem(0, worn(Items.IRON_AXE, 0.5F));
			player().getInventory().setItem(1, battery(1234));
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
		ItemStack carried = onServer(level -> player().getInventory().getItem(1).copy());
		check(carried.is(Lightning.BATTERY.asItem()) && carried.getOrDefault(Lightning.BATTERY_CHARGE, 0) == 1234, "The battery came back as " + carried.getComponentsPatch());
		check(blockAt(COIL_POS).getValue(TeslaCoilBlock.LIT), "Lightning did not get to the coil before saving");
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
