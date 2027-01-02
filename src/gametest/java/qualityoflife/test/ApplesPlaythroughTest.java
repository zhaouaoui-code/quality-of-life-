package qualityoflife.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudStatusBarHeightRegistry;
import net.minecraft.SharedConstants;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.QualityOfLife;
import qualityoflife.apple.PurestIronApples;
import qualityoflife.apple.SilverHunger;
import qualityoflife.katana.Katanas;

/** Makes purest iron apples, eats them in fights, and looks at the silver drumsticks above the hunger. */
public class ApplesPlaythroughTest extends Playthrough {
	private static final int FLOOR = -60;
	/** More don't fit on the sheet of a clip. */
	private static final int MOST_PICTURES = 190;
	/** What the sheets of a longer clip are called. */
	private static final List<String> PARTS = List.of("", "-goes-on", "-ends");
	/** Of the window that the recipe book opens in. */
	private static final int WINDOW_WIDTH = 176;
	private static final int WINDOW_HEIGHT = 166;
	private static final List<Item> APPLES = List.of(Items.GOLDEN_APPLE, PurestIronApples.APPLE, Items.ENCHANTED_GOLDEN_APPLE, PurestIronApples.ENCHANTED_APPLE);

	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("apples")) {
			return;
		}

		this.context = context;
		ClientTickEvents.END_CLIENT_TICK.register(client -> SlowConnection.tick());
		TestWorldSave save;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			// Or the answers to all the commands would cover the pictures.
			context.runOnClient(client -> {
				client.options.chatVisibility().set(ChatVisiblity.HIDDEN);
				client.options.attackIndicator().set(AttackIndicatorStatus.CROSSHAIR);
			});
			command("gamerule advance_time false");
			command("gamerule spawn_mobs false");
			// Or the news about them would be in the films.
			command("advancement grant @a from minecraft:story/root");
			command("advancement grant @a from minecraft:adventure/root");
			context.waitTicks(20);
			step("the recipe book", this::openRecipeBook);
			step("crafting", this::craft);
			step("the apples", this::photographItems);
			step("holding them", this::hold);
			step("silver drumsticks", this::photographSilver);
			step("on a horse", this::ride);
			step("without hunger there is no silver", this::hide);
			step("through the eyes of a mob", this::watchThroughCow);
			step("the names of the effects", this::photographEffects);
			step("running with an empty stomach", this::run);
			step("somebody else", this::meetSomebody);
			step("a fight with a regular one", () -> fight("apple-1-regular-one-in-a-fight", PurestIronApples.APPLE, 6, 1, 20.0F));
			step("a fight with an enchanted one", () -> fight("apple-2-enchanted-one-in-a-fight", PurestIronApples.ENCHANTED_APPLE, 9, 16, 7.0F));
			step("a fight from the side", this::watchFight);
			step("the Nether", this::travel);
			step("a data pack", this::changeLoot);
			// Sometimes the client goes on showing water that is gone, and then it would be in all the films.
			step("under water", this::dive);
			step("before leaving", () -> {
				stand(at(0.5, 0.0, 0.5), at(0.5, 1.5, 8.0));
				server(level -> eat(player(), PurestIronApples.ENCHANTED_APPLE, 9));
				context.waitTicks(5);
			});
			save = singleplayer.getWorldSave();
		}

		try (TestSingleplayerContext singleplayer = save.open()) {
			this.world = singleplayer;
			singleplayer.getConnection().waitForChunksRender();
			step("after coming back", () -> {
				context.waitTicks(20);
				checkSilver(7);
				check(onServer(level -> player().getActiveEffects().size()) == 5, "Some effects are gone");
				photographWithHud("silver-after-coming-back");
			});
		}

		finish();
	}

	private static Vec3 at(double x, double y, double z) {
		return new Vec3(x, FLOOR + y, z);
	}

	/** Grass at noon, with nothing on it. */
	private void clear() {
		context.setScreen(() -> null);
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		command("time set noon");
		command("weather clear");
		command("fill -14 " + FLOOR + " -14 14 " + (FLOOR + 6) + " 14 air");
		command("fill -14 " + (FLOOR - 1) + " -14 14 " + (FLOOR - 1) + " 14 grass_block");
		server(level -> level.getEntitiesOfClass(Entity.class, new AABB(0.0, FLOOR, 0.0, 1.0, FLOOR + 1.0, 1.0).inflate(40.0), entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard));
	}

	/** In survival mode, with these in the first places of the hotbar. */
	private void stand(Vec3 pos, Vec3 target, ItemStack... hotbar) {
		server(level -> {
			ServerPlayer player = player();
			player.stopRiding();
			player.setGameMode(GameType.SURVIVAL);
			player.teleportTo(pos.x, pos.y, pos.z);
			player.getInventory().clearContent();
			player.removeAllEffects();
			player.setHealth(player.getMaxHealth());
			player.setAirSupply(player.getMaxAirSupply());
			player.getFoodData().setFoodLevel(20);
			player.getFoodData().setSaturation(5.0F);
			IntStream.range(0, hotbar.length).forEach(i -> player.getInventory().setItem(i, hotbar[i]));
		});
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(5);
		lookAt(target);
		context.waitTicks(15);
		clearToasts();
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

	/** The next pictures of a clip that began with a 0, two for each tick. */
	private void roll(String name) {
		for (int i = 0; i < 2; i++) {
			int part = this.frames / MOST_PICTURES;

			if (part < PARTS.size()) {
				filmOne(name + PARTS.get(part), this.frames++ % MOST_PICTURES, i / 2.0F);
			}
		}
	}

	private void roll(String name, int ticks) {
		for (int i = 0; i < ticks; i++) {
			roll(name);
			context.waitTick();
		}
	}

	/** At once, and then so many points of silver are gone. */
	private static void eat(ServerPlayer player, Item apple, int spent) {
		new ItemStack(apple).finishUsingItem(player.level(), player);
		SilverHunger.eatUp(player, spent);
	}

	/** On both sides of the connection. */
	private void checkSilver(int points) {
		int here = context.computeOnClient(client -> SilverHunger.left(client.player));
		int there = onServer(level -> SilverHunger.left(player()));
		check(here == points && there == points, "The client sees " + here + " and the server " + there + " instead of " + points);
	}

	// Making them

	/** Of the window in the middle of the screen. */
	private void pointAtWindow(double x, double y) {
		double[] position = context.computeOnClient(client -> {
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - WINDOW_WIDTH) / 2 + x) * scale, ((client.getWindow().getGuiScaledHeight() - WINDOW_HEIGHT) / 2 + y) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTicks(4);
	}

	private void click(double x, double y) {
		pointAtWindow(x, y);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(6);
	}

	private void openTable() {
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(8);
		check(onServer(level -> player().containerMenu instanceof CraftingMenu), "The table did not open");
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		clearToasts();
	}

	/** Who picks up ingots finds the recipe in the book, and a click on it puts everything into the table. */
	private void openRecipeBook() {
		clear();
		command("recipe take @a *");
		command("setblock 0 " + FLOOR + " 2 crafting_table");
		stand(at(0.5, 0.0, 0.0), at(0.5, 0.8, 2.5), ItemStack.EMPTY, new ItemStack(Items.APPLE));
		server(level -> level.addFreshEntity(new ItemEntity(level, 0.5, FLOOR + 0.2, 0.2, new ItemStack(Katanas.PUREST_IRON_INGOT, 8), 0.0, 0.0, 0.0)));
		waitUntil(level -> player().getInventory().countItem(Katanas.PUREST_IRON_INGOT) == 8, 60, "Nobody picked up the ingots");
		context.waitTicks(20);
		openTable();
		// The button beside the grid.
		click(15.0, 43.0);

		for (int place = 0; place < 10 && !onServer(level -> player().containerMenu.getSlot(0).getItem().is(PurestIronApples.APPLE)); place++) {
			// With the book the window is further to the right.
			click(-58.0 + 25.0 * (place % 5), 44.0 + 25.0 * (place / 5));
		}

		photographWithHud("apple-from-the-recipe-book");
		check(onServer(level -> player().containerMenu.getSlot(0).getItem().is(PurestIronApples.APPLE)), "No click in the recipe book made an apple");
		// The next one who opens a table sees no book again.
		click(15.0 + 77.0, 43.0);
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	private void craft() {
		clear();
		command("setblock 0 " + FLOOR + " 2 crafting_table");
		stand(at(0.5, 0.0, 0.0), at(0.5, 0.8, 2.5), ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.APPLE), new ItemStack(Katanas.PUREST_IRON_INGOT, 8));
		openTable();

		for (int i = 1; i <= 9; i++) {
			int slot = i;
			server(level -> {
				player().containerMenu.getSlot(slot).set(new ItemStack(slot == 5 ? Items.APPLE : Katanas.PUREST_IRON_INGOT));
				player().getInventory().getItem(slot == 5 ? 2 : 3).shrink(1);
			});
			context.waitTicks(2);
		}

		context.waitTicks(5);
		photographWithHud("apple-in-the-crafting-table");
		server(level -> player().containerMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player()));
		context.waitTicks(5);
		check(onServer(level -> player().getInventory().countItem(PurestIronApples.APPLE)) == 1, "It did not arrive");
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	// How they look

	private static List<ItemEntity> drops(Level level) {
		return level.getEntitiesOfClass(ItemEntity.class, new AABB(0.0, FLOOR, 0.0, 1.0, FLOOR + 1.0, 1.0).inflate(5.0));
	}

	private static void drop(ServerLevel level) {
		drops(level).forEach(Entity::discard);
		IntStream.range(0, APPLES.size()).forEach(i -> {
			ItemEntity drop = new ItemEntity(level, 1.75 - i * 0.75, FLOOR + 0.1, 2.3, new ItemStack(APPLES.get(i)), 0.0, 0.0, 0.0);
			drop.setNeverPickUp();
			level.addFreshEntity(drop);
		});
	}

	private void photographItems() {
		clear();
		stand(at(0.5, 0.0, 0.0), at(0.5, 0.8, 5.0));
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);

			// Each of ours right of the golden one.
			for (int i = 0; i < APPLES.size(); i++) {
				container.setItem(9 + 2 + i + i / 2, new ItemStack(APPLES.get(i)));
			}

			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Apples")));
		});
		context.waitTicks(10);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		clearToasts();
		photographWithHud("apples-beside-golden-ones");

		for (Item item : List.of(PurestIronApples.APPLE, PurestIronApples.ENCHANTED_APPLE)) {
			int[] place = context.computeOnClient(client -> {
				Slot slot = ((AbstractContainerScreen<?>) client.gui.screen()).getMenu().slots.stream().filter(each -> each.getItem().is(item)).findFirst().orElseThrow();
				return new int[] {slot.x + 8, slot.y + 8};
			});
			pointAtWindow(place[0], place[1]);
			photographWithHud(item == PurestIronApples.APPLE ? "apple-tooltip" : "apple-tooltip-enchanted");
		}

		server(level -> player().closeContainer());
		context.waitTicks(3);

		// And on the ground. They turn all the time, each from another side, so they are dropped again until all of them show their front at once.
		watch(at(0.6, 1.1, 0.2), at(0.6, 0.35, 2.3));
		boolean areSeen = false;

		for (int i = 0; i < 20 && !areSeen; i++) {
			server(ApplesPlaythroughTest::drop);
			context.waitTicks(5);

			for (int tick = 0; tick < 63 && !areSeen; tick++) {
				context.waitTick();
				areSeen = context.computeOnClient(client -> drops(client.level).stream().filter(drop -> Math.abs(Math.cos(ItemEntity.getSpin(drop.getAge(), drop.bobOffs))) > 0.8).count() == APPLES.size());
			}
		}

		photograph("apples-on-the-ground");
	}

	private void hold() {
		for (Item item : List.of(PurestIronApples.APPLE, PurestIronApples.ENCHANTED_APPLE)) {
			String name = item == PurestIronApples.APPLE ? "apple" : "apple-enchanted";
			clear();
			stand(at(0.5, 0.0, -2.0), at(0.5, 1.6, 8.0), new ItemStack(item, 2));
			photographWithHud(name + "-in-the-hand");
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			context.waitTicks(10);
			photographWithHud(name + "-in-the-hand-from-the-front");
		}
	}

	// Silver drumsticks

	/** From the lower edge of the screen to the upper edge of the silver. */
	private void checkHeight(String name, int expected) {
		int height = context.computeOnClient(client -> HudStatusBarHeightRegistry.getHeight(QualityOfLife.id(name)));
		System.out.println("PLAYTHROUGH measured: " + name + " is at " + height);
		check(height == expected, name + " is at " + height + " instead of " + expected);
	}

	private void photographSilver() {
		clear();
		stand(at(0.5, 0.0, 0.0), at(0.5, 1.5, 8.0));
		server(level -> player().getFoodData().setFoodLevel(13));
		context.waitTicks(5);
		photographWithHud("silver-none");
		// From one point to more than the row can show.
		int[][] amounts = {{4, 0}, {4, 1}, {16, 0}, {16, 9}};

		for (int[] amount : amounts) {
			server(level -> {
				player().removeAllEffects();
				eat(player(), amount[0] == 4 ? PurestIronApples.APPLE : PurestIronApples.ENCHANTED_APPLE, amount[1]);
				player().getFoodData().setFoodLevel(13);
			});
			context.waitTicks(5);
			checkSilver(amount[0] - amount[1]);
			photographWithHud("silver-" + (amount[0] - amount[1]) + "-points");
		}

		// Right above the hunger, which is as high as a row.
		checkHeight("silver_hunger", 49);
		command("effect give @a quality_of_life:silver_hunger 60 9");
		context.waitTicks(5);
		photographWithHud("silver-more-than-a-row");
		// With armor and yellow hearts on the other side.
		server(level -> {
			player().removeAllEffects();
			KatanaPlaythroughTest.armor(player());
			eat(player(), Items.ENCHANTED_GOLDEN_APPLE, 0);
			eat(player(), PurestIronApples.ENCHANTED_APPLE, 0);
		});
		context.waitTicks(5);
		photographWithHud("silver-and-yellow-hearts");
		server(level -> player().removeAllEffects());
		context.waitTicks(5);
		checkSilver(0);
		checkHeight("silver_hunger", 39);
	}

	/** With bubbles above the silver. */
	private void dive() {
		clear();
		command("fill -3 " + FLOOR + " -3 4 " + (FLOOR + 3) + " 6 water");
		command("fill -3 " + (FLOOR - 1) + " -3 4 " + (FLOOR - 1) + " 6 sand");

		for (Item apple : List.of(PurestIronApples.APPLE, PurestIronApples.ENCHANTED_APPLE)) {
			stand(at(0.5, 0.0, -2.0), at(0.5, 1.2, 6.0));
			server(level -> {
				eat(player(), apple, 0);
				player().getFoodData().setFoodLevel(13);
				player().setAirSupply(200);
			});
			context.waitTicks(5);
			photographWithHud(apple == PurestIronApples.APPLE ? "silver-under-water" : "silver-under-water-enchanted");
		}

		clear();
	}

	/** The game shows its hearts instead of the hunger, so they are above the silver. */
	private void ride() {
		for (Item apple : List.of(PurestIronApples.APPLE, PurestIronApples.ENCHANTED_APPLE)) {
			clear();
			stand(at(0.5, 0.0, -2.0), at(0.5, 1.5, 8.0));
			server(level -> {
				Horse horse = spawn(level, EntityTypes.HORSE, at(0.5, 0.0, -2.0), 0.0F);
				horse.setNoAi(true);
				horse.setTamed(true);
				horse.getAttribute(Attributes.MAX_HEALTH).setBaseValue(28.0);
				horse.setHealth(23.0F);
				check(player().startRiding(horse, true, true), "They don't get on the horse");
				eat(player(), apple, 0);
			});
			context.waitTicks(15);
			lookAt(at(0.5, 1.9, 8.0));
			context.waitTicks(5);
			checkHeight("silver_hunger_riding", 39);
			photographWithHud(apple == PurestIronApples.APPLE ? "silver-on-a-horse" : "silver-on-a-horse-enchanted");
		}

		server(level -> player().stopRiding());
		context.waitTicks(5);
	}

	/** Creative mode, spectators and F1. */
	private void hide() {
		clear();
		stand(at(0.5, 0.0, 0.0), at(0.5, 1.5, 8.0));
		server(level -> eat(player(), PurestIronApples.ENCHANTED_APPLE, 0));

		for (GameType mode : List.of(GameType.CREATIVE, GameType.SPECTATOR)) {
			server(level -> player().setGameMode(mode));
			context.waitTicks(5);
			photographWithHud("silver-hidden-in-" + mode.getName() + "-mode");
		}

		server(level -> player().setGameMode(GameType.SURVIVAL));
		context.waitTicks(5);
		photograph("silver-hidden-with-f1");
	}

	/** A mob has no bars. Spectators can do this, and with some other mods everybody. */
	private void watchThroughCow() {
		clear();
		stand(at(0.5, 0.0, 0.0), at(0.5, 1.5, 8.0));
		Mob cow = onServer(level -> spawn(level, EntityTypes.COW, at(0.5, 0.0, 3.0), 0.0F));
		server(level -> {
			eat(player(), PurestIronApples.ENCHANTED_APPLE, 0);
			player().setGameMode(GameType.SPECTATOR);
			player().setCamera(cow);
		});
		context.waitTicks(10);
		check(context.computeOnClient(client -> client.getCameraEntity() != null && client.getCameraEntity().getId() == cow.getId()), "They don't look through the eyes of the cow");
		photographWithHud("silver-through-the-eyes-of-a-cow");
		server(level -> {
			player().setCamera(player());
			player().setGameMode(GameType.SURVIVAL);
		});
		context.waitTicks(10);
		context.runOnClient(client -> client.setCameraEntity(client.level.getEntity(cow.getId())));
		context.waitTicks(5);
		photographWithHud("silver-through-the-eyes-of-a-cow-in-survival-mode");
		context.runOnClient(client -> client.setCameraEntity(client.player));
		context.waitTicks(5);
		checkHeight("silver_hunger", 49);
		server(level -> cow.discard());
	}

	private void photographEffects() {
		clear();
		stand(at(0.5, 0.0, 0.0), at(0.5, 1.5, 8.0), new ItemStack(PurestIronApples.APPLE), new ItemStack(PurestIronApples.ENCHANTED_APPLE));
		server(level -> eat(player(), PurestIronApples.ENCHANTED_APPLE, 0));
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(10);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		photographWithHud("apple-effects-in-the-inventory");
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	/** Also when everything takes longer: the client must not stop before the last silver is gone, and not go on after it. */
	private void run() {
		for (int delay : new int[] {0, 8}) {
			clear();
			stand(at(0.5, 0.0, -13.0), at(0.5, 1.5, 12.0));
			server(level -> {
				player().getFoodData().setFoodLevel(2);
				player().getFoodData().setSaturation(0.0F);
			});
			context.waitTicks(5);
			context.getInput().holdKey(options -> options.keyUp);
			context.getInput().holdKey(options -> options.keySprint);
			context.waitTicks(8);
			check(!context.computeOnClient(client -> client.player.isSprinting()), "They run with an empty stomach");
			server(level -> eat(player(), PurestIronApples.APPLE, 0));
			server(level -> player().getFoodData().setFoodLevel(2));
			SlowConnection.setDelay(delay);
			SlowConnection.CORRECTIONS.set(0);
			context.waitTicks(2 * delay + 5);
			boolean runs = context.computeOnClient(client -> client.player.isSprinting());

			// Running so far would take minutes.
			for (int i = 0; i < 40 && onServer(level -> SilverHunger.left(player())) > 1; i++) {
				server(level -> player().causeFoodExhaustion(0.5F));
				context.waitTick();
			}

			context.waitTicks(delay + 3);
			boolean goesOn = context.computeOnClient(client -> client.player.isSprinting());
			int left = context.computeOnClient(client -> SilverHunger.left(client.player));
			server(level -> player().causeFoodExhaustion(4.5F));
			context.waitTicks(2 * delay + 10);
			boolean stops = !context.computeOnClient(client -> client.player.isSprinting());
			context.getInput().releaseKey(options -> options.keyUp);
			context.getInput().releaseKey(options -> options.keySprint);
			SlowConnection.setDelay(0);
			context.waitTicks(5);
			int food = onServer(level -> player().getFoodData().getFoodLevel());
			System.out.println("PLAYTHROUGH measured: with " + delay * 50 + " ms of delay they run " + runs + ", with the last silver " + goesOn + " (" + left + "), stop without it " + stops + ", still have " + food + " food, and were put back " + SlowConnection.CORRECTIONS.get() + " times");
			check(runs && goesOn && left == 1 && stops && food == 2 && SlowConnection.CORRECTIONS.get() == 0, "Running doesn't work with a delay of " + delay);
			checkSilver(0);
		}
	}

	// Others

	private ServerPlayer samurai(ServerLevel level, Vec3 pos, float yaw) {
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes(new byte[] {7}), "Samurai"), false);
		ServerPlayer samurai = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, samurai, cookie);
		samurai.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		samurai.setGameMode(GameType.SURVIVAL);
		samurai.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		samurai.setYHeadRot(yaw);
		samurai.setYBodyRot(yaw);
		return samurai;
	}

	private void leave(ServerPlayer samurai) {
		server(level -> level.getServer().getPlayerList().remove(samurai));
		context.waitTicks(5);
	}

	/** What they have is their own business. */
	private void meetSomebody() {
		clear();
		stand(at(0.5, 0.0, -2.0), at(0.5, 1.2, 1.0));
		ServerPlayer samurai = onServer(level -> samurai(level, at(0.5, 0.0, 1.0), 180.0F));
		server(level -> {
			eat(samurai, PurestIronApples.ENCHANTED_APPLE, 0);
			samurai.doTick();
		});
		context.waitTicks(5);
		checkSilver(0);
		server(level -> eat(player(), PurestIronApples.APPLE, 1));
		context.waitTicks(5);
		checkSilver(3);
		int seen = context.computeOnClient(client -> SilverHunger.left((Player) client.level.getEntity(samurai.getId())));
		check(seen == 0 && onServer(level -> SilverHunger.left(samurai)) == 16, "They see " + seen + " of somebody else");
		leave(samurai);
	}

	// Fights

	private List<Mob> husks(ServerLevel level) {
		return level.getEntitiesOfClass(Mob.class, new AABB(0.0, FLOOR, 0.0, 1.0, FLOOR + 1.0, 1.0).inflate(40.0), mob -> mob.isAlive() && mob.getType() == EntityTypes.HUSK);
	}

	/** In two rows at the other end of the meadow. */
	private static void attack(ServerLevel level, LivingEntity victim, int count, double z) {
		for (int i = 0; i < count; i++) {
			Mob husk = spawn(level, EntityTypes.HUSK, at(0.5 + (i - (count - 1) / 2.0) * 0.9, 0.0, z + 1.5 * (i % 2)), 180.0F);
			husk.setBaby(false);
			husk.setTarget(victim);
		}
	}

	/** Who was the nearest one stays the target while they are within reach. */
	private Mob target(ServerLevel level, ServerPlayer player, Mob last) {
		return last != null && last.isAlive() && player.isWithinEntityInteractionRange(last, 0.0) ? last : husks(level).stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
	}

	/** Eats while they come, takes the katana and runs to meet them. */
	private void fight(String clip, Item apple, int count, int food, float health) {
		clear();
		stand(at(0.5, 0.0, -11.0), at(0.5, 1.3, 5.0), new ItemStack(apple), new ItemStack(Katanas.KATANA));
		server(level -> {
			ServerPlayer player = player();
			KatanaPlaythroughTest.armor(player);
			player.getInventory().setItem(Inventory.SLOT_OFFHAND, new ItemStack(Katanas.KATANA));
			player.getFoodData().setFoodLevel(food);
			player.getFoodData().setSaturation(0.0F);
			player.setHealth(health);
		});
		// The armor unlocks recipes, and there is smoke of the last fight.
		context.waitTicks(40);
		clearToasts();
		server(level -> attack(level, player(), count, 5.0));
		context.waitTicks(3);
		this.frames = 0;
		roll(clip, 6);
		context.getInput().holdKey(options -> options.keyUse);

		for (int i = 0; i < 50 && onServer(level -> player().getMainHandItem().is(apple)); i++) {
			roll(clip, 1);
		}

		context.getInput().releaseKey(options -> options.keyUse);
		check(onServer(level -> player().getMainHandItem().isEmpty() && SilverHunger.left(player()) > 0), "They did not eat it");
		roll(clip, 4);
		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		boolean ran = false;

		for (int i = 0; i < 40 && onServer(level -> husks(level).stream().noneMatch(husk -> husk.distanceTo(player()) < 4.0F)); i++) {
			roll(clip, 1);
			ran |= context.computeOnClient(client -> client.player.isSprinting());
		}

		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keySprint);
		check(ran, "They did not run");
		Mob[] target = {null};
		float[] angles = {0.0F, 2.7F};
		int clicks = 0;
		int ticks = 0;
		int after = 0;

		for (; ticks < 220 && after < 20; ticks++) {
			Vec3 aim = onServer(level -> {
				target[0] = target(level, player(), target[0]);
				return target[0] == null ? null : target[0].position().add(0.0, 1.25, 0.0);
			});
			after += aim == null ? 1 : 0;
			// They don't turn while they click, or they would miss.
			boolean clicksNow = aim != null && context.computeOnClient(client -> client.player.getAttackStrengthScale(0.5F) >= 1.0F && client.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Mob mob && mob.isAlive());

			if (clicksNow) {
				context.getInput().holdKey(options -> options.keyAttack);
				clicks++;
			} else if (aim != null) {
				float[] wanted = KatanaPlaythroughTest.angles(context.computeOnClient(client -> client.player.getEyePosition()), aim);

				for (int i = 0; i < 2; i++) {
					angles[0] = KatanaPlaythroughTest.turn(angles[0], wanted[0]);
					angles[1] = KatanaPlaythroughTest.turn(angles[1], wanted[1]);
				}

				context.getInput().lookAt(angles[0], angles[1]);
			}

			roll(clip);
			context.waitTick();
			context.getInput().releaseKey(options -> options.keyAttack);
		}

		int left = onServer(level -> husks(level).size());
		System.out.println("PLAYTHROUGH measured: after one " + apple + " " + clicks + " clicks and " + ticks + " ticks against " + count + " husks, " + left + " left, they have " + onServer(level -> player().getHealth() + " health, " + player().getFoodData().getFoodLevel() + " food and " + SilverHunger.left(player()) + " silver"));
		check(left == 0 && onServer(level -> player().isAlive()), left + " husks are left");
	}

	/** Somebody else with an enchanted one, seen from near. */
	private void watchFight() {
		clear();
		String clip = "apple-3-from-the-side";
		// The smoke of the last fight.
		context.waitTicks(60);
		context.runOnClient(client -> client.options.fov().set(50));
		watch(at(-3.9, 1.8, -3.6), at(0.5, 1.0, -2.6));
		ServerPlayer samurai = onServer(level -> samurai(level, at(0.5, 0.0, -4.0), 0.0F));
		server(level -> {
			KatanaPlaythroughTest.armor(samurai);
			samurai.getFoodData().setFoodLevel(14);
			samurai.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(PurestIronApples.ENCHANTED_APPLE));
			samurai.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Katanas.KATANA));
			// Or the husks push them out of the picture.
			samurai.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
			samurai.doTick();
			attack(level, samurai, 6, 3.5);
		});
		context.waitTicks(3);
		this.frames = 0;
		context.getInput().pressKey(InputConstants.KEY_F1);
		server(level -> samurai.gameMode.useItem(samurai, level, samurai.getMainHandItem(), InteractionHand.MAIN_HAND));
		Mob[] target = {null};
		int[] clicks = {0};
		int after = 0;

		for (int tick = 0; tick < 280 && after < 20; tick++) {
			server(level -> {
				if (!samurai.isUsingItem() && samurai.getMainHandItem().isEmpty()) {
					samurai.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Katanas.KATANA));
				}

				target[0] = target(level, samurai, target[0]);

				if (target[0] != null) {
					float[] wanted = KatanaPlaythroughTest.angles(samurai.getEyePosition(), target[0].position().add(0.0, 1.25, 0.0));
					samurai.setYRot(KatanaPlaythroughTest.turn(KatanaPlaythroughTest.turn(samurai.getYRot(), wanted[0]), wanted[0]));
					samurai.setXRot(KatanaPlaythroughTest.turn(samurai.getXRot(), wanted[1]));
					samurai.setYHeadRot(samurai.getYRot());
					samurai.setYBodyRot(samurai.getYRot());

					if (samurai.getMainHandItem().is(Katanas.KATANA) && samurai.getAttackStrengthScale(0.5F) >= 1.0F && samurai.isWithinEntityInteractionRange(target[0], 0.0)) {
						KatanaPlaythroughTest.click(samurai, target[0]);
						clicks[0]++;
					}
				}

				samurai.doTick();
			});
			after += target[0] == null ? 1 : 0;
			roll(clip);
			context.waitTick();
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		context.runOnClient(client -> client.options.fov().set(70));
		int left = onServer(level -> husks(level).size());
		float health = onServer(level -> samurai.getHealth());
		System.out.println("PLAYTHROUGH measured: the samurai needed " + clicks[0] + " clicks and has " + health + " health and " + onServer(level -> SilverHunger.left(samurai)) + " silver");
		leave(samurai);
		check(left == 0 && health > 0.0F, left + " husks are left, and the samurai has " + health + " health");
	}

	// The world

	/** Where the client makes a new player for itself. */
	private void travel() {
		clear();
		stand(at(0.5, 0.0, 0.0), at(0.5, 1.5, 8.0));
		server(level -> eat(player(), PurestIronApples.ENCHANTED_APPLE, 5));
		context.waitTicks(5);
		checkSilver(11);

		for (ResourceKey<Level> dimension : List.of(Level.NETHER, Level.OVERWORLD)) {
			command("execute in " + dimension.identifier() + " run tp @p 0.5 " + (dimension == Level.NETHER ? 130 : FLOOR) + " 0.5");
			context.waitTicks(40);
			world.getConnection().waitForChunksRender();
			checkSilver(11);
		}
	}

	/** One that puts more golden apples into the chests of dungeons, and takes them out of those of ruined portals. */
	private void changeLoot() throws Exception {
		Path pack = world.getServer().computeOnServer(server -> server.getWorldPath(LevelResource.DATAPACK_DIR)).resolve("apples");
		Path tables = pack.resolve("data/minecraft/loot_table/chests");
		Files.createDirectories(tables);
		var format = SharedConstants.getCurrentVersion().packVersion(PackType.SERVER_DATA);
		Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\": {\"description\": \"Apples\", \"min_format\": [%1$d, %2$d], \"max_format\": [%1$d, %2$d]}}".formatted(format.major(), format.minor()));
		Files.writeString(tables.resolve("simple_dungeon.json"), """
				{"type": "minecraft:chest", "pools": [{"rolls": 3, "entries": [{"type": "minecraft:item", "name": "minecraft:golden_apple", "modifier": {"type": "minecraft:set_count", "count": 2}}]}]}""");
		Files.writeString(tables.resolve("ruined_portal.json"), """
				{"type": "minecraft:chest", "pools": [{"rolls": 3, "entries": [{"type": "minecraft:item", "name": "minecraft:flint"}]}]}""");
		world.getServer().computeOnServer(server -> {
			server.getPackRepository().reload();
			return server.reloadResources(List.of("vanilla", "fabric", "file/apples"));
		}).get();
		context.waitTicks(20);
		int[] dungeon = open("chests/simple_dungeon");
		int[] portal = open("chests/ruined_portal");
		int[] pyramid = open("chests/desert_pyramid");
		System.out.println("PLAYTHROUGH measured: golden apples and ours in 100 chests: " + Arrays.toString(dungeon) + " in the changed dungeon, " + Arrays.toString(portal) + " in the changed portal and " + Arrays.toString(pyramid) + " in an old pyramid");
		check(dungeon[0] == 600 && dungeon[1] == 600 && portal[0] == 0 && portal[1] == 0 && pyramid[0] > 0 && pyramid[1] > 0, "A data pack doesn't change them");
		Files.delete(tables.resolve("simple_dungeon.json"));
		Files.delete(tables.resolve("ruined_portal.json"));
	}

	private int[] open(String name) {
		return onServer(level -> {
			LootTable table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace(name)));
			LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, player().position()).create(LootContextParamSets.CHEST);
			int[] found = new int[2];

			for (int i = 1; i <= 100; i++) {
				table.getRandomItems(params, i).forEach(stack -> {
					found[0] += stack.is(Items.GOLDEN_APPLE) ? stack.getCount() : 0;
					found[1] += stack.is(PurestIronApples.APPLE) ? stack.getCount() : 0;
				});
			}

			return found;
		});
	}
}
