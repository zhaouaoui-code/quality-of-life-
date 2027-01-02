package qualityoflife.test;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.corn.Corn;
import qualityoflife.corn.CornCropBlock;
import qualityoflife.corn.CornStalksBlock;

/** Plants and harvests corn, makes popcorn of it and eats it. */
public class CornPlaythroughTest extends Playthrough {
	private static final int FLOOR = -60;
	private static final List<Item> THINGS = List.of(Corn.CORN, Corn.KERNELS, Corn.BUTTER, Corn.STALKS_ITEM, Corn.UNPOPPED_BAG, Corn.BAG, Corn.UNPOPPED_BUTTERED_BAG, Corn.BUTTERED_BAG, Items.BUNDLE,
			Items.CARROT, Items.WHEAT_SEEDS, Items.BEETROOT, Items.BAKED_POTATO, Items.BREAD, Items.HONEYCOMB, Items.MILK_BUCKET, Items.COOKIE, Items.WHEAT);

	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (CornMazePlaythroughTest.isOnlyTimes() || part != null && !part.equals("corn")) {
			return;
		}

		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			// Or the answers to all the commands would cover the pictures.
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			// Or the news about them would be in the pictures.
			command("recipe give @a *");
			context.waitTicks(150);
			step("items", this::photographItems);
			step("holding them", this::hold);
			step("the growing plant", this::photographSteps);
			step("planting", this::plant);
			step("a growing field", this::growField);
			step("harvesting", this::harvest);
			step("stalks", this::photographStalks);
			step("from corn to popcorn", this::makePopcorn);
			step("eating", this::eat);
		}

		finish();
	}

	/** Empty grass at noon. */
	private void clear() {
		context.setScreen(() -> null);
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		command("time set noon");
		command("weather clear");
		command("fill -12 " + FLOOR + " -12 12 " + (FLOOR + 6) + " 12 air");
		command("fill -12 " + (FLOOR - 1) + " -12 12 " + (FLOOR - 1) + " 12 grass_block");
		server(level -> level.getEntitiesOfClass(Entity.class, new AABB(0.0, FLOOR, 0.0, 1.0, FLOOR + 1.0, 1.0).inflate(40.0), entity -> entity != player()).forEach(Entity::discard));
		// Until the pieces of what was there have vanished.
		context.waitTicks(40);
	}

	/** In survival mode, with these in the first places of the hotbar. */
	private void stand(double x, double z, Vec3 target, ItemStack... hotbar) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(x, FLOOR, z);
			player().getInventory().clearContent();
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
			filmLong(name, this.frames++);
			context.waitTick();
		}
	}

	private void hideHud() {
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	// What they look like

	private void photographItems() {
		clear();
		stand(0.5, 0.5, new Vec3(0.5, FLOOR + 1.0, 6.0));
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);
			IntStream.range(0, THINGS.size()).forEach(i -> container.setItem(i, new ItemStack(THINGS.get(i), i < 2 ? 12 : 1)));
			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Corn")));
		});
		context.waitTicks(10);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		photographWithHud("corn-items");
		context.setScreen(() -> null);
		context.waitTicks(3);

		// And on the ground.
		server(level -> IntStream.range(0, 8).forEach(i -> {
			ItemEntity drop = new ItemEntity(level, i % 4 * 0.8 - 0.7, FLOOR + 0.1, 2.0 + i / 4, new ItemStack(THINGS.get(i), 1), 0.0, 0.0, 0.0);
			drop.setNeverPickUp();
			level.addFreshEntity(drop);
		}));
		watch(new Vec3(0.5, FLOOR + 1.3, 0.2), new Vec3(0.5, FLOOR + 0.3, 2.4));
		photograph("corn-items-on-the-ground");
	}

	private void hold() {
		for (Item item : List.of(Corn.CORN, Corn.BUTTERED_BAG)) {
			String name = item == Corn.CORN ? "corn" : "popcorn";
			clear();
			stand(0.5, -2.0, new Vec3(0.5, FLOOR + 1.6, 8.0), new ItemStack(item, 2));
			photographWithHud(name + "-in-the-hand");
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			context.waitTicks(10);
			photographWithHud(name + "-in-the-hand-from-the-front");
		}
	}

	// The plant

	private static void put(ServerLevel level, BlockPos pos, int age) {
		BlockState state = Corn.CROP.defaultBlockState().setValue(CornCropBlock.AGE, age);
		level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);

		if (age >= CornCropBlock.TALL_AGE) {
			level.setBlock(pos.above(), state.setValue(CornCropBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	/** A field with water in the middle. */
	private void field() {
		clear();
		command("fill -4 " + (FLOOR - 1) + " 1 4 " + (FLOOR - 1) + " 5 farmland[moisture=7]");
		command("fill -4 " + (FLOOR - 1) + " 3 4 " + (FLOOR - 1) + " 3 water");
	}

	private void photographSteps() {
		field();
		server(level -> IntStream.rangeClosed(0, CornCropBlock.MAX_AGE).forEach(age -> {
			put(level, new BlockPos(3 - age, FLOOR, 1), age);
			put(level, new BlockPos(3 - age, FLOOR, 2), age);
		}));
		watch(new Vec3(1.0, FLOOR + 1.5, -3.2), new Vec3(1.0, FLOOR + 0.8, 1.5));
		photograph("corn-all-steps");

		// A ripe field beside wheat and carrots.
		field();
		server(level -> BlockPos.betweenClosed(-4, FLOOR, 1, 4, FLOOR, 5).forEach(pos -> {
			if (pos.getZ() != 3 && pos.getX() < 1) {
				put(level, pos.immutable(), CornCropBlock.MAX_AGE);
			}
		}));
		command("fill 1 " + FLOOR + " 1 2 " + FLOOR + " 5 wheat[age=7] replace air");
		command("fill 3 " + FLOOR + " 1 4 " + FLOOR + " 5 carrots[age=7] replace air");
		watch(new Vec3(1.0, FLOOR + 3.0, -4.5), new Vec3(0.3, FLOOR + 0.7, 2.5));
		photograph("corn-beside-wheat-and-carrots");
	}

	private void plant() {
		field();
		stand(0.5, -0.9, new Vec3(0.5, FLOOR, 1.5), new ItemStack(Corn.KERNELS, 12), new ItemStack(Items.BONE_MEAL, 64));
		this.frames = 0;
		String clip = "corn-1-planting";
		roll(clip, 8);

		for (int x = -1; x <= 1; x++) {
			BlockPos pos = new BlockPos(x, FLOOR, 1);
			lookAt(Vec3.atBottomCenterOf(pos));
			roll(clip, 5);
			context.getInput().pressKey(options -> options.keyUse);
			roll(clip, 7);
			check(onServer(level -> level.getBlockState(pos).is(Corn.CROP)), "There is no corn at " + pos);
		}

		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);

		for (int x = 1; x >= -1; x--) {
			BlockPos pos = new BlockPos(x, FLOOR, 1);
			lookAt(Vec3.atBottomCenterOf(pos).add(0.0, 0.1, 0.0));
			roll(clip, 5);

			for (int i = 0; i < 10 && onServer(level -> level.getBlockState(pos).getValue(CornCropBlock.AGE) < CornCropBlock.MAX_AGE); i++) {
				context.getInput().pressKey(options -> options.keyUse);
				roll(clip, 7);
			}

			check(onServer(level -> level.getBlockState(pos.above()).is(Corn.CROP)), "It did not grow at " + pos);
		}

		roll(clip, 20);
	}

	/** Each plant gets a random tick in every fourth tick, or it would take half an hour. */
	private void growField() {
		field();
		List<BlockPos> plants = BlockPos.betweenClosedStream(-4, FLOOR, 1, 4, FLOOR, 5).filter(pos -> pos.getZ() != 3).map(BlockPos::immutable).toList();
		server(level -> plants.forEach(pos -> put(level, pos, 0)));
		watch(new Vec3(2.6, FLOOR + 2.7, -1.9), new Vec3(0.2, FLOOR + 0.6, 2.6));
		hideHud();
		this.frames = 0;
		String clip = "corn-2-growing-in-a-field";
		roll(clip, 8);

		for (int i = 0; i < 70 && onServer(level -> plants.stream().anyMatch(pos -> level.getBlockState(pos).isRandomlyTicking())); i++) {
			server(level -> plants.stream().filter(pos -> level.getBlockState(pos).isRandomlyTicking()).forEach(pos -> level.getBlockState(pos).randomTick(level, pos, level.getRandom())));
			roll(clip, 2);
		}

		roll(clip, 10);
		hideHud();
		long ripe = onServer(level -> plants.stream().filter(pos -> level.getBlockState(pos).getValue(CornCropBlock.AGE) == CornCropBlock.MAX_AGE).count());
		System.out.println("PLAYTHROUGH measured: " + ripe + " of " + plants.size() + " plants are ripe");
		check(ripe >= plants.size() - 4, "Only " + ripe + " are ripe");
	}

	/** Walks along the ripe plants and picks them. */
	private void harvest() {
		field();
		server(level -> BlockPos.betweenClosed(-4, FLOOR, 1, 4, FLOOR, 2).forEach(pos -> put(level, pos.immutable(), CornCropBlock.MAX_AGE)));
		stand(-2.5, -0.4, new Vec3(-2.5, FLOOR + 1.4, 1.5));
		this.frames = 0;
		String clip = "corn-3-harvesting";
		roll(clip, 10);

		for (int x = -3; x <= 2; x++) {
			BlockPos pos = new BlockPos(x, FLOOR + 1, 1);
			context.getInput().holdKey(options -> options.keyLeft);
			rollUntil(clip, () -> onServer(level -> player().getX()) > pos.getX() + 0.2);
			context.getInput().releaseKey(options -> options.keyLeft);
			roll(clip, 3);
			context.getInput().holdKey(options -> options.keyAttack);
			context.waitTick();
			context.getInput().releaseKey(options -> options.keyAttack);
			roll(clip, 5);
			check(onServer(level -> level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isAir()), "It is still there at " + pos);
		}

		// Back along the row, over what has fallen down.
		for (Vec3 goal : List.of(new Vec3(2.6, FLOOR, 1.4), new Vec3(-2.6, FLOOR, 1.4))) {
			context.getInput().holdKey(options -> options.keyUp);
			rollUntil(clip, () -> {
				turnTo(goal, 30.0F, 0.35F);
				return onServer(level -> player().position().subtract(goal).horizontalDistance()) < 0.5;
			});
			context.getInput().releaseKey(options -> options.keyUp);
		}

		roll(clip, 8);
		int corn = onServer(level -> player().getInventory().countItem(Corn.CORN));
		int left = onServer(level -> level.getEntitiesOfClass(ItemEntity.class, player().getBoundingBox().inflate(16.0)).stream().mapToInt(item -> item.getItem().getCount()).sum());
		System.out.println("PLAYTHROUGH measured: 6 plants gave them " + corn + " corn, and " + left + " things are still on the ground");
		check(corn >= 6, "They picked up " + corn + " corn, and " + left + " things are still on the ground");
	}

	private void rollUntil(String clip, BooleanSupplier isThere) {
		for (int i = 0; !isThere.getAsBoolean(); i++) {
			check(i < 100, "They do not get on, at " + onServer(level -> player().position()));
			roll(clip, 1);
		}
	}

	private void photographStalks() {
		clear();
		server(level -> {
			for (BlockPos pos : BlockPos.betweenClosed(-5, FLOOR, 3, 5, FLOOR, 3)) {
				for (int i = 0; i < CornStalksBlock.MAX_HEIGHT; i++) {
					level.setBlockAndUpdate(pos.above(i), Corn.STALKS.defaultBlockState().setValue(CornStalksBlock.EARS, i == 1 && pos.getX() % 3 == 0));
				}
			}

			level.setBlockAndUpdate(new BlockPos(3, FLOOR, 1), Corn.STALKS.defaultBlockState());

			for (int i = 0; i < 2; i++) {
				level.setBlockAndUpdate(new BlockPos(-2, FLOOR + i, 1), Corn.STALKS.defaultBlockState());
			}
		});
		watch(new Vec3(0.5, FLOOR + 1.7, -3.5), new Vec3(0.5, FLOOR + 1.3, 3.5));
		photograph("corn-stalks");
		watch(new Vec3(2.5, FLOOR + 1.7, 1.2), new Vec3(-1.5, FLOOR + 1.3, 3.2));
		photograph("corn-stalks-from-near");
		watch(new Vec3(3.5, FLOOR + 6.0, -1.0), new Vec3(0.5, FLOOR + 2.0, 3.5));
		photograph("corn-stalks-from-above");
	}

	// The way to the popcorn

	private void open(BlockPos pos, Class<?> menu) {
		lookAt(Vec3.atCenterOf(pos));
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(8);
		check(onServer(level -> menu.isInstance(player().containerMenu)), "It did not open");
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
	}

	/** From the inventory to a place of the window. */
	private void move(Item item, int slot) {
		server(level -> {
			check(player().getInventory().clearOrCountMatchingItems(stack -> stack.is(item), false, 1, player().inventoryMenu.getCraftSlots()) == 1, "They have no " + item);
			player().containerMenu.getSlot(slot).set(new ItemStack(item));
		});
	}

	/** Takes what the table offers, which has to be this. */
	private void take(Item item, int count) {
		ItemStack made = onServer(level -> player().containerMenu.getSlot(0).getItem().copy());
		check(made.is(item) && made.getCount() == count, "The table offers " + made);
		server(level -> player().containerMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player()));
	}

	private void kitchen() {
		clear();
		command("setblock 0 " + FLOOR + " 2 crafting_table");
		command("setblock 1 " + FLOOR + " 2 furnace[facing=north]");
		command("setblock -1 " + FLOOR + " 2 chest[facing=north]");
	}

	/** All of it in one film: corn, kernels, a bag, butter, the furnace with coal, and the meal. */
	private void makePopcorn() {
		kitchen();
		stand(0.9, 0.0, new Vec3(0.5, FLOOR + 0.6, 2.5), new ItemStack(Corn.CORN), new ItemStack(Items.BUNDLE), new ItemStack(Items.MILK_BUCKET), new ItemStack(Items.COAL));
		server(level -> player().getFoodData().setFoodLevel(8));
		this.frames = 0;
		String clip = "popcorn-1-the-whole-way";
		roll(clip, 16);
		open(new BlockPos(0, FLOOR, 2), CraftingMenu.class);
		craft(clip);
		server(level -> player().closeContainer());
		roll(clip, 8);
		open(new BlockPos(1, FLOOR, 2), AbstractFurnaceMenu.class);
		pop(clip);
		server(level -> player().closeContainer());
		roll(clip, 6);
		int place = onServer(level -> IntStream.range(0, 9).filter(i -> player().getInventory().getItem(i).is(Corn.BUTTERED_BAG)).findFirst().orElseThrow());
		context.getInput().pressKey(options -> options.keyHotbarSlots[place]);
		lookAt(new Vec3(0.9, FLOOR + 1.4, 8.0));
		roll(clip, 14);
		eat(clip);
	}

	private void craft(String clip) {
		roll(clip, 6);
		move(Corn.CORN, 5);
		roll(clip, 12);
		photographWithHud("corn-kernels-in-the-crafting-table");
		take(Corn.KERNELS, 12);
		roll(clip, 10);
		move(Items.BUNDLE, 5);
		roll(clip, 6);

		for (int slot : new int[] {1, 2, 3, 6, 9, 8, 7, 4}) {
			move(Corn.KERNELS, slot);
			roll(clip, 3);
		}

		roll(clip, 8);
		photographWithHud("popcorn-bag-in-the-crafting-table");
		take(Corn.UNPOPPED_BAG, 1);
		roll(clip, 10);
		move(Items.MILK_BUCKET, 5);
		roll(clip, 12);
		photographWithHud("butter-in-the-crafting-table");
		take(Corn.BUTTER, 4);
		roll(clip, 10);
		check(onServer(level -> player().containerMenu.getSlot(5).getItem().is(Items.BUCKET)), "The bucket is gone");
		server(level -> player().containerMenu.clicked(5, 0, ContainerInput.QUICK_MOVE, player()));
		move(Corn.UNPOPPED_BAG, 4);
		roll(clip, 4);
		move(Corn.BUTTER, 5);
		roll(clip, 12);
		photographWithHud("unpopped-buttered-popcorn-in-the-crafting-table");
		take(Corn.UNPOPPED_BUTTERED_BAG, 1);
		roll(clip, 12);
	}

	/** Every fourth picture is enough while it pops. */
	private void pop(String clip) {
		roll(clip, 4);
		move(Corn.UNPOPPED_BUTTERED_BAG, 0);
		roll(clip, 6);
		move(Items.COAL, 1);
		roll(clip, 4);

		for (int tick = 0; tick < 240 && onServer(level -> player().containerMenu.getSlot(2).getItem().isEmpty()); tick += 4) {
			filmLong(clip, this.frames++);
			context.waitTicks(4);
		}

		roll(clip, 10);
		photographWithHud("popcorn-in-the-furnace");
		check(onServer(level -> player().containerMenu.getSlot(2).getItem().is(Corn.BUTTERED_BAG)), "There is no popcorn");
		server(level -> player().containerMenu.clicked(2, 0, ContainerInput.QUICK_MOVE, player()));
		roll(clip, 10);
		check(onServer(level -> player().getInventory().countItem(Corn.BUTTERED_BAG)) == 1, "It did not arrive");
	}

	/** Until the bundle is back. */
	private void eat(String clip) {
		context.getInput().holdKey(options -> options.keyUse);

		for (int tick = 0; tick < 50 && onServer(level -> player().getMainHandItem().is(Corn.BUTTERED_BAG)); tick++) {
			roll(clip, 1);
		}

		context.getInput().releaseKey(options -> options.keyUse);
		roll(clip, 20);
		int food = onServer(level -> player().getFoodData().getFoodLevel());
		check(food == 14 && onServer(level -> player().getMainHandItem().is(Items.BUNDLE)), "They are at " + food + " with " + onServer(level -> player().getMainHandItem().toString()));
	}

	/** From the front, with nothing between them and the camera. */
	private void eat() {
		clear();
		stand(0.5, -1.5, new Vec3(0.5, FLOOR + 1.3, 6.0), new ItemStack(Corn.BUTTERED_BAG));
		server(level -> player().getFoodData().setFoodLevel(8));
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		context.waitTicks(10);
		this.frames = 0;
		roll("popcorn-2-eating-from-the-front", 8);
		eat("popcorn-2-eating-from-the-front");
	}
}
