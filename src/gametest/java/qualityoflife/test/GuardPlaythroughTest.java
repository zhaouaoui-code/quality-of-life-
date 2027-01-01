package qualityoflife.test;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.katana.Dash;
import qualityoflife.katana.DashWay;
import qualityoflife.katana.Guard;
import qualityoflife.katana.Katanas;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.LightningCharge;

/** Crosses two katanas with the key, and looks at that from everywhere. */
public class GuardPlaythroughTest extends Playthrough {
	private static final int FLOOR = -60;
	/** Until somebody can do it again, with some time for the messages. */
	private static final int RESTED = Guard.REST + 10;
	private static final Vec3 HERE = at(0.5, 0.0, 0.5);
	private static final Vec3 AHEAD = at(0.5, 1.5, 10.0);

	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("guard")) {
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
			command("advancement grant @a from minecraft:story/root");
			command("advancement grant @a from minecraft:adventure/root");
			context.waitTicks(20);
			step("the key", this::pressKey);
			step("the chat", this::openChat);
			step("which two", this::tryPairs);
			step("only one", this::tryOne);
			step("changing them", this::changeThem);
			step("a slow connection", this::playFarAway);
			step("what it says", this::read);
			step("own eyes", this::look);
			step("rowing", this::row);
			step("others", this::watchOthers);
			step("coming near", this::comeNear);
			step("attacked", this::stopAttack);
			step("attacked without it", this::sufferAttack);
			step("attacked from the side", this::watchAttack);
			step("the end", this::end);
		}

		finish();
	}

	private static Vec3 at(double x, double y, double z) {
		return new Vec3(x, FLOOR + y, z);
	}

	/** Grass at noon, with nothing on it. */
	private void clear() {
		context.setScreen(() -> null);
		context.runOnClient(client -> {
			SideCamera.remove(client);
			client.options.setCameraType(CameraType.FIRST_PERSON);

			// Something may have gone wrong in the middle of the step before.
			if (client.gui.hud.isHidden()) {
				client.gui.hud.toggle();
			}
		});
		zoom(70);
		command("time set noon");
		command("weather clear");
		command("fill -12 " + FLOOR + " -12 12 " + (FLOOR + 6) + " 12 air");
		command("fill -12 " + (FLOOR - 1) + " -12 12 " + (FLOOR - 1) + " 12 grass_block");
		server(level -> level.getEntitiesOfClass(Entity.class, new AABB(0.0, FLOOR, 0.0, 1.0, FLOOR + 1.0, 1.0).inflate(40.0), entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard));
	}

	private static void rest(ServerPlayer player) {
		player.removeAttached(Guard.RESTS);
		player.removeAttached(Dash.RESTS);

		for (ItemStack katana : List.of(katana(), dashKatana())) {
			player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(katana));
		}
	}

	/** In survival mode, fed and rested, with these in the hands. */
	private void stand(Vec3 pos, Vec3 target, ItemStack main, ItemStack off) {
		server(level -> {
			ServerPlayer player = player();
			player.removeAttached(Guard.CROSSED);
			player.setGameMode(GameType.SURVIVAL);
			player.teleportTo(pos.x, pos.y, pos.z);
			player.getInventory().clearContent();
			player.removeAllEffects();
			player.setArrowCount(0);
			player.setHealth(player.getMaxHealth());
			player.getFoodData().setFoodLevel(20);
			player.getInventory().setItem(0, main);
			player.getInventory().setItem(Inventory.SLOT_OFFHAND, off);
		});
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(5);
		server(level -> rest(player()));
		lookAt(target);
		context.waitTicks(15);
		clearToasts();
	}

	private void ready() {
		stand(HERE, AHEAD, katana(), katana());
	}

	private static ItemStack katana() {
		return new ItemStack(Katanas.KATANA);
	}

	private static ItemStack dashKatana() {
		return new ItemStack(Katanas.DASH_KATANA);
	}

	private boolean isOn() {
		return context.computeOnClient(client -> Guard.isOn(client.player));
	}

	private boolean isDashing() {
		return context.computeOnClient(client -> Dash.isOn(client.player));
	}

	private Vec3 place() {
		return context.computeOnClient(client -> client.player.position());
	}

	private boolean isOnServer() {
		return onServer(level -> player().hasAttached(Guard.CROSSED));
	}

	private boolean hasChat() {
		return context.computeOnClient(client -> client.gui.screen() instanceof ChatScreen);
	}

	private void tap() {
		context.getInput().pressKey(InputConstants.KEY_T);
	}

	private static void measured(String text, Object... values) {
		System.out.println("PLAYTHROUGH measured: " + String.format(java.util.Locale.ROOT, text, values));
	}

	// What the key does

	/** One tap. It begins at once, and while it lasts nobody sprints, attacks or uses anything. */
	private void pressKey() {
		clear();
		command("setblock 0 " + FLOOR + " 3 lever[face=floor]");
		ready();
		Mob cow = onServer(level -> {
			Mob mob = spawn(level, EntityTypes.COW, at(0.5, 0.0, 2.6), 180.0F);
			mob.removeFreeWill();
			return mob;
		});
		lookAt(at(0.5, 1.0, 2.6));
		context.waitTicks(3);
		tap();
		check(isOn() && !hasChat(), "Nothing happens on the client, or the chat opens");
		context.waitTicks(2);
		check(isOnServer(), "The server doesn't know after two ticks");
		int ticks = 2;
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		boolean sprinted = false;
		Vec3 before = onServer(level -> player().position());

		for (; isOn() && ticks < 100; ticks++) {
			if (ticks % 5 == 0) {
				context.getInput().pressKey(options -> options.keyAttack);
			} else {
				context.waitTick();
			}

			sprinted |= isOn() && context.computeOnClient(client -> client.player.isSprinting());
		}

		float lost = onServer(level -> cow.getMaxHealth() - cow.getHealth());
		double way = onServer(level -> player().position()).distanceTo(before);
		context.waitTicks(5);
		boolean sprints = context.computeOnClient(client -> client.player.isSprinting());
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keySprint);
		measured("one tap crosses them for %d ticks. Meanwhile %d clicks did %.1f damage, and they got %.1f blocks far", ticks, ticks / 5, lost, way);
		check(Math.abs(ticks - Guard.TICKS) <= 3, "It lasts for " + ticks + " ticks");
		check(lost == 0.0F && !sprinted && sprints, "They hit the cow for " + lost + ", sprinted " + sprinted + " and sprint again " + sprints);

		// A key that is held down does it once, and doesn't wait for the rest to end.
		ready();
		context.getInput().holdKey(InputConstants.KEY_T);
		context.waitTicks(Guard.TICKS + 20);
		check(!isOn() && !hasChat() && onServer(level -> player().hasAttached(Guard.RESTS)), "Holding the key does something else");
		context.getInput().releaseKey(InputConstants.KEY_T);
		context.waitTicks(3);
	}

	/** With two katanas the key never opens it, and with one it always does. */
	private void openChat() {
		clear();
		ready();
		tap();
		context.waitTicks(Guard.TICKS + 30);
		ActionBar.text = "";
		tap();
		context.waitTicks(3);
		int left = onServer(level -> player().getAttachedOrElse(Guard.RESTS, 0));
		check(!hasChat() && !isOn() && ActionBar.text.equals("Ready again in " + (left + 19) / 20 + " seconds"), "During the rest it says " + ActionBar.text + " with " + left + " ticks left");
		photographWithHud("guard-rests");
		context.waitTicks(RESTED - 30);
		tap();
		context.waitTicks(3);
		check(isOnServer(), "After the rest they can't do it again");

		// The other key for the chat still opens it, and a letter is a letter there.
		ready();
		context.getInput().pressKey(options -> options.keyCommand);
		context.waitTicks(3);
		check(hasChat(), "The other key doesn't open the chat");
		context.getInput().typeChars("t");
		tap();
		context.waitTicks(3);
		check(hasChat() && !isOn() && !isOnServer(), "A t in the chat crosses them");
		context.setScreen(() -> null);
		context.waitTicks(3);

		server(level -> player().getFoodData().setFoodLevel(0));
		context.waitTicks(3);
		ActionBar.text = "";
		tap();
		check(!isOn(), "The arms go up without any food");
		context.waitTicks(3);
		check(!hasChat() && ActionBar.text.equals("You are too hungry"), "Without food it says " + ActionBar.text);
	}

	/** Two of the same are crossed, to block or to dash, and what the player read before is gone. With one of each the arms stay down, the chat stays closed, and the player reads why. */
	private void tryPairs() {
		clear();

		for (boolean isMainDash : new boolean[] {false, true}) {
			for (boolean isOffDash : new boolean[] {false, true}) {
				String pair = (isMainDash ? "a Dash Katana" : "a Slash Katana") + " and " + (isOffDash ? "a Dash Katana" : "a Slash Katana");
				boolean isOneOfEach = isMainDash != isOffDash;
				stand(HERE, AHEAD, isMainDash ? dashKatana() : katana(), isOffDash ? dashKatana() : katana());
				ActionBar.text = "Something else";
				Vec3 before = place();
				boolean blocks = false;
				boolean dashes = false;
				context.getInput().holdKey(InputConstants.KEY_T);

				for (int tick = 0; tick < 15; tick++) {
					context.waitTick();
					blocks |= isOn() || isOnServer();
					dashes |= isDashing() || onServer(level -> Dash.isOn(player()));
					check(!hasChat(), "With " + pair + " the chat opens");

					if (tick == 5 && isOneOfEach) {
						photographWithHud(isMainDash ? "guard-dash-and-slash-katana" : "guard-slash-and-dash-katana");
					}
				}

				context.getInput().releaseKey(InputConstants.KEY_T);
				double way = place().distanceTo(before);
				measured("with %s they block: %b, dash: %b, get %.1f blocks far and read '%s'", pair, blocks, dashes, way, ActionBar.text);
				check(blocks == (!isMainDash && !isOffDash) && dashes == (isMainDash && isOffDash) && way > 6.0 == dashes, "With " + pair + " the wrong thing happens");
				check(ActionBar.text.equals(isOneOfEach ? "You need two of the same katana" : ""), "With " + pair + " they read " + ActionBar.text);
				check(!isOneOfEach || onServer(level -> !player().hasAttached(Guard.RESTS) && !player().hasAttached(Dash.RESTS) && player().getFoodData().getFoodLevel() == 20), "With " + pair + " they rest or lose something");
				context.waitTicks(3);
			}
		}
	}

	/** With only one katana the key does the same as without any: a charged hammer in the other hand slams the ground, and else the chat opens. */
	private void tryOne() {
		clear();
		ItemStack charged = new ItemStack(Lightning.THORS_HAMMER);
		charged.set(Lightning.CHARGE, new LightningCharge(10, 10));

		for (ItemStack katana : List.of(katana(), dashKatana())) {
			for (ItemStack other : List.of(ItemStack.EMPTY, new ItemStack(Lightning.THORS_HAMMER), charged)) {
				for (boolean isMain : new boolean[] {true, false}) {
					String hands = (isMain ? katana : other) + " and " + (isMain ? other : katana);
					stand(HERE, AHEAD, isMain ? katana.copy() : other.copy(), isMain ? other.copy() : katana.copy());
					ActionBar.text = "";
					tap();
					context.waitTicks(3);
					check(hasChat() == (other != charged) && !isOn() && !isOnServer() && !isDashing() && ActionBar.text.isEmpty(), "With " + hands + " the key does something else, and they read " + ActionBar.text);
					context.setScreen(() -> null);
					context.waitTicks(other == charged ? 25 : 3);
					int left = onServer(level -> (isMain ? player().getOffhandItem() : player().getMainHandItem()).getOrDefault(Lightning.CHARGE, new LightningCharge(1, 10)).left());
					check(other != charged || left == 9, "With " + hands + " the hammer has " + left + " slams left");
				}
			}
		}
	}

	private void filmOn(int ticks, int picturesPerTick) {
		for (int i = 0; i < ticks * picturesPerTick; i++) {
			filmOne("guard-two-of-the-same", this.frames++, (float) (i % picturesPerTick) / picturesPerTick);

			if (i % picturesPerTick == picturesPerTick - 1) {
				context.waitTick();
			}
		}
	}

	/** Holds a key for a tick, and films what comes then. */
	private void filmKey(int key, int ticks) {
		context.getInput().holdKey(key);
		filmOn(1, 1);
		context.getInput().releaseKey(key);
		filmOn(ticks - 1, 1);
	}

	/** First one of each, then two Slash Katanas, one of each in the middle of the block, and at last two Dash Katanas. */
	private void changeThem() {
		clear();
		server(level -> {
			standingHusk(level, at(0.1, 0.0, 4.6)).setNoAi(true);
			standingHusk(level, at(1.0, 0.0, 6.0)).setNoAi(true);
		});
		stand(HERE, AHEAD, dashKatana(), katana());
		server(level -> {
			player().getInventory().setItem(1, katana());
			player().getInventory().setItem(2, dashKatana());
		});
		lookAt(at(0.5, 1.2, 6.0));
		context.waitTicks(3);
		this.frames = 0;
		ActionBar.text = "";
		filmOn(8, 1);
		filmKey(InputConstants.KEY_T, 22);
		check(!isOn() && !isDashing() && ActionBar.text.equals("You need two of the same katana"), "With one of each they read " + ActionBar.text);

		filmKey(InputConstants.KEY_2, 8);
		filmKey(InputConstants.KEY_T, 20);
		check(isOn() && isOnServer() && ActionBar.text.isEmpty(), "Two Slash Katanas don't block, or they still read " + ActionBar.text);

		filmKey(InputConstants.KEY_1, 1);
		check(!isOn(), "With a Dash Katana in the middle of it the arms stay up");
		filmOn(7, 1);
		check(!isOnServer(), "With a Dash Katana in the middle of it the server goes on");
		filmKey(InputConstants.KEY_T, 18);
		check(!isOn() && !isDashing() && !hasChat() && ActionBar.text.equals("You need two of the same katana"), "After changing one of them they read " + ActionBar.text);

		// The Dash Katana goes into the other hand, and the next one into the main hand.
		filmKey(InputConstants.KEY_F, 6);
		filmKey(InputConstants.KEY_3, 8);
		Vec3 before = place();
		filmKey(InputConstants.KEY_T, 1);
		filmOn(DashWay.TICKS, 2);
		filmOn(14, 1);
		double way = place().distanceTo(before);
		int rest = onServer(level -> player().getAttachedOrElse(Guard.RESTS, 0));
		measured("after they changed one of them in the middle of a block, and then the other one, they dash %.1f blocks far with %d ticks of the other rest left", way, rest);
		check(way > 6.9 && rest > Guard.REST / 2 && ActionBar.text.isEmpty(), "They get " + way + " blocks far, still rest for " + rest + ", and read " + ActionBar.text);
	}

	private void passSlowly(int ticks) {
		for (int i = 0; i < ticks; i++) {
			context.runOnClient(client -> SlowConnection.tick());
			context.waitTick();
		}
	}

	/** The arms go up at once and stay up, and they come down again if the server knows that they can't. */
	private void playFarAway() {
		int delay = 4;
		clear();

		try {
			ready();
			Mob husk = onServer(level -> standingHusk(level, at(0.5, 0.0, 3.0)));
			SlowConnection.setDelay(delay);
			passSlowly(2 * delay + 5);
			tap();
			int client = 0;
			int server = 0;
			int late = 0;

			for (int tick = 0; tick < Guard.TICKS + 4 * delay; tick++) {
				boolean isOn = isOn();
				client += isOn ? 1 : 0;
				server += isOnServer() ? 1 : 0;
				late += !isOnServer() && server == 0 ? 1 : 0;
				check(isOn || client == 0 || client >= Guard.TICKS, "The arms come down after " + client + " ticks");
				passSlowly(1);
			}

			double way = onServer(level -> husk.getZ()) - at(0.5, 0.0, 3.0).z;
			server(level -> husk.discard());

			measured("with %d ms to the server they block after %d ticks and for %d, and one sees it for %d. Then a husk flies %.1f blocks back", delay * 50, late, server, client, way);
			check(Math.abs(server - Guard.TICKS) <= 1 && client >= server && client <= server + 2 * delay + 2, "The client and the server don't agree");
			check(way > 3.0 && way < 5.0, "A husk flies " + way + " blocks back");

			for (boolean isHungry : new boolean[] {true, false}) {
				SlowConnection.setDelay(0);
				ready();
				SlowConnection.setDelay(delay);
				passSlowly(2 * delay + 5);
				server(level -> {
					if (isHungry) {
						player().getFoodData().setFoodLevel(0);
					} else {
						player().getInventory().setItem(Inventory.SLOT_OFFHAND, dashKatana());
					}
				});
				tap();
				int up = 0;

				while (isOn() && up < 60) {
					passSlowly(1);
					up++;
				}

				measured("if only the server knows that they %s, the arms come down after %d ticks", isHungry ? "are too hungry" : "hold one of each", up);
				check(up > 0 && up <= 2 * delay + 3 && !isOnServer(), "The arms come down after " + up + " ticks");
			}

			// Their own client knows that it can't work, and the answer why comes later.
			passSlowly(2 * delay);
			ActionBar.text = "";
			tap();

			for (int tick = 0; tick < 2 * delay + 5; tick++) {
				check(!isOn() && !hasChat(), "With one of each the arms go up, or the chat opens");
				passSlowly(1);
			}

			check(ActionBar.text.equals("You need two of the same katana"), "From far away they read " + ActionBar.text);

			for (ItemStack now : List.of(dashKatana(), katana())) {
				ItemStack before = now.is(Katanas.KATANA) ? dashKatana() : katana();
				changeHandsAndPress(delay, now, before, before, InputConstants.KEY_2, InputConstants.KEY_F, InputConstants.KEY_3);
				changeHandsAndPress(delay, now, now, ItemStack.EMPTY, InputConstants.KEY_F, InputConstants.KEY_2);
			}

			pressAndChangeHands(delay);
			swapHammer(delay);
		} finally {
			SlowConnection.setDelay(0);
		}
	}

	private void pressSlowly(int key) {
		context.getInput().holdKey(key);
		passSlowly(1);
		context.getInput().releaseKey(key);
	}

	/** They take two of these with a few keys, and press T before their own client knows what is in the other hand. It works as soon as the server has answered. */
	private void changeHandsAndPress(int delay, ItemStack now, ItemStack main, ItemStack off, int... keys) {
		boolean isDash = now.is(Katanas.DASH_KATANA);
		SlowConnection.setDelay(0);
		stand(HERE, AHEAD, main.copy(), off.copy());
		server(level -> {
			player().getInventory().setItem(1, now.copy());
			player().getInventory().setItem(2, now.copy());
		});
		context.waitTicks(3);
		SlowConnection.setDelay(delay);
		passSlowly(2 * delay + 5);
		ActionBar.text = "";
		Vec3 place = place();

		for (int key : keys) {
			pressSlowly(key);
		}

		pressSlowly(InputConstants.KEY_T);
		check(context.computeOnClient(client -> !Dash.holdsIt(client.player) && !Guard.holdsIt(client.player)), "Their own client already knows what is in the other hand");
		int ticks = 0;

		for (; !(isDash ? isDashing() : isOn()) && ticks < 40; ticks++) {
			check(!hasChat() && !isDashing() && !isOn(), "Something else happens");
			passSlowly(1);
		}

		passSlowly(DashWay.TICKS + 2 * delay + 6);
		double way = place().distanceTo(place);
		boolean agrees = onServer(level -> player().position()).distanceTo(place()) < 0.01 && isOnServer() == !isDash && onServer(level -> player().hasAttached(Dash.RESTS)) == isDash;
		measured("with %d ms to the server, and the key right after a change from %s and %s to two %ss, it begins after %d ticks, and they get %.1f blocks far", delay * 50, main, off, now.getHoverName().getString(), ticks, way);
		check(ticks <= 2 * delay + 3 && way > 6.9 == isDash && agrees && ActionBar.text.isEmpty(), "After " + ticks + " ticks they get " + way + " blocks far, the server agrees: " + agrees + ", and they read " + ActionBar.text);
	}

	/** What counts is what they held when they pressed it. A Dash Katana that comes too late lets nobody dash who doesn't press it again. */
	private void pressAndChangeHands(int delay) {
		SlowConnection.setDelay(0);
		stand(HERE, AHEAD, katana(), dashKatana());
		server(level -> player().getInventory().setItem(1, dashKatana()));
		context.waitTicks(3);
		SlowConnection.setDelay(delay);
		passSlowly(2 * delay + 5);
		ActionBar.text = "";
		pressSlowly(InputConstants.KEY_T);
		pressSlowly(InputConstants.KEY_2);

		for (int tick = 0; tick < 3 * delay; tick++) {
			check(context.computeOnClient(client -> Dash.holdsIt(client.player)) && !isDashing(), "They dash without the key");
			passSlowly(1);
		}

		check(ActionBar.text.equals("You need two of the same katana"), "They read " + ActionBar.text);
		tap();
		check(isDashing(), "They don't dash with the key either");
		passSlowly(DashWay.TICKS + 2 * delay);
	}

	/** A katana goes into the other hand, and a hammer comes from there. The key is for that one. */
	private void swapHammer(int delay) {
		ItemStack charged = new ItemStack(Lightning.THORS_HAMMER);
		charged.set(Lightning.CHARGE, new LightningCharge(10, 10));
		SlowConnection.setDelay(0);
		stand(HERE, AHEAD, katana(), charged);
		SlowConnection.setDelay(delay);
		passSlowly(2 * delay + 5);
		pressSlowly(InputConstants.KEY_F);
		pressSlowly(InputConstants.KEY_T);
		passSlowly(2 * delay + 25);
		int left = onServer(level -> player().getMainHandItem().getOrDefault(Lightning.CHARGE, new LightningCharge(1, 10)).left());
		check(left == 9 && !hasChat() && !isOn() && !isOnServer(), "After a swap the hammer has " + left + " slams left");
	}

	/** The tooltip, also with another key, and the name of the key in the controls. */
	private void read() {
		clear();
		ready();
		photographTooltip("guard-tooltip", "T");
		context.setScreen(() -> new KeyBindsScreen(null, context.computeOnClient(client -> client.options)));
		context.waitTicks(3);
		context.getInput().setCursorPos(640.0, 360.0);
		context.getInput().scroll(-40.0);
		context.waitTicks(3);
		photographWithHud("guard-controls");
		context.setScreen(() -> null);

		try {
			setKey(InputConstants.KEY_H);
			photographTooltip("guard-tooltip-with-another-key", "H");
			context.getInput().pressKey(InputConstants.KEY_H);
			context.waitTicks(3);
			check(isOn() && isOnServer() && !hasChat(), "The other key doesn't cross them");
			ready();
			tap();
			context.waitTicks(3);
			check(hasChat() && !isOnServer(), "T doesn't open the chat again");
			context.setScreen(() -> null);
		} finally {
			setKey(InputConstants.KEY_T);
		}
	}

	private void setKey(int key) {
		context.runOnClient(client -> {
			KeyMapping.get("key.quality_of_life.ground_slam").setKey(InputConstants.Type.KEYBOARD.getOrCreate(key));
			KeyMapping.resetMapping();
		});
	}

	private void photographTooltip(String name, String key) {
		String text = context.computeOnClient(client -> Screen.getTooltipFromItem(client, client.player.getMainHandItem()).stream().map(Component::getString).collect(Collectors.joining("\n")));
		check(text.contains("\nTwo of them, " + key + ": cross and block for 2.5 seconds,\nthen throw enemies back"), "The tooltip says " + text);
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		double[] position = context.computeOnClient(client -> {
			AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) client.gui.screen();
			Slot slot = screen.getMenu().slots.get(36);
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - 176) / 2 + slot.x + 8) * scale, ((client.getWindow().getGuiScaledHeight() - 166) / 2 + slot.y + 8) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTicks(4);
		photographWithHud(name);
		context.setScreen(() -> null);
	}

	// How it looks

	private void zoom(int angle) {
		context.runOnClient(client -> client.options.fov().set(angle));
	}

	/** Until the arms are up. */
	private void cross() {
		tap();
		context.waitTicks(8);
		check(isOn(), "They are not crossed");
	}

	/** Somebody who stands in front of them hits the blades, no matter how far away they are. */
	private void hit() {
		server(level -> husks(level).getFirst().doHurtTarget(level, player()));
	}

	private void look() {
		clear();
		server(level -> spawn(level, EntityTypes.HUSK, at(0.5, 0.0, 4.5), 180.0F).setNoAi(true));
		ready();
		photographWithHud("guard-own-eyes-before");
		cross();
		photographWithHud("guard-own-eyes");

		for (int angle : new int[] {40, 100}) {
			zoom(angle);
			ready();
			cross();
			photographWithHud("guard-own-eyes-with-a-view-of-" + angle);
			hit();
			context.waitTicks(3);
			photographWithHud("guard-own-eyes-hit-with-a-view-of-" + angle);
		}

		zoom(70);
		// The sparks go along with whoever walks.
		stand(at(0.5, 0.0, -8.0), AHEAD, katana(), katana());
		cross();
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(6);
		hit();

		for (int i = 0; i < 20; i++) {
			filmOne("guard-own-eyes-walking", i, i % 2 / 2.0F);

			if (i % 2 == 1) {
				context.waitTick();
			}
		}

		context.getInput().releaseKey(options -> options.keyUp);
		ready();
		// After an attack the hand is still low, and comes up for this.
		context.getInput().pressKey(options -> options.keyAttack);
		context.waitTicks(2);
		tap();
		context.waitTicks(3);
		photographWithHud("guard-own-eyes-after-an-attack");
		context.runOnClient(client -> {
			client.options.mainHand().set(HumanoidArm.LEFT);
			client.options.broadcastOptions();
		});
		ready();
		cross();
		photographWithHud("guard-own-eyes-left-handed");
		context.runOnClient(client -> {
			client.options.mainHand().set(HumanoidArm.RIGHT);
			client.options.broadcastOptions();
		});
		ready();
		context.getInput().holdKey(options -> options.keyShift);
		lookAt(at(0.5, 0.5, 4.5));
		cross();
		photographWithHud("guard-own-eyes-sneaking");
		context.getInput().releaseKey(options -> options.keyShift);
		server(level -> spawn(level, EntityTypes.OAK_BOAT, HERE, 0.0F));
		ready();
		server(level -> player().startRiding(level.getEntities(EntityTypes.OAK_BOAT, boat -> true).getFirst(), true, true));
		context.waitTicks(5);
		cross();
		photographWithHud("guard-own-eyes-in-a-boat");
		server(level -> player().stopRiding());
		clear();
		ready();
		cross();

		for (CameraType camera : List.of(CameraType.THIRD_PERSON_FRONT, CameraType.THIRD_PERSON_BACK)) {
			context.runOnClient(client -> client.options.setCameraType(camera));
			context.waitTicks(2);
			photographWithHud("guard-own-" + (camera == CameraType.THIRD_PERSON_FRONT ? "front" : "back"));
		}

		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
	}

	/** Both hands are on the oars, and they still come up. */
	private void row() {
		clear();
		command("fill -6 " + (FLOOR - 1) + " -6 6 " + (FLOOR - 1) + " 12 water");
		server(level -> spawn(level, EntityTypes.OAK_BOAT, HERE, 0.0F));
		ready();
		server(level -> player().startRiding(level.getEntities(EntityTypes.OAK_BOAT, boat -> true).getFirst(), true, true));
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(8);
		photographWithHud("guard-rowing-before");
		check(context.computeOnClient(client -> client.player.isHandsBusy()), "They don't row");
		tap();
		check(isOn() && !hasChat(), "Nothing happens while they row, or the chat opens");
		context.waitTicks(6);
		check(isOnServer(), "The server doesn't let them while they row");
		photographWithHud("guard-rowing");
		server(level -> {
			player().setHealth(20.0F);
			Mob drowned = spawn(level, EntityTypes.DROWNED, player().position().add(0.0, 0.0, 1.5), 180.0F);
			drowned.doHurtTarget(level, player());
			drowned.discard();
			check(player().getHealth() == 20.0F && player().getAttachedOrThrow(Guard.CROSSED).hits() == 1, "It is not blocked");
		});
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		context.waitTicks(3);
		photographWithHud("guard-rowing-front");
		context.getInput().releaseKey(options -> options.keyUp);
		server(level -> player().stopRiding());
		clear();
	}

	/** Another player, because nobody can see themselves from the side. */
	private ServerPlayer samurai(Vec3 pos, float yaw, boolean slim) {
		UUID id = context.computeOnClient(client -> LongStream.range(1, 200).mapToObj(number -> new UUID(0x4000L, number))
				.filter(uuid -> (DefaultPlayerSkin.get(uuid).model() == PlayerModelType.SLIM) == slim).findFirst().orElseThrow());
		ServerPlayer samurai = onServer(level -> {
			CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "Samurai"), false);
			ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
			player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
			player.setGameMode(GameType.SURVIVAL);
			player.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
			player.setYHeadRot(yaw);
			player.setYBodyRot(yaw);
			player.setItemInHand(InteractionHand.MAIN_HAND, katana());
			player.setItemInHand(InteractionHand.OFF_HAND, katana());
			return player;
		});
		pass(samurai, 5);
		return samurai;
	}

	/** Nobody is at the other end of the connection to let the time of this player pass. */
	private void pass(ServerPlayer samurai, int ticks) {
		for (int i = 0; i < ticks; i++) {
			server(level -> samurai.doTick());
			context.waitTick();
		}
	}

	private void leave(ServerPlayer samurai) {
		server(level -> level.getServer().getPlayerList().remove(samurai));
		context.waitTicks(3);
	}

	private void watch(Vec3 camera, Vec3 target) {
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(camera.x, camera.y - 1.62, camera.z);
		});
		context.waitTicks(3);
		lookAt(target);
		context.waitTicks(2);
	}

	/** In everything that somebody can do meanwhile, and with both kinds of arms. */
	private void watchOthers() {
		record Posture(String name, boolean slim, double height, Consumer<ServerPlayer> take) {
		}

		List<Posture> postures = List.of(
				new Posture("standing", false, 1.1, samurai -> { }),
				new Posture("thin-arms", true, 1.1, samurai -> { }),
				new Posture("left-handed", false, 1.1, samurai -> samurai.setMainArm(HumanoidArm.LEFT)),
				new Posture("sneaking", false, 0.9, samurai -> samurai.setShiftKeyDown(true)),
				new Posture("looking-down", false, 1.1, samurai -> samurai.setXRot(40.0F)),
				new Posture("looking-up", false, 1.1, samurai -> samurai.setXRot(-40.0F)),
				new Posture("looking-aside", false, 1.1, samurai -> {
					samurai.setYHeadRot(50.0F);
					samurai.setYRot(50.0F);
				}),
				new Posture("on-a-horse", false, 1.0, samurai -> samurai.startRiding(ride(samurai, EntityTypes.HORSE), true, true)),
				new Posture("in-a-boat", false, 0.9, samurai -> {
					samurai.startRiding(ride(samurai, EntityTypes.OAK_BOAT), true, true);
					samurai.setYHeadRot(40.0F);
				}),
				new Posture("crawling", false, 0.4, samurai -> BlockPos.betweenClosed(-2, FLOOR + 1, -2, 2, FLOOR + 1, 2).forEach(pos -> samurai.level().setBlockAndUpdate(pos, Blocks.GLASS.defaultBlockState()))),
				new Posture("gliding", false, 0.2, samurai -> {
					samurai.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
					samurai.snapTo(0.5, FLOOR + 2.0, 0.5, 0.0F, 0.0F);
					samurai.setOnGround(false);
					// Or they would fly out of the picture.
					samurai.setNoGravity(true);
					samurai.startFallFlying();
				}));
		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(45);

		for (Posture posture : postures) {
			clear();
			ServerPlayer samurai = samurai(HERE, 0.0F, posture.slim);
			server(level -> posture.take.accept(samurai));
			pass(samurai, 15);
			server(level -> check(Guard.start(samurai), "They can't cross them " + posture.name));
			pass(samurai, 5);
			int view = 0;

			for (Vec3 camera : List.of(new Vec3(-1.7, 0.5, 2.3), new Vec3(2.9, 0.3, 0.3))) {
				Vec3 middle = onServer(level -> samurai.position()).add(0.0, posture.height, 0.0);
				watch(middle.add(camera), middle.add(0.0, 0.0, 0.2));
				pass(samurai, 2);
				photographWithHud("guard-others-" + posture.name + (view++ == 0 ? "-front" : "-side"));
			}

			check(onServer(level -> Guard.isOn(samurai)), posture.name + " ended it");
			server(level -> samurai.stopRiding());
			leave(samurai);
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(70);
	}

	private static Entity ride(ServerPlayer samurai, EntityType<?> type) {
		Entity entity = spawn(samurai.level(), type, samurai.position(), 0.0F);

		if (entity instanceof Mob mob) {
			mob.setNoAi(true);
		}

		return entity;
	}

	/** They were too far away to be seen when it began. */
	private void comeNear() {
		clear();
		ServerPlayer samurai = samurai(HERE, 0.0F, false);
		watch(at(300.0, 2.0, 0.0), at(310.0, 2.0, 0.0));
		pass(samurai, 20);
		check(context.computeOnClient(client -> client.level.players().size()) == 1, "They can still see each other");
		server(level -> check(Guard.start(samurai), "They can't cross them"));
		pass(samurai, 20);
		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(45);
		Vec3 camera = HERE.add(-1.7, 1.6, 2.3);
		server(level -> player().teleportTo(camera.x, camera.y - 1.62, camera.z));
		pass(samurai, 2);
		lookAt(HERE.add(0.0, 1.1, 0.2));

		for (int i = 0; i < 20 && context.computeOnClient(client -> client.level.players().size()) == 1; i++) {
			pass(samurai, 1);
		}

		pass(samurai, 1);
		photographWithHud("guard-seen-by-who-comes-near");
		boolean knows = context.computeOnClient(client -> client.level.players().stream().anyMatch(player -> player != client.player && Guard.isOn(player)));
		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(70);
		check(knows && onServer(level -> Guard.isOn(samurai)), "Whoever comes near doesn't know it");
		leave(samurai);
	}

	// Films

	/** Three husks from the front and a skeleton behind them, which shoots over from the side. */
	private static void attack(ServerLevel level, LivingEntity victim) {
		for (int i = 0; i < 3; i++) {
			Mob husk = spawn(level, EntityTypes.HUSK, at(-0.9 + 1.4 * i, 0.0, 4.5 + 0.4 * (i % 2)), 180.0F);
			husk.setBaby(false);
			// Or an arrow in the back could push one of them past the victim.
			husk.setPermanentlyInvulnerable(true);
			husk.setTarget(victim);
		}

		Mob skeleton = spawn(level, EntityTypes.SKELETON, at(-5.5, 0.0, 6.5), 180.0F);
		skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		// Or it would walk behind the husks and hit them instead.
		skeleton.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
		// Or it would burn.
		skeleton.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
		skeleton.setTarget(victim);
	}

	private static boolean areNear(ServerLevel level, LivingEntity victim) {
		return level.getEntitiesOfClass(Mob.class, victim.getBoundingBox().inflate(1.5, 0.0, 1.5)).size() >= 2;
	}

	/** It doesn't walk, but whatever pushes it moves it. */
	private static Mob standingHusk(ServerLevel level, Vec3 pos) {
		Mob husk = spawn(level, EntityTypes.HUSK, pos, 180.0F);
		husk.setBaby(false);
		husk.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
		husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
		return husk;
	}

	private static List<Mob> husks(ServerLevel level) {
		return level.getEntitiesOfClass(Mob.class, new AABB(0.0, FLOOR, 0.0, 1.0, FLOOR + 1.0, 1.0).inflate(20.0), mob -> mob.getType() == EntityTypes.HUSK);
	}

	/** How far beside where the player looks each of them stands, in degrees. */
	private static List<Long> angles(ServerLevel level, LivingEntity victim) {
		Vec3 ahead = Vec3.directionFromRotation(0.0F, victim.getYRot());
		return husks(level).stream().map(husk -> Math.round(Math.toDegrees(Math.acos(husk.position().subtract(victim.position()).horizontal().normalize().dot(ahead))))).toList();
	}

	/** Husks jostle each other, and now and then one of them ends up beside the player, where nobody is thrown back. Then it is filmed again. */
	private void stopAttack() {
		int tries = 1;

		while (!filmAttack()) {
			check(++tries <= 12, "One of the husks always gets past them");
		}
	}

	/**
	 * They cross them, three husks and a skeleton can't do anything, they fly back, and the player hits the first one who comes again.
	 *
	 * @return whether all of them were in front of the player when they let them down
	 */
	private boolean filmAttack() {
		clear();
		ready();
		lookAt(at(0.5, 1.3, 4.0));
		server(level -> attack(level, player()));
		waitUntil(level -> areNear(level, player()), 100, "The husks don't come");
		this.frames = 0;
		float[] health = {0.0F, 20.0F};
		double[] distances = {0.0, 0.0};
		int end = 0;
		int clicks = 0;
		int nextClick = 0;
		List<Long> angles = List.of();
		context.getInput().holdKey(InputConstants.KEY_T);

		for (int tick = 0; tick < 200 && (clicks < 2 || tick < nextClick); tick++) {
			int since = end == 0 ? 0 : tick - end;
			boolean isOn = onServer(level -> {
				ServerPlayer player = player();

				if (player.hasAttached(Guard.CROSSED)) {
					health[0] = health[0] == 0.0F ? player.getHealth() : health[0];
					health[1] = Math.min(health[1], player.getHealth());
				} else if (health[0] == 0.0F) {
					player.setHealth(20.0F);
				}

				return player.hasAttached(Guard.CROSSED);
			});
			double nearest = onServer(level -> husks(level).stream().mapToDouble(husk -> Math.sqrt(husk.getBoundingBox().distanceToSqr(player().getEyePosition()))).min().orElse(100.0));
			context.getInput().releaseKey(InputConstants.KEY_T);
			context.getInput().releaseKey(options -> options.keyAttack);

			if (!isOn && health[0] > 0.0F && end == 0) {
				end = tick;
				measured("when they let them down, the husks are %s degrees beside where they look", angles);

				if (angles.stream().anyMatch(angle -> angle > 85)) {
					return false;
				}

				server(level -> husks(level).forEach(husk -> husk.setPermanentlyInvulnerable(false)));
			} else if (isOn) {
				angles = onServer(level -> angles(level, player()));
			}

			if (since == 0) {
				distances[0] = nearest;
			} else {
				distances[1] = Math.max(distances[1], nearest);
			}

			if (since > 20 && nearest < 4.0) {
				Vec3 first = onServer(level -> husks(level).stream().min(Comparator.comparingDouble(husk -> husk.distanceToSqr(player()))).orElseThrow().position());
				lookAt(first.add(0.0, 1.2, 0.0));

				if (nearest < 2.7 && tick >= nextClick) {
					context.getInput().holdKey(options -> options.keyAttack);
					nextClick = tick + 12;
					clicks++;
				}
			}

			filmOne("guard-own-eyes-attacked", this.frames++);

			if (tick < 8 || since > 0 && since < 12) {
				filmOne("guard-own-eyes-attacked", this.frames++, 0.5F);
			}

			context.waitTick();
		}

		context.getInput().releaseKey(options -> options.keyAttack);
		int food = onServer(level -> player().getFoodData().getFoodLevel());
		float hurt = onServer(level -> husks(level).stream().map(husk -> husk.getMaxHealth() - husk.getHealth()).max(Float::compare).orElse(20.0F));
		measured("while three husks and a skeleton attack, they lose %.1f health, %d food, and the katanas %d. Then the nearest husk flies from %.1f to %.1f blocks away, and loses %.1f health when it comes back",
				health[0] - health[1], 20 - food, onServer(level -> player().getOffhandItem().getDamageValue()), distances[0], distances[1], hurt);
		check(health[0] > 0.0F && health[1] == health[0] && food <= 18, "They lost " + (health[0] - health[1]) + " health and " + (20 - food) + " food");
		check(distances[1] > 3.5 && hurt > 0.0F, "The husks only fly to " + distances[1] + " blocks away, and lose " + hurt + " health");
		return true;
	}

	/** To compare: the same without the key. */
	private void sufferAttack() {
		clear();
		ready();
		lookAt(at(0.5, 1.3, 4.0));
		server(level -> attack(level, player()));
		waitUntil(level -> areNear(level, player()), 100, "The husks don't come");
		server(level -> player().setHealth(20.0F));
		this.frames = 0;

		for (int tick = 0; tick < 52; tick++) {
			filmOne("guard-not-used", this.frames++);
			context.waitTick();
		}

		float lost = onServer(level -> player().getMaxHealth() - player().getHealth());
		measured("without it they lose %.1f health in the same time", lost);
		check(lost > 3.0F, "Nobody attacks them");
		server(level -> player().setHealth(20.0F));
	}

	/** Somebody else does it, seen from the side and from above. */
	private void watchAttack() {
		context.getInput().pressKey(InputConstants.KEY_F1);

		for (String clip : List.of("guard-attacked-from-the-side", "guard-attacked-from-above")) {
			clear();
			ServerPlayer samurai = samurai(HERE, 0.0F, false);
			// Or the first hits would push them out of the picture, before they cross them.
			server(level -> samurai.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0));
			boolean side = clip.endsWith("side");
			// From far away, or one of them would fly into the camera.
			zoom(30);
			watch(side ? HERE.add(9.0, 3.2, 2.0) : HERE.add(-5.5, 5.5, 6.5), HERE.add(0.0, 1.0, 2.2));
			server(level -> attack(level, samurai));
			waitUntil(level -> {
				samurai.doTick();
				return areNear(level, samurai);
			}, 100, "The husks don't come");
			server(level -> samurai.setHealth(20.0F));
			this.frames = 0;
			double farthest = 0.0;
			float[] lost = {0.0F};

			for (int tick = 0; tick < 84; tick++) {
				int now = tick;
				server(level -> {
					if (now == 3) {
						samurai.setHealth(20.0F);
						samurai.setArrowCount(0);
						check(Guard.start(samurai), "They can't cross them");
					}

					samurai.doTick();

					if (Guard.isOn(samurai)) {
						lost[0] = Math.max(lost[0], 20.0F - samurai.getHealth());
					}
				});
				filmOne(clip, this.frames++);

				if (tick > 50 && tick < 66) {
					filmOne(clip, this.frames++, 0.5F);
				}

				context.waitTick();

				if (tick > Guard.TICKS) {
					farthest = Math.max(farthest, onServer(level -> husks(level).stream().mapToDouble(husk -> husk.distanceTo(samurai)).min().orElse(0.0)));
				}
			}

			measured("%s: they lose %.1f health, and afterwards the nearest husk is %.1f blocks away", clip, lost[0], farthest);
			check(lost[0] == 0.0F, "In " + clip + " they lose " + lost[0] + " health while they block");
			check(farthest > 4.0, "After " + clip + " a husk only gets " + farthest + " blocks away");
			leave(samurai);
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(70);
	}

	/** Slowly, with four pictures of each tick: the arms go up, then they shove whoever would be there, and go back, by own eyes and from outside. */
	private void end() {
		for (boolean own : new boolean[] {true, false}) {
			clear();
			ready();

			if (!own) {
				context.runOnClient(client -> SideCamera.put(client, HERE.add(-1.9, 1.6, 2.4), HERE.add(0.0, 1.1, 0.2)));
			}

			context.waitTicks(3);
			this.frames = 0;
			tap();

			for (int tick = 0; tick < Guard.TICKS + 12; tick++) {
				for (int i = 0; i < 4; i++) {
					if (tick < 6 || tick > Guard.TICKS - 6) {
						filmOne(own ? "guard-begins-and-ends" : "guard-begins-and-ends-from-outside", this.frames++, i / 4.0F);
					}
				}

				context.waitTick();
			}

			context.runOnClient(SideCamera::remove);
		}
	}
}
