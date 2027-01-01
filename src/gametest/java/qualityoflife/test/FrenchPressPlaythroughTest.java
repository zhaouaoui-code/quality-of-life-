package qualityoflife.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.FrenchPressBlock;
import qualityoflife.coffee.FrenchPressBlock.Liquid;
import qualityoflife.coffee.FrenchPressBlockEntity;
import qualityoflife.coffee.Roast;

/** Makes a French press, looks at it from all sides, brews coffee in it, and drinks it. */
public class FrenchPressPlaythroughTest extends Playthrough {
	private static final int FLOOR = -60;
	/** On a counter, so that it stands at the height of the eyes. */
	private static final BlockPos PLACE = new BlockPos(0, FLOOR + 1, 0);
	private static final Vec3 MIDDLE = Vec3.atBottomCenterOf(PLACE).add(0.0, 0.5, 0.0);
	private static final List<Roast> ROASTS = List.of(Roast.LIGHT, Roast.MID, Roast.DARK);
	private static final Item DARK = Coffee.BEANS.get(Roast.DARK);

	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("french press")) {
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
			step("the recipe", this::photographRecipe);
			step("crafting", this::craft);
			step("items", this::photographItems);
			step("holding it", this::hold);
			step("brewing", this::brew);
			step("brewing from near", this::watchBrewing);
			step("all directions", this::photographDirections);
			step("everything that can be in it", this::photographContents);
			step("all mixtures", this::photographMixtures);
			step("from all sides", () -> orbit("press-from-all-sides"));
			context.runOnClient(client -> client.options.improvedTransparency().set(true));
			step("with improved transparency", () -> orbit("press-with-improved-transparency"));
			step("everything with improved transparency", this::photographContents);
		}

		finish();
	}

	/** A counter on the grass at noon, with nothing on it. */
	private void clear() {
		context.setScreen(() -> null);
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		command("time set noon");
		command("weather clear");
		command("fill -8 " + FLOOR + " -8 8 " + (FLOOR + 6) + " 8 air");
		command("fill -4 " + FLOOR + " 0 4 " + FLOOR + " 0 birch_planks");
		server(level -> level.getEntitiesOfClass(Entity.class, new AABB(PLACE).inflate(40.0), entity -> entity != player()).forEach(Entity::discard));
	}

	/** In survival mode in front of the counter, with these in the first places of the hotbar. */
	private void stand(double x, double z, Vec3 target, ItemStack... hotbar) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(x, FLOOR, z);
			player().getInventory().clearContent();
			player().removeAllEffects();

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

	/** Without the keys. */
	private void put(BlockPos pos, Direction facing, Liquid liquid, int brewed, Roast... beans) {
		server(level -> {
			level.setBlockAndUpdate(pos, Coffee.FRENCH_PRESS.defaultBlockState().setValue(FrenchPressBlock.FACING, facing).setValue(FrenchPressBlock.LIQUID, liquid));
			FrenchPressBlockEntity press = (FrenchPressBlockEntity) level.getBlockEntity(pos);
			var tag = press.saveCustomOnly(level.registryAccess());
			tag.putIntArray("beans", List.of(beans).stream().mapToInt(Roast::ordinal).toArray());
			tag.putInt("brewed", brewed);
			press.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
			level.sendBlockUpdated(pos, press.getBlockState(), press.getBlockState(), Block.UPDATE_CLIENTS);
		});
	}

	private BlockState press() {
		return onServer(level -> level.getBlockState(PLACE));
	}

	// Making it

	private void frame(int x, int y, Item item) {
		server(level -> {
			ItemFrame frame = new ItemFrame(level, new BlockPos(x, FLOOR + y, 1), Direction.NORTH);
			frame.setItem(new ItemStack(item));
			level.addFreshEntity(frame);
		});
	}

	/** What it is made of, one below the other on a wall, and the finished one beside it. */
	private void photographRecipe() {
		clear();
		command("fill -2 " + FLOOR + " 2 3 " + (FLOOR + 3) + " 2 white_concrete");
		command("fill -4 " + FLOOR + " 0 4 " + FLOOR + " 0 air");
		command("setblock -1 " + FLOOR + " 1 birch_planks");
		frame(1, 2, Items.GLASS_BOTTLE);
		frame(1, 1, Coffee.PAN.asItem());
		frame(1, 0, Items.GLASS_BOTTLE);
		put(new BlockPos(-1, FLOOR + 1, 1), Direction.NORTH, Liquid.NONE, 0);
		watch(new Vec3(0.55, FLOOR + 1.6, -0.7), new Vec3(0.45, FLOOR + 1.5, 1.5));
		photograph("press-and-what-it-is-made-of");
	}

	private void craft() {
		clear();
		command("fill -4 " + FLOOR + " 0 4 " + FLOOR + " 0 air");
		command("setblock 0 " + FLOOR + " 1 crafting_table");
		command("setblock 1 " + FLOOR + " 0 birch_planks");
		put(new BlockPos(1, FLOOR + 1, 0), Direction.WEST, Liquid.NONE, 0);
		stand(0.5, -0.9, new Vec3(0.5, FLOOR + 0.8, 1.5));
		context.getInput().pressKey(options -> options.keyHotbarSlots[8]);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(8);
		check(onServer(level -> player().containerMenu instanceof CraftingMenu), "The table did not open");
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		this.frames = 0;
		String clip = "press-crafting";
		roll(clip, 6);

		for (int i = 0; i < 3; i++) {
			int slot = 2 + 3 * i;
			ItemStack stack = new ItemStack(i == 1 ? Coffee.PAN : Items.GLASS_BOTTLE);
			server(level -> player().containerMenu.getSlot(slot).set(stack));
			roll(clip, 10);
		}

		photographWithHud("press-in-the-crafting-table");
		ItemStack made = onServer(level -> player().containerMenu.getSlot(0).getItem().copy());
		check(made.is(Coffee.FRENCH_PRESS.asItem()) && made.getCount() == 1, "The table offers " + made);
		server(level -> player().containerMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player()));
		roll(clip, 12);
		check(onServer(level -> player().getInventory().countItem(Coffee.FRENCH_PRESS.asItem())) == 1, "It did not arrive");
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	private void photographItems() {
		clear();
		stand(0.5, -0.9, MIDDLE);
		List<Item> items = new ArrayList<>(List.of(Coffee.FRENCH_PRESS.asItem(), Coffee.PAN.asItem(), Items.BREWING_STAND, Items.GLASS_BOTTLE, Items.POTION));
		items.addAll(Coffee.DRINKS.values());
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);

			for (int i = 0; i < items.size(); i++) {
				container.setItem(i + 9, new ItemStack(items.get(i), i == 0 ? 3 : 1));
			}

			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Coffee")));
		});
		context.waitTicks(10);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		photographWithHud("press-in-the-inventory");
		context.setScreen(() -> null);
		context.waitTicks(3);

		// And on the ground.
		server(level -> {
			for (int i = 0; i < 2; i++) {
				ItemEntity drop = new ItemEntity(level, i, FLOOR + 0.1, -2.0, new ItemStack(Coffee.FRENCH_PRESS, 1 + 2 * i), 0.0, 0.0, 0.0);
				drop.setNeverPickUp();
				level.addFreshEntity(drop);
			}
		});
		watch(new Vec3(0.5, FLOOR + 0.9, -3.6), new Vec3(0.5, FLOOR + 0.35, -2.0));
		photograph("press-on-the-ground");
	}

	private void hold() {
		clear();
		stand(0.5, -2.0, new Vec3(0.5, FLOOR + 1.6, 8.0), new ItemStack(Coffee.FRENCH_PRESS, 2));
		photographWithHud("press-in-the-hand");

		for (CameraType camera : List.of(CameraType.THIRD_PERSON_FRONT, CameraType.THIRD_PERSON_BACK)) {
			context.runOnClient(client -> client.options.setCameraType(camera));
			context.waitTicks(10);
			photographWithHud("press-in-the-hand-" + camera.name().toLowerCase(Locale.ROOT).replace('_', '-'));
		}

		// It also fits into a frame.
		clear();
		command("fill -4 " + FLOOR + " 2 4 " + (FLOOR + 3) + " 2 white_concrete");
		command("fill -4 " + FLOOR + " 0 4 " + FLOOR + " 0 air");
		frame(0, 1, Coffee.FRENCH_PRESS.asItem());
		watch(new Vec3(0.5, FLOOR + 1.6, -0.4), new Vec3(0.5, FLOOR + 1.5, 1.9));
		photograph("press-in-a-frame");
	}

	// Brewing

	private void use(String clip, int ticks) {
		context.getInput().pressKey(options -> options.keyUse);
		roll(clip, ticks);
	}

	/** With the keys, as a player would do it: places it, puts two beans and water in, waits, takes the coffee and drinks it. */
	private void brew() {
		clear();
		Vec3 top = Vec3.atBottomCenterOf(PLACE);
		stand(0.5, -0.9, top, new ItemStack(Coffee.FRENCH_PRESS), new ItemStack(DARK, 2), CoffeeTest.water());
		this.frames = 0;
		String clip = "press-1-filling";
		roll(clip, 6);
		use(clip, 2);
		check(press().is(Coffee.FRENCH_PRESS) && press().getValue(FrenchPressBlock.FACING) == Direction.NORTH, "There is " + press());
		lookAt(MIDDLE);
		roll(clip, 6);
		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
		roll(clip, 10);
		use(clip, 10);
		use(clip, 10);
		context.getInput().pressKey(options -> options.keyHotbarSlots[2]);
		roll(clip, 10);
		check(press().getValue(FrenchPressBlock.LIQUID) == Liquid.NONE, "There is " + press());
		use(clip, 4);
		check(press().getValue(FrenchPressBlock.LIQUID) == Liquid.WATER && press().getValue(FrenchPressBlock.BREWING), "There is " + press());
		check(onServer(level -> player().getMainHandItem().is(Items.GLASS_BOTTLE) && player().getInventory().countItem(DARK) == 0), "They still have the beans or the water");
		context.getInput().pressKey(InputConstants.KEY_F1);
		this.frames = 0;
		roll("press-2-drawing", 96);
		this.frames = 0;
		roll("press-3-pressing", 110);
		check(!press().getValue(FrenchPressBlock.BREWING) && press().getValue(FrenchPressBlock.LIQUID) == Liquid.DARK, "There is " + press());
		context.getInput().pressKey(InputConstants.KEY_F1);
		this.frames = 0;
		clip = "press-4-taking-and-drinking";
		roll(clip, 8);
		use(clip, 14);
		check(press().getValue(FrenchPressBlock.LIQUID) == Liquid.NONE && onServer(level -> player().getMainHandItem().is(Coffee.DRINKS.get(Roast.DARK))), "They got no coffee");
		context.getInput().holdKey(options -> options.keyUse);

		for (int tick = 0; tick < 40 && !onServer(level -> player().hasEffect(Coffee.COFFEE_RUSH)); tick++) {
			roll(clip, 1);
		}

		context.getInput().releaseKey(options -> options.keyUse);
		roll(clip, 20);
		check(onServer(level -> player().hasEffect(Coffee.COFFEE_RUSH) && player().getMainHandItem().is(Items.GLASS_BOTTLE)), "They did not drink it");

		// With an empty hand it tells what is missing.
		stand(0.5, -0.9, MIDDLE);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		photographWithHud("press-says-what-is-missing");
	}

	/** From nearer, and with other beans. */
	private void watchBrewing() {
		clear();
		put(PLACE, Direction.NORTH, Liquid.NONE, 0, Roast.MID, Roast.MID);
		watch(MIDDLE.add(-0.3, 0.4, -0.95), MIDDLE.add(0.0, 0.1, 0.0));
		server(level -> level.setBlockAndUpdate(PLACE, level.getBlockState(PLACE).setValue(FrenchPressBlock.LIQUID, Liquid.WATER).setValue(FrenchPressBlock.BREWING, true)));
		context.getInput().pressKey(InputConstants.KEY_F1);
		this.frames = 0;

		// Every second picture is enough for so long a clip.
		for (int tick = 0; tick < FrenchPressBlockEntity.BREW_TICKS + 20; tick += 2) {
			filmOne("press-brewing-from-near", this.frames++);
			context.waitTicks(2);
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		check(press().getValue(FrenchPressBlock.LIQUID) == Liquid.MID && !press().getValue(FrenchPressBlock.BREWING), "There is " + press());
	}

	// How it looks

	private void photographDirections() {
		clear();
		int x = -3;

		for (Direction facing : Direction.Plane.HORIZONTAL) {
			put(new BlockPos(x, FLOOR + 1, 0), facing, Liquid.MID, 150, Roast.MID, Roast.MID);
			x += 2;
		}

		watch(MIDDLE.add(-0.5, 0.5, -3.2), MIDDLE.add(-0.5, 0.0, 0.0));
		photograph("press-all-directions");
		watch(MIDDLE.add(-0.5, 2.4, -2.6), MIDDLE.add(-0.5, 0.0, 0.0));
		photograph("press-all-directions-from-above");
		watch(MIDDLE.add(-0.5, 0.5, 3.2), MIDDLE.add(-0.5, 0.0, 0.0));
		photograph("press-all-directions-from-behind");
	}

	/** Empty, with water, and with each coffee. Behind them are water and stained glass, which are see-through too. */
	private void photographContents() {
		String name = context.computeOnClient(client -> client.options.improvedTransparency().get()) ? "press-everything-with-improved-transparency" : "press-everything";
		clear();

		for (Liquid liquid : Liquid.values()) {
			Roast roast = liquid.compareTo(Liquid.WATER) > 0 ? Roast.valueOf(liquid.name()) : Roast.MID;
			put(new BlockPos(liquid.ordinal() - 2, FLOOR + 1, 0), Direction.NORTH, liquid, liquid.compareTo(Liquid.WATER) > 0 ? FrenchPressBlockEntity.BREW_TICKS : 0, roast, roast);
		}

		watch(MIDDLE.add(0.0, 0.55, -2.5), MIDDLE.add(0.0, 0.0, 0.0));
		photograph(name);
		watch(MIDDLE.add(0.0, 1.9, -1.9), MIDDLE.add(0.0, 0.0, 0.0));
		photograph(name + "-from-above");
		command("fill -3 " + (FLOOR + 1) + " 1 0 " + (FLOOR + 2) + " 1 light_blue_stained_glass");
		command("fill 1 " + (FLOOR + 1) + " 1 3 " + (FLOOR + 2) + " 1 water");
		command("fill 1 " + (FLOOR + 1) + " -1 3 " + (FLOOR + 1) + " -1 yellow_stained_glass_pane");
		watch(MIDDLE.add(0.0, 0.55, -2.8), MIDDLE.add(0.0, 0.0, 0.0));
		photograph(name + "-between-glass-and-water");
	}

	/** Before and after the brewing. */
	private void photographMixtures() {
		for (Roast one : ROASTS) {
			clear();

			for (Roast other : ROASTS) {
				put(PLACE.east(2 - other.ordinal()), Direction.NORTH, Liquid.NONE, 0, one, other);
				Roast weaker = one.compareTo(other) < 0 ? one : other;
				put(PLACE.offset(2 - other.ordinal(), 1, 1), Direction.NORTH, Liquid.valueOf(weaker.name()), FrenchPressBlockEntity.BREW_TICKS, one, other);
			}

			command("fill -1 " + (FLOOR + 1) + " 1 1 " + (FLOOR + 1) + " 1 birch_planks");
			watch(MIDDLE.add(0.0, 1.0, -1.7), MIDDLE.add(0.0, 0.25, 0.0));
			photograph("press-mixtures-with-" + one.name().toLowerCase(Locale.ROOT) + "-beans");
		}
	}

	/** Once around it, and a bit up and down, while the plunger is halfway. */
	private void orbit(String clip) {
		clear();
		put(PLACE, Direction.NORTH, Liquid.MID, 150, Roast.MID, Roast.MID);
		context.getInput().pressKey(InputConstants.KEY_F1);
		this.frames = 0;

		for (int angle = 0; angle < 360; angle += 10) {
			Vec3 camera = MIDDLE.add(new Vec3(0.0, 0.5 + 0.5 * Math.sin(Math.toRadians(angle)), -1.3).yRot((float) Math.toRadians(angle)));
			server(level -> {
				player().setGameMode(GameType.SPECTATOR);
				player().teleportTo(camera.x, camera.y - 1.62, camera.z);
			});
			context.waitTicks(3);
			lookAt(MIDDLE);
			context.waitTicks(2);
			filmOne(clip, this.frames++);
			context.waitTick();
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
	}
}
