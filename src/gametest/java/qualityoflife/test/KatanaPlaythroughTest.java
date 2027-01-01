package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import qualityoflife.elemental.Elementals;
import qualityoflife.katana.Katanas;

/** Makes two katanas out of ferrite dust, looks at them from everywhere, and fights with them. */
public class KatanaPlaythroughTest extends Playthrough {
	private static final int FLOOR = -60;
	/** More don't fit on the sheet of a clip. */
	private static final int MOST_PICTURES = 190;
	/** What the sheets of a longer clip are called. */
	private static final List<String> PARTS = List.of("", "-goes-on", "-ends");
	/** Almost as fast as two katanas can. */
	private static final int CLICK_TICKS = 11;
	/** A swing, two cuts and three cuts. */
	private static final int PATTERN = 3;
	/** Of the window that the recipe book opens in. */
	private static final int WINDOW_WIDTH = 176;
	private static final int WINDOW_HEIGHT = 166;

	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("katana")) {
			return;
		}

		this.context = context;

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
			step("smelting", this::smelt);
			step("the recipe book", this::openRecipeBook);
			step("crafting", this::craft);
			step("items", this::photographItems);
			step("on the ground", this::photographGround);
			step("holding them", this::hold);
			step("somebody else holds them", this::watchHolding);
			step("one husk", this::killHusk);
			step("ten clicks", this::clickTenTimes);
			step("getting hit", this::getHit);
			step("the pattern", this::showPattern);
			step("the pattern from the side", this::watchPattern);
			step("three husks", this::hitThree);
			step("three husks from the side", this::watchThree);
			step("clicking too fast", this::clickFast);
			step("a friend", this::hitFriend);
			step("the pattern while walking", this::walk);
			step("other fighters", this::watchOthers);
			step("a fight", this::fight);
			step("a fight from the side", this::watchFight);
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
		command("fill -12 " + FLOOR + " -12 12 " + (FLOOR + 6) + " 12 air");
		command("fill -12 " + (FLOOR - 1) + " -12 12 " + (FLOOR - 1) + " 12 grass_block");
		server(level -> level.getEntitiesOfClass(Entity.class, new AABB(0.0, FLOOR, 0.0, 1.0, FLOOR + 1.0, 1.0).inflate(40.0), entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard));
	}

	/** In survival mode, with these in the hands. */
	private void stand(Vec3 pos, Vec3 target, ItemStack main, ItemStack off) {
		server(level -> {
			ServerPlayer player = player();
			player.setGameMode(GameType.SURVIVAL);
			player.teleportTo(pos.x, pos.y, pos.z);
			player.getInventory().clearContent();
			player.removeAllEffects();
			player.setHealth(player.getMaxHealth());
			player.getFoodData().setFoodLevel(20);
			player.getInventory().setItem(0, main);
			player.getInventory().setItem(Inventory.SLOT_OFFHAND, off);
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

	private void zoom(int angle) {
		context.runOnClient(client -> client.options.fov().set(angle));
	}

	/** The next pictures of a clip that began with a 0. */
	private void roll(String name, int ticks) {
		for (int i = 0; i < ticks; i++) {
			if (this.frames < MOST_PICTURES) {
				filmOne(name, this.frames++);
			}

			context.waitTick();
		}
	}

	private static ItemStack katana() {
		return new ItemStack(Katanas.KATANA);
	}

	// Making them

	private void smelt() {
		clear();
		command("setblock 0 " + FLOOR + " 2 furnace[facing=north]");
		BlockPos pos = new BlockPos(0, FLOOR, 2);
		stand(at(0.5, 0.0, 0.0), at(0.5, 0.5, 2.5), ItemStack.EMPTY, ItemStack.EMPTY);
		server(level -> {
			AbstractFurnaceBlockEntity furnace = (AbstractFurnaceBlockEntity) level.getBlockEntity(pos);
			furnace.setItem(0, new ItemStack(Katanas.FERRITE_DUST, 5));
			furnace.setItem(1, new ItemStack(Items.COAL, 3));
		});
		context.waitTicks(490);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		clearToasts();
		photographWithHud("katana-smelting-the-dust");
		ItemStack made = onServer(level -> ((AbstractFurnaceBlockEntity) level.getBlockEntity(pos)).getItem(2).copy());
		check(made.is(Katanas.PUREST_IRON_NUGGET) && made.getCount() == 2, "The furnace made " + made);
		server(level -> player().closeContainer());
		context.waitTicks(3);
	}

	/** Of the window in the middle of the screen. */
	private void click(double x, double y) {
		double[] position = context.computeOnClient(client -> {
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - WINDOW_WIDTH) / 2 + x) * scale, ((client.getWindow().getGuiScaledHeight() - WINDOW_HEIGHT) / 2 + y) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTicks(3);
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

	/** Who picks up ingots finds both recipes in the book, and a click on the one of the katana puts it into the table. */
	private void openRecipeBook() {
		clear();
		command("recipe take @a *");
		command("setblock 0 " + FLOOR + " 2 crafting_table");
		stand(at(0.5, 0.0, 0.0), at(0.5, 0.8, 2.5), ItemStack.EMPTY, ItemStack.EMPTY);
		server(level -> level.addFreshEntity(new ItemEntity(level, 0.5, FLOOR + 0.2, 0.2, new ItemStack(Katanas.PUREST_IRON_INGOT, 2), 0.0, 0.0, 0.0)));
		waitUntil(level -> player().getInventory().countItem(Katanas.PUREST_IRON_INGOT) == 2, 60, "Nobody picked up the ingots");
		context.waitTicks(20);
		photographWithHud("katana-recipes-are-new");
		openTable();
		// The button beside the grid.
		click(15.0, 43.0);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(5);
		photographWithHud("katana-in-the-recipe-book");
		server(level -> player().getInventory().add(new ItemStack(Elementals.WAVE_ROD)));
		context.waitTicks(10);
		clearToasts();

		for (int place = 0; place < 10 && !onServer(level -> player().containerMenu.getSlot(0).getItem().is(Katanas.KATANA)); place++) {
			// With the book the window is further to the right.
			click(-58.0 + 25.0 * (place % 5), 44.0 + 25.0 * (place / 5));
		}

		photographWithHud("katana-from-the-recipe-book");
		check(onServer(level -> player().containerMenu.getSlot(0).getItem().is(Katanas.KATANA)), "No click in the recipe book made a katana");
		// The next one who opens a table sees no book again.
		click(15.0 + 77.0, 43.0);
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	private void craft() {
		clear();
		command("setblock 0 " + FLOOR + " 2 crafting_table");
		stand(at(0.5, 0.0, 0.0), at(0.5, 0.8, 2.5), ItemStack.EMPTY, ItemStack.EMPTY);
		server(level -> {
			player().getInventory().setItem(3, new ItemStack(Katanas.PUREST_IRON_NUGGET, 18));
			player().getInventory().setItem(4, new ItemStack(Elementals.WAVE_ROD));
		});
		context.waitTicks(5);
		openTable();
		this.frames = 0;
		String clip = "katana-crafting";
		roll(clip, 4);

		for (int i = 1; i <= 9; i++) {
			int slot = i;
			server(level -> {
				player().containerMenu.getSlot(slot).set(new ItemStack(Katanas.PUREST_IRON_NUGGET, 2));
				player().getInventory().getItem(3).shrink(2);
			});
			roll(clip, 2);
		}

		roll(clip, 6);
		server(level -> {
			player().containerMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player());
			player().containerMenu.broadcastChanges();
		});
		roll(clip, 10);
		check(onServer(level -> player().getInventory().countItem(Katanas.PUREST_IRON_INGOT)) == 2, "18 nuggets made " + onServer(level -> player().getInventory().countItem(Katanas.PUREST_IRON_INGOT)) + " ingots");

		for (int i = 0; i < 3; i++) {
			int slot = 2 + 3 * i;
			ItemStack stack = new ItemStack(i == 2 ? Elementals.WAVE_ROD : Katanas.PUREST_IRON_INGOT);
			server(level -> {
				player().getInventory().clearOrCountMatchingItems(item -> item.is(stack.getItem()), false, 1, player().inventoryMenu.getCraftSlots());
				player().containerMenu.getSlot(slot).set(stack);
			});
			roll(clip, 9);
		}

		photographWithHud("katana-in-the-crafting-table");
		server(level -> player().containerMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player()));
		roll(clip, 12);
		check(onServer(level -> player().getInventory().countItem(Katanas.KATANA)) == 1, "It did not arrive");
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	// How they look

	private void photographItems() {
		clear();
		stand(at(0.5, 0.0, 0.0), at(0.5, 0.8, 5.0), ItemStack.EMPTY, ItemStack.EMPTY);
		// What looks alike stands one below the other.
		List<Item> items = List.of(Items.GHAST_TEAR, Katanas.PUREST_IRON_NUGGET, Items.IRON_NUGGET, Katanas.PUREST_IRON_INGOT, Items.IRON_INGOT, Katanas.FERRITE_DUST, Katanas.KATANA, Items.IRON_SWORD, Items.NETHERITE_SWORD);
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);

			for (int i = 0; i < items.size(); i++) {
				container.setItem(i + 9, new ItemStack(items.get(i)));
			}

			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Katana")));
		});
		context.waitTicks(10);
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		clearToasts();
		photographWithHud("katana-in-the-inventory");

		for (Item item : List.of(Katanas.KATANA, Katanas.PUREST_IRON_NUGGET)) {
			double[] position = context.computeOnClient(client -> {
				Slot slot = ((AbstractContainerScreen<?>) client.gui.screen()).getMenu().slots.get(9 + items.indexOf(item));
				int scale = client.getWindow().getGuiScale();
				return new double[] {((client.getWindow().getGuiScaledWidth() - WINDOW_WIDTH) / 2 + slot.x + 8) * scale, ((client.getWindow().getGuiScaledHeight() - WINDOW_HEIGHT) / 2 + slot.y + 8) * scale};
			});
			context.getInput().setCursorPos(position[0], position[1]);
			context.waitTicks(4);
			photographWithHud(item == Katanas.KATANA ? "katana-tooltip" : "katana-nugget-tooltip");
		}

		server(level -> player().closeContainer());
		context.waitTicks(3);
	}

	private void photographGround() {
		clear();
		List<Item> items = List.of(Items.IRON_SWORD, Katanas.KATANA, Katanas.PUREST_IRON_INGOT, Katanas.PUREST_IRON_NUGGET, Katanas.FERRITE_DUST);
		server(level -> {
			for (int i = 0; i < items.size(); i++) {
				ItemEntity drop = new ItemEntity(level, 2.0 - 0.8 * i, FLOOR + 0.1, 2.0, new ItemStack(items.get(i)), 0.0, 0.0, 0.0);
				drop.setNeverPickUp();
				level.addFreshEntity(drop);
			}
		});
		watch(at(0.4, 1.0, 0.0), at(0.4, 0.3, 2.0));
		photograph("katana-on-the-ground");

		// In frames it can be seen at rest.
		clear();
		command("fill -2 " + FLOOR + " 3 3 " + (FLOOR + 3) + " 3 white_concrete");
		server(level -> {
			for (int i = 0; i < 3; i++) {
				ItemFrame frame = new ItemFrame(level, new BlockPos(1 - i, FLOOR + 1, 2), Direction.NORTH);
				frame.setItem(new ItemStack(List.of(Items.IRON_SWORD, Katanas.KATANA, Katanas.PUREST_IRON_NUGGET).get(i)));
				level.addFreshEntity(frame);
			}
		});
		watch(at(0.5, 1.6, 0.6), at(0.5, 1.5, 3.0));
		photograph("katana-in-a-frame");
	}

	/** One in each hand, in the eyes of who holds them and of everybody else, and one alone in either hand. */
	private void hold() {
		clear();
		Vec3 pos = at(0.5, 0.0, 0.0);
		Vec3 target = at(0.5, 1.6, 10.0);
		stand(pos, target, katana(), katana());
		photographWithHud("katana-in-each-hand");
		photographFromOutside("katana-in-each-hand");
		stand(pos, target, katana(), ItemStack.EMPTY);
		photographWithHud("katana-in-the-main-hand");
		stand(pos, target, ItemStack.EMPTY, katana());
		photographWithHud("katana-in-the-off-hand");
		photographFromOutside("katana-in-the-off-hand");
		stand(pos, target, new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD));
		photographWithHud("katana-iron-swords-to-compare");
		photographFromOutside("katana-iron-swords-to-compare");
		stand(pos, target, katana(), katana());
		context.runOnClient(client -> {
			client.options.mainHand().set(HumanoidArm.LEFT);
			client.options.broadcastOptions();
		});
		context.waitTicks(10);
		photographWithHud("katana-in-each-hand-left-handed");
		context.runOnClient(client -> {
			client.options.mainHand().set(HumanoidArm.RIGHT);
			client.options.broadcastOptions();
		});
		context.waitTicks(5);
	}

	private void photographFromOutside(String name) {
		zoom(45);

		for (CameraType camera : List.of(CameraType.THIRD_PERSON_FRONT, CameraType.THIRD_PERSON_BACK)) {
			context.runOnClient(client -> client.options.setCameraType(camera));
			context.waitTicks(10);
			photograph(name + "-" + camera.name().toLowerCase(Locale.ROOT).replace('_', '-'));
		}

		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		zoom(70);
	}

	/** Another player, because nobody can see themselves from the side. */
	private ServerPlayer samurai(ServerLevel level, Vec3 pos, float yaw) {
		return samurai(level, pos, yaw, UUID.nameUUIDFromBytes(new byte[] {7}), HumanoidArm.RIGHT);
	}

	private ServerPlayer samurai(ServerLevel level, Vec3 pos, float yaw, UUID id, HumanoidArm arm) {
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "Samurai"), false);
		ServerPlayer samurai = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, samurai, cookie);
		samurai.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		samurai.setGameMode(GameType.SURVIVAL);
		samurai.setMainArm(arm);
		samurai.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		samurai.setYHeadRot(yaw);
		samurai.setYBodyRot(yaw);
		samurai.setItemInHand(InteractionHand.MAIN_HAND, katana());
		samurai.setItemInHand(InteractionHand.OFF_HAND, katana());
		return samurai;
	}

	private void leave(ServerPlayer samurai) {
		server(level -> level.getServer().getPlayerList().remove(samurai));
		context.waitTicks(5);
	}

	/** Once around them. */
	private void watchHolding() {
		clear();
		ServerPlayer samurai = onServer(level -> samurai(level, at(0.5, 0.0, 0.5), 180.0F));
		server(level -> samurai.doTick());
		context.waitTicks(10);
		this.frames = 0;
		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(45);

		for (int angle = 0; angle < 360; angle += 15) {
			Vec3 camera = at(0.5, 1.5, 0.5).add(new Vec3(0.0, 0.0, -2.8).yRot((float) Math.toRadians(angle)));
			server(level -> {
				player().setGameMode(GameType.SPECTATOR);
				player().teleportTo(camera.x, camera.y - 1.62, camera.z);
			});
			context.waitTicks(3);
			lookAt(at(0.5, 1.0, 0.5));
			context.waitTicks(2);
			filmOne("katana-from-all-sides", this.frames++);
			context.waitTick();
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(70);
		leave(samurai);
	}

	// What they do

	/** Gets knocked back, but does nothing else. */
	private static Mob victim(ServerLevel level, EntityType<? extends Mob> type, Vec3 pos, float yaw) {
		Mob mob = spawn(level, type, pos, yaw);
		mob.removeFreeWill();
		mob.setPersistenceRequired();
		return mob;
	}

	/** A swing and two cuts at somebody with a helmet, and then the whole pattern at somebody who falls from it. */
	private void killHusk() {
		clear();
		Mob zombie = onServer(level -> {
			Mob mob = victim(level, EntityTypes.ZOMBIE, at(0.5, 0.0, 3.2), 180.0F);
			mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
			return mob;
		});
		stand(at(0.5, 0.0, 0.7), at(0.5, 1.3, 3.2), katana(), katana());
		check(context.computeOnClient(client -> Math.abs(client.player.getCurrentItemAttackStrengthDelay() - 10.0F) < 0.01F), "For the client the katanas are as slow as one");
		float[] lost = {0.0F, 0.0F};

		for (int i = 0; i < 2; i++) {
			context.getInput().pressKey(options -> options.keyAttack);
			context.waitTicks(11);
			lost[i] = onServer(level -> zombie.getMaxHealth() - zombie.getHealth());
		}

		// It has 2 points of armor, and 2 more from the helmet.
		System.out.println("PLAYTHROUGH measured: on a zombie with a helmet, the swing did " + lost[0] + " and the two cuts " + (lost[1] - lost[0]));
		check(lost[0] > 4.7F && lost[0] < 6.0F && Math.abs(lost[1] - 3.0F * lost[0]) < 0.1F, "The zombie lost " + lost[0] + " and then " + lost[1]);

		clear();
		server(level -> victim(level, EntityTypes.HUSK, at(0.5, 0.0, 3.2), 180.0F));
		stand(at(0.5, 0.0, 0.9), at(0.5, 1.3, 3.2), katana(), katana());
		this.frames = 0;
		String clip = "katana-one-husk";
		roll(clip, 5);

		for (int i = 0; i < 3; i++) {
			server(level -> level.getEntitiesOfClass(Mob.class, player().getBoundingBox().inflate(8.0)).forEach(mob -> mob.teleportTo(0.5, FLOOR, 3.2)));
			roll(clip, 6);
			context.getInput().pressKey(options -> options.keyAttack);
			roll(clip, 14);
		}

		roll(clip, 10);
		check(onServer(level -> level.getEntitiesOfClass(Mob.class, player().getBoundingBox().inflate(8.0)).stream().noneMatch(Entity::isAlive)), "The husk is still there after the whole pattern");
	}

	/** As fast as the indicator allows. No hit may get lost, also on the way from a real client to the server. */
	private void clickTenTimes() {
		clear();
		Mob husk = onServer(level -> {
			Mob mob = victim(level, EntityTypes.HUSK, at(0.5, 0.0, 3.2), 180.0F);
			mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
			mob.getAttribute(Attributes.ARMOR).setBaseValue(0.0);
			mob.setHealth(1000.0F);
			return mob;
		});
		stand(at(0.5, 0.0, 0.9), at(0.5, 1.3, 3.2), katana(), katana());
		this.frames = 0;

		for (int i = 0; i < 10; i++) {
			SwingAnimation expected = qualityoflife.katana.Step.values()[i % PATTERN].animation();
			context.getInput().pressKey(options -> options.keyAttack);
			roll("katana-ten-clicks", 4);
			LivingEntity.SwingDescription seen = context.computeOnClient(client -> client.player.getCurrentSwing());
			LivingEntity.SwingDescription done = onServer(level -> player().getCurrentSwing());
			check(seen != null && seen.animation().equals(expected) && done != null && done.animation().equals(expected), "Click " + i + " looks like " + seen + " and does " + done);
			roll("katana-ten-clicks", 5);
		}

		context.waitTicks(10);
		float lost = onServer(level -> husk.getMaxHealth() - husk.getHealth());
		System.out.println("PLAYTHROUGH measured: ten clicks of a real client did " + lost);
		check(lost == 114.0F, "Ten clicks did " + lost);
		check(onServer(level -> player().getMainHandItem().getDamageValue() == 13 && player().getOffhandItem().getDamageValue() == 6), "They did not wear out by 13 and 6");
	}

	/** How far the player flies from the hits of somebody else: first from an iron sword, and then from each click of two katanas. */
	private void getHit() {
		clear();
		stand(at(0.5, 0.0, 2.7), at(0.5, 1.6, 0.7), ItemStack.EMPTY, ItemStack.EMPTY);
		ServerPlayer samurai = onServer(level -> samurai(level, at(0.5, 0.0, 0.7), 0.0F));
		List<Double> ways = new ArrayList<>();

		for (int i = 0; i <= PATTERN; i++) {
			boolean isSword = i == 0;
			server(level -> {
				samurai.setItemInHand(InteractionHand.MAIN_HAND, isSword ? new ItemStack(Items.IRON_SWORD) : samurai.getMainHandItem().is(Items.IRON_SWORD) ? katana() : samurai.getMainHandItem());
				samurai.setItemInHand(InteractionHand.OFF_HAND, isSword ? ItemStack.EMPTY : samurai.getOffhandItem().isEmpty() ? katana() : samurai.getOffhandItem());
				player().setHealth(player().getMaxHealth());
				player().teleportTo(0.5, FLOOR, 2.7);
			});

			// Longer before the first click of the two katanas, and not so long that they start over.
			for (int tick = 0; tick < (i > 1 ? 12 : 30); tick++) {
				server(level -> samurai.doTick());
				context.waitTick();
			}

			server(level -> click(samurai, player()));

			for (int tick = 0; tick < 15; tick++) {
				server(level -> samurai.doTick());
				context.waitTick();
			}

			check(onServer(level -> player().getHealth() < player().getMaxHealth()), "Hit " + i + " did nothing");
			ways.add(context.computeOnClient(client -> client.player.position().distanceTo(at(0.5, 0.0, 2.7))));
		}

		System.out.println("PLAYTHROUGH measured: a player flies so many blocks from an iron sword, the swing, the two cuts and the three cuts: " + ways);
		check(ways.getFirst() > 1.5 && ways.stream().skip(1).allMatch(way -> way > 0.2 && way < 0.4 * ways.getFirst()), "The player flies so far: " + ways);
		leave(samurai);
		server(level -> player().setHealth(player().getMaxHealth()));
	}

	/** Somebody who takes a lot. */
	private static Mob strongHusk(ServerLevel level, Vec3 pos) {
		Mob husk = victim(level, EntityTypes.HUSK, pos, 180.0F);
		husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		husk.setHealth(1000.0F);
		return husk;
	}

	/** Three pictures of each tick. Returns when the last movement is over. */
	private void filmPattern(String clip, int clicks, Runnable everyTick) {
		this.frames = 0;

		for (int tick = 0; tick < 3 + clicks * CLICK_TICKS + 4; tick++) {
			everyTick.run();

			if (tick % CLICK_TICKS == 3 && tick < clicks * CLICK_TICKS) {
				context.getInput().holdKey(options -> options.keyAttack);
			} else {
				context.getInput().releaseKey(options -> options.keyAttack);
			}

			filmTick(clip, 3);
			context.waitTick();
		}
	}

	private void checkWear(ServerPlayer player, int patterns) {
		String wear = onServer(level -> player.getMainHandItem().getDamageValue() + " and " + player.getOffhandItem().getDamageValue());
		check(wear.equals(4 * patterns + " and " + 2 * patterns), "The film doesn't show a swing, two cuts and three cuts: the katanas wore out by " + wear);
	}

	/** Twice in a row, at somebody who survives it. */
	private void showPattern() {
		clear();
		server(level -> strongHusk(level, at(0.5, 0.0, 3.0)));
		stand(at(0.5, 0.0, 0.7), at(0.5, 1.3, 3.0), katana(), katana());
		filmPattern("katana-pattern", 2 * PATTERN, () -> {
		});
		checkWear(onServer(level -> player()), 2);
	}

	/** What a samurai does, whose pattern has to start over before that. */
	private void watchPattern(String clip, ServerPlayer samurai, Mob husk, int clicks) {
		for (int i = 0; i < 35; i++) {
			server(level -> samurai.doTick());
			context.waitTick();
		}

		this.frames = 0;

		for (int tick = 0; tick < 3 + clicks * CLICK_TICKS + 4; tick++) {
			if (tick % CLICK_TICKS == 3 && tick < clicks * CLICK_TICKS) {
				server(level -> click(samurai, husk));
			}

			server(level -> samurai.doTick());
			filmTick(clip, 3);
			context.waitTick();

			if (tick % CLICK_TICKS == 6 && tick < clicks * CLICK_TICKS) {
				SwingAnimation expected = qualityoflife.katana.Step.values()[tick / CLICK_TICKS % PATTERN].animation();
				LivingEntity.SwingDescription seen = context.computeOnClient(client -> ((LivingEntity) client.level.getEntity(samurai.getId())).getCurrentSwing());
				check(seen != null && seen.animation().equals(expected), "Click " + tick / CLICK_TICKS + " looks like " + seen + " for others");
			}
		}
	}

	private void watchPattern() {
		clear();
		zoom(45);
		watch(at(-2.9, 1.6, 1.0), at(0.5, 1.0, 1.9));
		ServerPlayer samurai = onServer(level -> samurai(level, at(0.5, 0.0, 0.7), 0.0F));
		Mob husk = onServer(level -> strongHusk(level, at(0.5, 0.0, 3.0)));
		context.getInput().pressKey(InputConstants.KEY_F1);
		watchPattern("katana-pattern-from-the-side", samurai, husk, 2 * PATTERN);
		watch(at(4.0, 1.9, 3.8), at(0.5, 1.0, 1.9));
		watchPattern("katana-pattern-from-the-front", samurai, husk, 2 * PATTERN);
		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(70);
		checkWear(samurai, 4);
		leave(samurai);
	}

	/** Side by side, and the one in the middle comes first. */
	private static List<Mob> threeHusks(ServerLevel level) {
		return List.of(strongHusk(level, at(0.5, 0.0, 2.8)), strongHusk(level, at(1.55, 0.0, 2.8)), strongHusk(level, at(-0.6, 0.0, 2.8)));
	}

	private void checkThree(List<Mob> husks) {
		List<Integer> hits = onServer(level -> husks.stream().map(husk -> Math.round((husk.getMaxHealth() - husk.getHealth()) / 5.4F)).toList());
		// Each click pushes them a little, and then the other one can be nearer.
		check(hits.equals(List.of(3, 2, 1)) || hits.equals(List.of(3, 1, 2)), "The film shows so many full hits for each husk: " + hits);
	}

	private void hitThree() {
		clear();
		List<Mob> husks = onServer(KatanaPlaythroughTest::threeHusks);
		stand(at(0.5, 0.0, 0.7), at(0.5, 1.3, 2.8), katana(), katana());
		filmPattern("katana-three-husks", PATTERN, () -> {
		});
		checkWear(onServer(level -> player()), 1);
		checkThree(husks);
	}

	private void watchThree() {
		clear();
		zoom(50);
		watch(at(-3.0, 2.3, 0.0), at(0.4, 0.9, 1.9));
		ServerPlayer samurai = onServer(level -> samurai(level, at(0.5, 0.0, 0.7), 0.0F));
		List<Mob> husks = onServer(KatanaPlaythroughTest::threeHusks);
		context.getInput().pressKey(InputConstants.KEY_F1);
		watchPattern("katana-three-husks-from-the-side", samurai, husks.getFirst(), PATTERN);
		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(70);
		checkWear(samurai, 1);
		checkThree(husks);
		leave(samurai);
	}

	/** Twice as fast as the katanas are. Only the first click is at full strength, and the weak ones don't throw a husk out of reach either. */
	private void clickFast() {
		clear();
		Mob husk = onServer(level -> strongHusk(level, at(0.5, 0.0, 3.0)));
		stand(at(0.5, 0.0, 0.7), at(0.5, 1.3, 3.0), katana(), katana());
		this.frames = 0;
		double furthest = 0.0;

		for (int tick = 0; tick < 64; tick++) {
			if (tick % 5 == 3) {
				context.getInput().holdKey(options -> options.keyAttack);
			} else {
				context.getInput().releaseKey(options -> options.keyAttack);
			}

			filmTick("katana-clicking-fast", 2);
			context.waitTick();
			furthest = Math.max(furthest, onServer(level -> (double) husk.distanceTo(player())));
			check(onServer(level -> player().isWithinEntityInteractionRange(husk, 0.0)), "The husk is out of reach: " + onServer(level -> husk.position()));
		}

		int hits = onServer(level -> player().getMainHandItem().getDamageValue());
		System.out.println("PLAYTHROUGH measured: with a click every 5 ticks a husk was hit " + hits + " times and was never further away than " + furthest + " blocks");
		check(hits >= 6, "It was only hit " + hits + " times");
		check(onServer(level -> player().getOffhandItem().getDamageValue()) == 0, "The weak clicks went on with the pattern");
	}

	/** The whole pattern at somebody whom nobody means to hit. They get the first cut of each click, and the others go into the air. */
	private void hitFriend() {
		clear();
		Mob villager = onServer(level -> {
			Mob mob = victim(level, EntityTypes.VILLAGER, at(0.5, 0.0, 3.0), 180.0F);
			mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
			mob.setHealth(1000.0F);
			return mob;
		});
		stand(at(0.5, 0.0, 0.7), at(0.5, 1.3, 3.0), katana(), katana());
		filmPattern("katana-villager", PATTERN, () -> {
		});
		float lost = onServer(level -> villager.getMaxHealth() - villager.getHealth());
		check(Math.abs(lost - 18.0F) < 0.1F, "The villager lost " + lost);
	}

	/** Around a husk, in all three views, and with the other hand as the main hand and a view that doesn't sway. */
	private void walk() {
		for (String clip : List.of("katana-walking", "katana-walking-left-handed", "katana-walking-from-behind", "katana-walking-from-ahead")) {
			clear();
			boolean isLeft = clip.endsWith("handed");
			context.runOnClient(client -> {
				client.options.mainHand().set(isLeft ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
				client.options.bobView().set(!isLeft);
				client.options.broadcastOptions();
				client.options.setCameraType(clip.endsWith("behind") ? CameraType.THIRD_PERSON_BACK : clip.endsWith("ahead") ? CameraType.THIRD_PERSON_FRONT : CameraType.FIRST_PERSON);
			});
			Mob husk = onServer(level -> strongHusk(level, at(0.5, 0.0, 3.0)));
			server(level -> husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0));

			// It would stand between the camera and the player.
			if (clip.endsWith("ahead")) {
				server(level -> husk.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 400, 0, false, false)));
			}

			stand(at(0.5, 0.0, 0.7), at(0.5, 1.3, 3.0), katana(), katana());
			context.getInput().holdKey(options -> options.keyLeft);
			filmPattern(clip, PATTERN, () -> {
				float[] angles = angles(context.computeOnClient(client -> client.player.getEyePosition()), at(0.5, 1.25, 3.0));
				context.getInput().lookAt(angles[0], angles[1]);
			});
			context.getInput().releaseKey(options -> options.keyLeft);
			checkWear(onServer(level -> player()), 1);
		}

		context.runOnClient(client -> {
			client.options.mainHand().set(HumanoidArm.RIGHT);
			client.options.bobView().set(true);
			client.options.broadcastOptions();
			client.options.setCameraType(CameraType.FIRST_PERSON);
		});
	}

	/** With thin arms: one who holds the main katana in the left hand, and one who sneaks. */
	private void watchOthers() {
		UUID thin = context.computeOnClient(client -> Stream.iterate(1L, i -> i + 1).map(i -> new UUID(0L, i)).filter(id -> DefaultPlayerSkin.get(id).model() == PlayerModelType.SLIM).findFirst().orElseThrow());

		for (HumanoidArm arm : HumanoidArm.values()) {
			boolean sneaks = arm == HumanoidArm.RIGHT;
			clear();
			zoom(45);
			watch(at(4.2, 1.8, 3.2), at(0.5, 1.0, 2.35));
			ServerPlayer samurai = onServer(level -> samurai(level, at(0.5, 0.0, 0.7), 0.0F, thin, arm));
			Mob husk = onServer(level -> strongHusk(level, at(0.5, 0.0, 3.0)));
			server(level -> samurai.setShiftKeyDown(sneaks));
			context.getInput().pressKey(InputConstants.KEY_F1);
			watchPattern(sneaks ? "katana-sneaking-with-thin-arms" : "katana-left-handed-with-thin-arms", samurai, husk, PATTERN);
			context.getInput().pressKey(InputConstants.KEY_F1);
			zoom(70);
			checkWear(samurai, 1);
			leave(samurai);
		}
	}

	private static void click(ServerPlayer samurai, LivingEntity target) {
		samurai.connection.handleAttack(new ServerboundAttackPacket(target.getId()));
		samurai.connection.handlePunch(new ServerboundPunchPacket());
	}

	private void filmTick(String clip, int pictures) {
		for (int i = 0; i < pictures; i++) {
			film(clip, (float) i / pictures);
		}
	}

	private void film(String clip, float partialTick) {
		int part = this.frames / MOST_PICTURES;

		if (part < PARTS.size()) {
			filmOne(clip + PARTS.get(part), this.frames++ % MOST_PICTURES, partialTick);
		}
	}

	private List<Mob> husks(ServerLevel level) {
		return level.getEntitiesOfClass(Mob.class, player().getBoundingBox().inflate(30.0), mob -> mob.isAlive() && mob.getType() == EntityTypes.HUSK);
	}

	/** Six of them, who come for somebody from one side and all at once. */
	private static void attack(ServerLevel level, ServerPlayer victim) {
		for (int i = 0; i < 6; i++) {
			Mob husk = spawn(level, EntityTypes.HUSK, at(-2.0 + i, 0.0, 0.8 + i % 2), 180.0F);
			husk.setBaby(false);
			husk.setTarget(victim);
		}
	}

	private boolean areNear(ServerLevel level, ServerPlayer victim) {
		return husks(level).stream().anyMatch(husk -> husk.distanceTo(victim) < 4.0F);
	}

	/** The next angle on the way from one to another, a third of the way but never too fast. */
	private static float turn(float from, float to) {
		return from + Mth.clamp(0.3F * Mth.wrapDegrees(to - from), -9.0F, 9.0F);
	}

	private static float[] angles(Vec3 from, Vec3 to) {
		Vec3 way = to.subtract(from);
		return new float[] {(float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()))};
	}

	/** Who was the nearest one stays the target while they are within reach. */
	private Mob target(ServerLevel level, ServerPlayer player, Mob last) {
		return last != null && last.isAlive() && player.isWithinEntityInteractionRange(last, 0.0) ? last : husks(level).stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
	}

	private static void armor(ServerPlayer player) {
		player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
		player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
		player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
		player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
	}

	/** With two pictures of each tick. The player turns to them as somebody with a mouse does. */
	private void fight() {
		clear();
		stand(at(0.5, 0.0, -4.0), at(0.5, 1.2, 5.0), katana(), katana());
		server(level -> {
			armor(player());
			attack(level, player());
		});
		waitUntil(level -> areNear(level, player()), 100, "The husks don't come");
		this.frames = 0;
		Mob[] target = {null};
		float[] angles = {0.0F, 2.7F};
		int clicks = 0;
		int ticks = 0;
		int after = 0;

		for (; ticks < 280 && after < 12; ticks++) {
			Vec3 aim = onServer(level -> {
				target[0] = target(level, player(), target[0]);
				return target[0] == null ? null : target[0].position().add(0.0, 1.25, 0.0);
			});

			if (aim == null) {
				after++;
			}

			// They don't turn while they click, or they would miss.
			boolean clicksNow = aim != null && context.computeOnClient(client -> client.player.getAttackStrengthScale(0.5F) >= 1.0F && client.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Mob mob && mob.isAlive());

			if (clicksNow) {
				context.getInput().holdKey(options -> options.keyAttack);
				clicks++;
			}

			for (int i = 0; i < 2; i++) {
				if (aim != null && !clicksNow) {
					float[] wanted = angles(context.computeOnClient(client -> client.player.getEyePosition()), aim);
					angles[0] = turn(angles[0], wanted[0]);
					angles[1] = turn(angles[1], wanted[1]);
					context.getInput().lookAt(angles[0], angles[1]);
				}

				film("katana-fight", i / 2.0F);
			}

			context.waitTick();
			context.getInput().releaseKey(options -> options.keyAttack);
		}

		int left = onServer(level -> husks(level).size());
		System.out.println("PLAYTHROUGH measured: " + clicks + " clicks and " + ticks + " ticks against six husks, " + left + " left, the player has " + onServer(level -> player().getHealth()) + " health");
		check(left == 0 && onServer(level -> player().isAlive()), left + " husks are left");
		// One after the other, each of them would take four hits.
		check(clicks < 20, "It took " + clicks + " clicks, and so the cuts did not hit several");
		server(level -> player().getInventory().clearContent());
	}

	/** The same by somebody else, also with two pictures of each tick. */
	private void watchFight() {
		clear();
		zoom(50);
		watch(at(-4.2, 1.9, -2.9), at(0.5, 0.9, -2.2));
		ServerPlayer samurai = onServer(level -> samurai(level, at(0.5, 0.0, -4.0), 0.0F));
		server(level -> {
			armor(samurai);
			// Or the husks push them out of the picture.
			samurai.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
			samurai.doTick();
		});
		context.waitTicks(10);
		server(level -> attack(level, samurai));
		waitUntil(level -> {
			samurai.doTick();
			return areNear(level, samurai);
		}, 100, "The husks don't come");
		this.frames = 0;
		context.getInput().pressKey(InputConstants.KEY_F1);
		Mob[] target = {null};
		int[] clicks = {0};
		int after = 0;

		for (int tick = 0; tick < 280 && after < 12; tick++) {
			server(level -> {
				target[0] = target(level, samurai, target[0]);

				if (target[0] != null) {
					float[] wanted = angles(samurai.getEyePosition(), target[0].position().add(0.0, 1.25, 0.0));
					samurai.setYRot(turn(turn(samurai.getYRot(), wanted[0]), wanted[0]));
					samurai.setXRot(turn(turn(samurai.getXRot(), wanted[1]), wanted[1]));
					samurai.setYHeadRot(samurai.getYRot());
					samurai.setYBodyRot(samurai.getYRot());

					if (samurai.getAttackStrengthScale(0.5F) >= 1.0F && samurai.isWithinEntityInteractionRange(target[0], 0.0) && Math.abs(Mth.wrapDegrees(wanted[0] - samurai.getYRot())) < 10.0F) {
						click(samurai, target[0]);
						clicks[0]++;
					}
				}

				samurai.doTick();
			});
			after += target[0] == null ? 1 : 0;
			filmTick("katana-fight-from-the-side", 2);
			context.waitTick();
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(70);
		int left = onServer(level -> husks(level).size());
		float health = onServer(level -> samurai.getHealth());
		System.out.println("PLAYTHROUGH measured: the samurai needed " + clicks[0] + " clicks and has " + health + " health");
		leave(samurai);
		check(left == 0 && health > 0.0F && clicks[0] < 20, left + " husks are left, and the samurai has " + health + " health after " + clicks[0] + " clicks");
	}
}
