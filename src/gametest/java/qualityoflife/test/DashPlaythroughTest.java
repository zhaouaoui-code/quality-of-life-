package qualityoflife.test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.elemental.Elementals;
import qualityoflife.katana.Bleeding;
import qualityoflife.katana.Dash;
import qualityoflife.katana.DashWay;
import qualityoflife.katana.Guard;
import qualityoflife.katana.Katanas;
import qualityoflife.lightning.Lightning;
import qualityoflife.lightning.LightningCharge;

/** Dashes with the key through enemies, into walls and over gaps, and looks at that from everywhere. */
public class DashPlaythroughTest extends Playthrough {
	private static final int FLOOR = -60;
	private static final Vec3 HERE = at(0.5, 0.0, -1.0);
	private static final Vec3 AHEAD = at(0.5, 1.62, 30.0);
	/** How many fights there are with each pair of katanas. */
	private static final int ROUNDS = 3;
	/** In ticks, from the tap. */
	private static final int UNTIL_THEY_STAND = DashWay.TICKS + 10;

	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("dash")) {
			return;
		}

		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			context.runOnClient(client -> {
				client.options.chatVisibility().set(ChatVisiblity.HIDDEN);
				client.options.attackIndicator().set(AttackIndicatorStatus.CROSSHAIR);
				ClientTickEvents.END_CLIENT_TICK.register(ticked -> SlowConnection.tick());
			});
			command("gamerule advance_time false");
			command("gamerule spawn_mobs false");
			command("advancement grant @a from minecraft:story/root");
			command("advancement grant @a from minecraft:adventure/root");
			context.waitTicks(20);
			step("the key", this::pressKey);
			step("the chat", this::openChat);
			step("the way", this::findWay);
			step("out of a jump", this::jumpAtFences);
			step("the border", this::meetBorder);
			step("how far", this::measureJumps);
			step("a slow connection", this::playFarAway);
			step("too early", this::tapTooEarly);
			step("taken away", this::takeAway);
			step("another dimension", this::travel);
			step("own eyes", this::look);
			step("from the side", () -> watch("dash-from-the-side", 48, at(-5.6, 1.3, 2.9), at(0.5, 1.0, 2.9)));
			step("from the front", () -> watch("dash-from-the-front", 42, at(4.8, 1.9, 8.9), at(0.4, 0.8, 3.1)));
			step("enchantments", this::rushWithEnchantments);
			step("attacked", this::rushThroughAttack);
			step("the gap", this::jumpOverGap);
			step("other players", this::meetPlayers);
			step("others", this::watchOthers);
			step("a click right after it", this::clickAfterwards);
			step("the items", this::showItems);
			step("fights", this::fight);
		}

		finish();
	}

	private static Vec3 at(double x, double y, double z) {
		return new Vec3(x, FLOOR + y, z);
	}

	private static ItemStack dashKatana() {
		return new ItemStack(Katanas.DASH_KATANA);
	}

	private static ItemStack slashKatana() {
		return new ItemStack(Katanas.KATANA);
	}

	private static void measured(String text, Object... values) {
		System.out.println("PLAYTHROUGH measured: " + String.format(Locale.ROOT, text, values));
	}

	/** Grass at noon, with nothing on it. */
	private void clear() {
		context.setScreen(() -> null);
		context.runOnClient(client -> {
			SideCamera.remove(client);

			// Something may have gone wrong in the middle of the step before.
			if (client.gui.hud.isHidden()) {
				client.gui.hud.toggle();
			}

			client.gui.hud.setOverlayMessage(Component.empty(), false);
		});
		zoom(70);
		command("time set noon");
		command("weather clear");
		server(level -> {
			level.getEntitiesOfClass(Entity.class, new AABB(0.0, FLOOR, 0.0, 1.0, FLOOR + 1.0, 1.0).inflate(60.0), entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard);
			box(level, -12, 0, -14, 12, 9, 26, Blocks.AIR.defaultBlockState());
			box(level, -12, -1, -14, 12, -1, 26, Blocks.GRASS_BLOCK.defaultBlockState());
			box(level, -12, -2, -14, 12, -2, 26, Blocks.DIRT.defaultBlockState());
		});
	}

	/** Without waking up what is beside them, so that water stays where it is. */
	private static void box(ServerLevel level, int fromX, int fromY, int fromZ, int toX, int toY, int toZ, BlockState state) {
		BlockPos.betweenClosed(fromX, FLOOR + fromY, fromZ, toX, FLOOR + toY, toZ).forEach(pos -> level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
	}

	private static void rest(ServerPlayer player) {
		player.removeAttached(Dash.RESTS);
		player.removeAttached(Guard.RESTS);

		for (ItemStack katana : List.of(dashKatana(), slashKatana())) {
			player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(katana));
		}
	}

	/** In survival mode, fed and rested, with these in the hands. */
	private void stand(Vec3 pos, Vec3 target, ItemStack main, ItemStack off) {
		server(level -> {
			ServerPlayer player = player();
			player.stopRiding();
			player.setGameMode(GameType.SURVIVAL);
			player.teleportTo(pos.x, pos.y, pos.z);
			player.setDeltaMovement(Vec3.ZERO);
			player.getInventory().clearContent();
			player.removeAllEffects();
			player.clearFire();
			player.setArrowCount(0);
			player.setHealth(player.getMaxHealth());
			player.getFoodData().setFoodLevel(20);
			player.getInventory().setItem(0, main);
			player.getInventory().setItem(Inventory.SLOT_OFFHAND, off);
		});
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(4);
		server(level -> rest(player()));
		lookAt(target);
		context.waitTicks(12);
		clearToasts();
	}

	private void ready() {
		stand(HERE, AHEAD, dashKatana(), dashKatana());
	}

	private boolean isOn() {
		return context.computeOnClient(client -> Dash.isOn(client.player));
	}

	private Vec3 place() {
		return context.computeOnClient(client -> client.player.position());
	}

	private boolean hasChat() {
		return context.computeOnClient(client -> client.gui.screen() instanceof ChatScreen);
	}

	private void tap() {
		context.getInput().pressKey(InputConstants.KEY_T);
	}

	/** A camera that stands still doesn't shake, and its view doesn't get wider. */
	private void zoom(int angle) {
		context.runOnClient(client -> {
			client.options.fov().set(angle);
			client.options.fovEffectScale().set(angle == 70 ? 1.0 : 0.0);
			client.options.damageTiltStrength().set(angle == 70 ? 1.0 : 0.0);
		});
	}

	/** It doesn't walk, but whatever pushes it moves it. */
	private static Mob standingHusk(ServerLevel level, double x, double z) {
		Mob husk = spawn(level, EntityTypes.HUSK, at(x, 0.0, z), 180.0F);
		husk.setBaby(false);
		husk.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
		husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
		// Their skin is a little hard.
		husk.getAttribute(Attributes.ARMOR).setBaseValue(0.0);
		return husk;
	}

	/** In the way of somebody who dashes from the usual place, who ends up behind the last of them. */
	private static List<Mob> row(ServerLevel level) {
		List<Mob> row = new ArrayList<>();

		for (double z : new double[] {0.9, 2.2, 3.5, 4.8}) {
			Mob husk = standingHusk(level, 0.5, z);
			husk.setNoAi(true);
			row.add(husk);
		}

		return row;
	}

	private static List<Mob> husks(ServerLevel level) {
		return level.getEntitiesOfClass(Mob.class, new AABB(0.0, FLOOR, 0.0, 1.0, FLOOR + 1.0, 1.0).inflate(25.0), mob -> mob.getType() == EntityTypes.HUSK && mob.isAlive());
	}

	// What the key does

	/** One tap, with every pair of katanas. */
	private void pressKey() {
		clear();

		for (int pair = 0; pair < 4; pair++) {
			boolean dashes = pair == 0;
			boolean blocks = pair == 3;
			stand(HERE, AHEAD, pair < 2 ? dashKatana() : slashKatana(), pair % 2 == 0 ? dashKatana() : slashKatana());
			Vec3 before = place();
			int corrections = SlowConnection.CORRECTIONS.get();
			tap();
			check(isOn() == dashes && context.computeOnClient(client -> Guard.isOn(client.player)) == blocks && !hasChat(), "With pair " + pair + " the wrong thing happens");
			int ticks = 1;

			while (isOn() && ticks < 50) {
				context.waitTick();
				ticks++;
			}

			double way = place().subtract(before).horizontalDistance();
			double after = way;
			context.waitTicks(10);
			after = place().subtract(before).horizontalDistance();
			double onServer = onServer(level -> player().position()).subtract(before).horizontalDistance();

			if (dashes) {
				measured("with pair %d one tap carries them %.2f blocks far in %d ticks, and then they slide to %.2f. The server corrected them %d times", pair, way, ticks, after, SlowConnection.CORRECTIONS.get() - corrections);
				check(Math.abs(way - DashWay.LENGTH) < 0.05 && ticks <= DashWay.TICKS + 1 && Math.abs(after - onServer) < 0.01 && after - way < 0.4, "They get " + way + " blocks far in " + ticks + " ticks, and end at " + after + ", for the server at " + onServer);
				check(onServer(level -> player().getFoodData().getFoodLevel()) == 19 && onServer(level -> player().getOffhandItem().getDamageValue()) == 2, "It costs something else");
			} else {
				check(after < 0.1, "They move with pair " + pair);
				context.waitTicks(blocks ? Guard.TICKS : 0);
			}

			check(SlowConnection.CORRECTIONS.get() == corrections, "The server corrected them");
		}

		// A key that is held down does it once.
		ready();
		Vec3 before = place();
		context.getInput().holdKey(InputConstants.KEY_T);
		context.waitTicks(40);
		context.getInput().releaseKey(InputConstants.KEY_T);
		check(!hasChat() && place().distanceTo(before) < 7.5, "Holding the key does something else");

		// Whoever holds all the keys goes where they looked first.
		ready();
		context.getInput().holdKey(options -> options.keyLeft);
		context.getInput().holdKey(options -> options.keyJump);
		before = place();
		tap();
		context.waitTicks(3);
		context.getInput().lookAt(90.0F, 30.0F);
		context.waitTicks(DashWay.TICKS - 2);
		context.getInput().releaseKey(options -> options.keyLeft);
		context.getInput().releaseKey(options -> options.keyJump);
		Vec3 way = place().subtract(before);
		measured("with other keys down and a look aside they get %.1f ahead, %.1f to the side and %.1f up", way.z, way.x, way.y);
		check(way.z > 6.5 && Math.abs(way.x) < 1.6, "They go " + way);
		context.waitTicks(10);
	}

	/** With two katanas the key never opens it, and with one it always does. */
	private void openChat() {
		clear();
		ready();
		tap();
		context.waitTicks(DashWay.TICKS + 30);
		ActionBar.text = "";
		tap();
		context.waitTicks(3);
		int left = onServer(level -> player().getAttachedOrElse(Dash.RESTS, 0));
		check(!hasChat() && !isOn() && ActionBar.text.equals("Ready again in " + (left + 19) / 20 + " seconds"), "During the rest it says " + ActionBar.text + " with " + left + " ticks left");
		photographWithHud("dash-rests");
		// The other one has a rest of its own.
		server(level -> {
			player().getInventory().setItem(1, slashKatana());
			player().getInventory().setItem(Inventory.SLOT_OFFHAND, slashKatana());
		});
		context.getInput().pressKey(options -> options.keyHotbarSlots[1]);
		context.waitTicks(3);
		tap();
		context.waitTicks(4);
		check(onServer(level -> Guard.isOn(player())) && ActionBar.text.isEmpty(), "They can't block while the dash rests, or they still read " + ActionBar.text);
		photographWithHud("dash-rests-and-block");
		context.waitTicks(Guard.TICKS);
		server(level -> player().getInventory().setItem(Inventory.SLOT_OFFHAND, dashKatana()));
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(Dash.REST - 80);
		Vec3 before = place();
		tap();
		context.waitTicks(DashWay.TICKS);
		check(place().distanceTo(before) > 6.0, "After the rest they can't do it again");

		ready();
		context.getInput().pressKey(options -> options.keyCommand);
		context.waitTicks(3);
		context.getInput().typeChars("t");
		tap();
		context.waitTicks(3);
		check(hasChat() && !isOn(), "A t in the chat dashes");
		context.setScreen(() -> null);
		context.waitTicks(3);

		server(level -> player().getFoodData().setFoodLevel(0));
		context.waitTicks(3);
		ActionBar.text = "";
		before = place();
		tap();
		context.waitTicks(5);
		check(!hasChat() && !isOn() && place().distanceTo(before) < 0.01 && ActionBar.text.equals("You are too hungry"), "Without food it says " + ActionBar.text);

		for (int hand = 0; hand < 2; hand++) {
			stand(HERE, AHEAD, hand == 0 ? dashKatana() : ItemStack.EMPTY, hand == 0 ? ItemStack.EMPTY : dashKatana());
			tap();
			context.waitTicks(3);
			check(hasChat() && !isOn(), "With one katana the key doesn't open the chat");
			context.setScreen(() -> null);
			context.waitTicks(3);
		}

		// With a hammer in the other hand it does the same as without a katana.
		for (boolean isCharged : new boolean[] {false, true}) {
			ItemStack hammer = new ItemStack(Lightning.THORS_HAMMER);

			if (isCharged) {
				hammer.set(Lightning.CHARGE, new LightningCharge(10, 10));
			}

			stand(HERE, AHEAD, hammer, dashKatana());
			before = place();
			tap();
			context.waitTicks(5);
			check(hasChat() != isCharged && !isOn() && place().subtract(before).horizontalDistance() < 0.1, "With a hammer with a charge of " + hammer.get(Lightning.CHARGE) + " the key does something else");
			context.setScreen(() -> null);
			context.waitTicks(20);
		}

		setKey(InputConstants.KEY_G);

		try {
			ready();
			before = place();
			context.getInput().pressKey(InputConstants.KEY_G);
			context.waitTicks(DashWay.TICKS);
			check(place().distanceTo(before) > 6.0, "With another key they don't dash");
			photographItem(36, "dash-tooltip-with-another-key");
			tap();
			context.waitTicks(3);
			check(hasChat(), "With another key T doesn't open the chat");
			context.setScreen(() -> null);
		} finally {
			setKey(InputConstants.KEY_T);
		}
	}

	private void setKey(int key) {
		context.runOnClient(client -> {
			Arrays.stream(client.options.keyMappings).filter(mapping -> mapping.getName().equals("key.quality_of_life.ground_slam")).findFirst().orElseThrow()
					.setKey(InputConstants.Type.KEYBOARD.getOrCreate(key));
			KeyMapping.resetMapping();
		});
	}

	// The way

	/** Something on the way, and how far one gets and how much higher or lower the end is. */
	private record Obstacle(String name, double least, double most, double height, Consumer<ServerLevel> builder) {
		private Obstacle(String name, double height, Consumer<ServerLevel> builder) {
			this(name, 6.95, 7.45, height, builder);
		}
	}

	private static BlockState stairs(Direction direction) {
		return Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, direction);
	}

	private static void door(ServerLevel level, boolean isOpen) {
		box(level, -12, 0, 3, 12, 3, 3, Blocks.STONE_BRICKS.defaultBlockState());

		for (DoubleBlockHalf half : DoubleBlockHalf.values()) {
			int y = half == DoubleBlockHalf.LOWER ? 0 : 1;
			box(level, 0, y, 3, 0, y, 3, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, half).setValue(DoorBlock.OPEN, isOpen));
		}
	}

	/** In the real game, where the server checks every step. It never puts anybody back. */
	private void findWay() {
		BlockState stone = Blocks.STONE_BRICKS.defaultBlockState();
		BlockState air = Blocks.AIR.defaultBlockState();
		// The wall begins at 3, they start at -1, and half of a player is in front of it.
		double stopped = 3.0 - 0.3 + 1.0;
		List<Obstacle> obstacles = List.of(
				new Obstacle("nothing", 0.0, level -> { }),
				new Obstacle("a wall", stopped - 0.01, stopped + 0.01, 0.0, level -> box(level, -12, 0, 3, 12, 2, 3, stone)),
				new Obstacle("a gap of one block", stopped - 0.01, stopped + 0.01, 0.0, level -> {
					box(level, -12, 0, 3, 12, 2, 3, stone);
					box(level, 0, 0, 3, 0, 0, 3, air);
				}),
				new Obstacle("a closed door", 3.0, 4.2, 0.0, level -> door(level, false)),
				new Obstacle("an open door", 0.0, level -> door(level, true)),
				new Obstacle("a fence", stopped + 0.3, stopped + 0.4, 0.0, level -> box(level, -12, 0, 3, 12, 0, 3, Blocks.OAK_FENCE.defaultBlockState().setValue(FenceBlock.EAST, true).setValue(FenceBlock.WEST, true))),
				new Obstacle("a pane", stopped + 0.4, stopped + 0.5, 0.0, level -> box(level, -12, 0, 3, 12, 1, 3, Blocks.GLASS_PANE.defaultBlockState().setValue(IronBarsBlock.EAST, true).setValue(IronBarsBlock.WEST, true))),
				new Obstacle("one block", 0.0, level -> box(level, -12, 0, 3, 12, 0, 3, stone)),
				new Obstacle("steps of one block", 3.0, level -> {
					for (int i = 0; i < 3; i++) {
						box(level, -12, i, 1 + 2 * i, 12, i, 26, stone);
					}
				}),
				new Obstacle("stairs up", 6.0, level -> {
					for (int i = 0; i < 6; i++) {
						box(level, -12, i, i, 12, i, 26, stone);
						box(level, -12, i, i, 12, i, i, stairs(Direction.SOUTH));
					}
				}),
				new Obstacle("stairs down", -4.0, level -> {
					box(level, -12, 0, -14, 12, 3, 0, stone);

					for (int i = 0; i < 4; i++) {
						box(level, -12, 0, 1 + i, 12, 3 - i, 1 + i, stone);
						box(level, -12, 3 - i, 1 + i, 12, 3 - i, 1 + i, stairs(Direction.NORTH));
					}
				}),
				new Obstacle("slabs", 0.5, level -> box(level, -12, 0, 3, 12, 0, 26, Blocks.STONE_SLAB.defaultBlockState())),
				new Obstacle("a hole of one block", 0.0, level -> box(level, -12, -1, 3, 12, -1, 3, air)),
				new Obstacle("holes of one block", 0.0, level -> {
					for (int i = 0; i < 3; i++) {
						box(level, -12, -1, 2 * i, 12, -1, 2 * i, air);
					}
				}),
				new Obstacle("ice", 6.95, 12.0, 0.0, level -> box(level, -12, -1, -2, 12, -1, 26, Blocks.BLUE_ICE.defaultBlockState())),
				new Obstacle("slime", 0.0, level -> box(level, -12, -1, -2, 12, -1, 26, Blocks.SLIME_BLOCK.defaultBlockState())),
				new Obstacle("honey", -0.0625, level -> box(level, -12, -1, 1, 12, -1, 26, Blocks.HONEY_BLOCK.defaultBlockState())),
				new Obstacle("soul sand", -0.125, level -> box(level, -12, -1, 1, 12, -1, 26, Blocks.SOUL_SAND.defaultBlockState())),
				new Obstacle("berry bushes", 0.0, level -> box(level, -12, 0, 1, 12, 0, 4, Blocks.SWEET_BERRY_BUSH.defaultBlockState())),
				new Obstacle("powder snow", 0.0, level -> box(level, -12, 0, 1, 12, 1, 4, Blocks.POWDER_SNOW.defaultBlockState())),
				new Obstacle("fire", 0.0, level -> box(level, -12, 0, 1, 12, 0, 3, Blocks.FIRE.defaultBlockState())),
				new Obstacle("a cobweb", stopped, stopped + 0.6, 0.0, level -> box(level, -12, 0, 3, 12, 2, 3, Blocks.COBWEB.defaultBlockState())),
				new Obstacle("pressure plates", 0.0, level -> box(level, 0, 0, 2, 0, 0, 4, Blocks.STONE_PRESSURE_PLATE.defaultBlockState())),
				new Obstacle("a portal", 0.0, level -> {
					box(level, -2, 0, 3, 2, 4, 3, Blocks.OBSIDIAN.defaultBlockState());
					box(level, -1, 0, 3, 1, 3, 3, Blocks.NETHER_PORTAL.defaultBlockState());
				}),
				new Obstacle("a cow and a golem", 0.0, level -> {
					spawn(level, EntityTypes.COW, at(0.5, 0.0, 2.0), 0.0F).setNoAi(true);
					spawn(level, EntityTypes.IRON_GOLEM, at(0.5, 0.0, 4.0), 0.0F).setNoAi(true);
				}));
		Map<String, String> ends = new TreeMap<>();
		List<String> wrong = new ArrayList<>();

		for (Obstacle obstacle : obstacles) {
			clear();
			server(obstacle.builder::accept);
			double height = obstacle.name.equals("stairs down") ? 4.0 : 0.0;
			stand(HERE.add(0.0, height, 0.0), AHEAD.add(0.0, height, 0.0), dashKatana(), dashKatana());
			int corrections = SlowConnection.CORRECTIONS.get();
			Vec3 before = place();
			tap();
			boolean powered = false;

			for (int tick = 0; tick < UNTIL_THEY_STAND; tick++) {
				context.waitTick();
				powered |= onServer(level -> BlockPos.betweenClosedStream(0, FLOOR, 2, 0, FLOOR, 4).anyMatch(pos -> level.getBlockState(pos).getOptionalValue(PressurePlateBlock.POWERED).orElse(false)));
			}

			Vec3 way = place().subtract(before);
			Vec3 onServer = onServer(level -> player().position()).subtract(before);
			float lost = onServer(level -> player().getMaxHealth() - player().getHealth());
			boolean burns = onServer(level -> player().isOnFire());
			int corrected = SlowConnection.CORRECTIONS.get() - corrections;
			ends.put(obstacle.name, String.format(Locale.ROOT, "%.2f far and %.2f up", way.z, way.y));

			if (way.z < obstacle.least || way.z > obstacle.most || Math.abs(way.y - obstacle.height) > 0.02 || Math.abs(way.x) > 0.02 || corrected > 0 || onServer.distanceTo(way) > 0.05 || lost > 0.0F || burns) {
				wrong.add(obstacle.name + ": " + way + ", for the server " + onServer + ", " + corrected + " corrections, " + lost + " health lost, burns " + burns);
			}

			if (obstacle.name.equals("pressure plates") && !powered) {
				wrong.add("They don't press the pressure plate");
			}
		}

		measured("dashing ends like this: %s", ends);
		clear();
		check(wrong.isEmpty(), "Wrong: " + wrong);
	}

	/** A jump doesn't carry them over fences and walls, no matter when they press the key. But they get up on a block, also behind a gap. */
	private void jumpAtFences() {
		Map<String, BlockState> obstacles = new TreeMap<>(Map.of(
				"a fence", Blocks.OAK_FENCE.defaultBlockState().setValue(FenceBlock.EAST, true).setValue(FenceBlock.WEST, true),
				"a cobblestone wall", Blocks.COBBLESTONE_WALL.defaultBlockState().setValue(WallBlock.EAST, WallSide.LOW).setValue(WallBlock.WEST, WallSide.LOW),
				"one block", Blocks.STONE_BRICKS.defaultBlockState(),
				"one block behind a gap", Blocks.STONE_BRICKS.defaultBlockState()));
		Map<String, String> ends = new TreeMap<>();
		List<String> wrong = new ArrayList<>();
		obstacles.forEach((name, state) -> {
			for (int ticks : new int[] {1, 3, 5, 7}) {
				clear();
				server(level -> {
					box(level, -12, 0, 3, 12, 0, 3, state);
					box(level, -12, -1, 0, 12, -1, 2, (name.endsWith("gap") ? Blocks.AIR : Blocks.GRASS_BLOCK).defaultBlockState());
				});
				ready();
				int corrections = SlowConnection.CORRECTIONS.get();
				context.getInput().holdKeyFor(options -> options.keyJump, 1);
				context.waitTicks(ticks - 1);
				double height = place().y - FLOOR;
				tap();
				context.waitTicks(UNTIL_THEY_STAND + 5);
				Vec3 end = place();
				ends.merge(name, String.format(Locale.ROOT, "%.2f from %.2f", end.z, height), (first, second) -> first + ", " + second);

				if (name.startsWith("one block") ? end.z < 5.9 : end.z < 2.9 || end.z > 3.1) {
					wrong.add(name + " from " + height + ": " + end);
				}

				if (end.y != FLOOR || SlowConnection.CORRECTIONS.get() != corrections) {
					wrong.add(name + " from " + height + ": they stand at " + end + ", and were corrected " + (SlowConnection.CORRECTIONS.get() - corrections) + " times");
				}
			}
		});
		server(level -> box(level, -12, -1, 0, 12, -1, 2, Blocks.GRASS_BLOCK.defaultBlockState()));
		measured("with something at 3.0, a dash out of a jump ends at (from how high): %s", ends);
		clear();
		check(wrong.isEmpty(), "Wrong: " + wrong);
	}

	private void meetBorder() {
		clear();
		command("worldborder center 0.5 0.5");
		command("worldborder set 9");

		try {
			ready();
			int corrections = SlowConnection.CORRECTIONS.get();
			tap();
			context.waitTicks(UNTIL_THEY_STAND);
			double end = place().z;
			measured("at a border at 5.0 they end at %.2f", end);
			check(end > 4.0 && end <= 4.71 && SlowConnection.CORRECTIONS.get() == corrections, "They end at " + end);
		} finally {
			command("worldborder set 59999968");
		}
	}

	/** Runs, jumps at the edge, and dashes if this is wanted. Returns where they come down. */
	private Vec3 jump(Vec3 start, double edge, boolean dashes, String clip) {
		stand(start, start.add(0.0, 1.62, 40.0), dashKatana(), dashKatana());
		int corrections = SlowConnection.CORRECTIONS.get();
		this.frames = 0;
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);

		while (place().z < edge - 0.32) {
			if (clip != null && place().z > edge - 2.0) {
				filmOne(clip, this.frames++);
			}

			context.waitTick();
		}

		context.getInput().holdKey(options -> options.keyJump);
		boolean flies = false;

		for (int tick = 0; tick < 60; tick++) {
			if (tick == 1) {
				context.getInput().releaseKey(options -> options.keyJump);
			} else if (tick == 4 && dashes) {
				context.getInput().holdKey(InputConstants.KEY_T);
			} else if (tick == 5) {
				context.getInput().releaseKey(InputConstants.KEY_T);
			}

			if (clip != null) {
				filmOne(clip, this.frames++);
				filmOne(clip, this.frames++, 0.5F);
			}

			context.waitTick();
			boolean onGround = context.computeOnClient(client -> client.player.onGround());
			flies |= !onGround;

			if (flies && onGround) {
				break;
			}
		}

		Vec3 end = place();
		check(SlowConnection.CORRECTIONS.get() == corrections, "The server corrects them on the way");
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keySprint);

		for (int tick = 0; tick < 6 && clip != null; tick++) {
			filmOne(clip, this.frames++);
			context.waitTick();
		}

		context.waitTicks(5);
		return end;
	}

	/** On flat ground, in water, and with a jump. */
	private void measureJumps() {
		clear();
		double without = jump(at(0.5, 0.0, -8.0), 0.0, false, null).z;
		double with = jump(at(0.5, 0.0, -8.0), 0.0, true, null).z;
		float lost = onServer(level -> player().getMaxHealth() - player().getHealth());
		server(level -> box(level, -3, -1, -4, 4, -1, 20, Blocks.WATER.defaultBlockState()));
		stand(at(0.5, -1.0, -1.0), at(0.5, 0.62, 30.0), dashKatana(), dashKatana());
		int corrections = SlowConnection.CORRECTIONS.get();
		double before = place().z;
		tap();

		while (isOn()) {
			context.waitTick();
		}

		double wading = place().z - before;
		// The server hears about the end of it a little later.
		context.waitTicks(3);
		measured("a jump out of a sprint is %.1f blocks long, with a dash in it %.1f, and in water a dash is %.1f", without + 0.1, with + 0.1, wading);
		check(with - without > 5.5 && lost == 0.0F && wading > 3.0 && wading < 4.2 && SlowConnection.CORRECTIONS.get() == corrections, "They jump " + without + " and " + with + ", and wade " + wading);
	}

	/** Everything happens at once here, and the server agrees with it 200 milliseconds later. */
	private void playFarAway() {
		int delay = 4;
		clear();

		try {
			server(level -> row(level));
			ready();
			SlowConnection.setDelay(delay);
			context.waitTicks(2 * delay + 5);
			SlowConnection.CORRECTIONS.set(0);
			int cuts = CutsSeen.count;
			Vec3 before = place();
			tap();
			check(isOn(), "They wait for the server");
			context.waitTicks(DashWay.TICKS);
			double way = place().subtract(before).horizontalDistance();
			context.waitTicks(2 * delay + 4);
			List<Float> lost = onServer(level -> husks(level).stream().sorted(Comparator.comparingDouble(Entity::getZ)).map(husk -> husk.getMaxHealth() - husk.getHealth()).toList());
			double onServer = onServer(level -> player().position()).distanceTo(place());
			measured("with %d ms to the server they get %.2f blocks far at once, and are corrected %d times. The husks lost %s", delay * 50, way, SlowConnection.CORRECTIONS.get(), lost);
			check(way > DashWay.LENGTH - 0.05 && way < DashWay.LENGTH + 0.4 && SlowConnection.CORRECTIONS.get() == 0 && onServer < 0.01, "It doesn't work from far away");
			checkCutOnce(lost);
			check(CutsSeen.count - cuts == 4, "They see " + (CutsSeen.count - cuts) + " cuts");

			SlowConnection.setDelay(0);
			ready();
			SlowConnection.setDelay(delay);
			context.waitTicks(2 * delay + 5);
			SlowConnection.CORRECTIONS.set(0);
			server(level -> player().getFoodData().setFoodLevel(0));
			before = place();
			tap();
			context.waitTicks(4 * delay + 5);
			way = place().subtract(before).horizontalDistance();
			measured("if only the server knows that they are too hungry, they get %.1f blocks far, and are corrected %d times", way, SlowConnection.CORRECTIONS.get());
			check(!isOn() && onServer(level -> player().position()).distanceTo(place()) < 0.01 && SlowConnection.CORRECTIONS.get() == 0 && !context.computeOnClient(client -> client.player.getCooldowns().isOnCooldown(dashKatana())), "They don't agree");
		} finally {
			SlowConnection.setDelay(0);
			context.waitTicks(3);
		}
	}

	/** All four of a row, by the blades, and by nothing else than the blood that they lost since then. */
	private static void checkCutOnce(List<Float> lost) {
		check(lost.size() == 4 && lost.stream().allMatch(health -> health >= Dash.DAMAGE && health <= Dash.DAMAGE + 4.0F * Bleeding.DAMAGE), "They don't cut everybody once: " + lost);
	}

	/**
	 * Again and again while the katanas get ready. The server answers the taps that came too early when the dash has begun already, and
	 * that doesn't stop it.
	 */
	private void tapTooEarly() {
		try {
			for (int delay = 0; delay < 4; delay++) {
				clear();
				ready();
				server(level -> player().setAttached(Dash.RESTS, 30));
				context.waitTicks(3);
				SlowConnection.setDelay(delay);
				context.waitTicks(10);
				SlowConnection.CORRECTIONS.set(0);
				ActionBar.text = "";
				Vec3 before = place();
				String text = "";
				int taps = 0;

				while (!isOn() && taps++ < 60) {
					// It goes as soon as the dash begins.
					text = ActionBar.text;
					tap();
				}

				context.waitTicks(DashWay.TICKS);
				double way = place().subtract(before).horizontalDistance();
				context.waitTicks(2 * delay + 5);
				double onServer = onServer(level -> player().position()).distanceTo(place());
				int food = onServer(level -> player().getFoodData().getFoodLevel());
				measured("with %d ms to the server, tap number %d is the first one that isn't too early. It gets them %.2f blocks far, and the server corrects them %d times", delay * 50, taps, way, SlowConnection.CORRECTIONS.get());
				check(taps > 5 && way > DashWay.LENGTH - 0.05 && SlowConnection.CORRECTIONS.get() == 0 && onServer < 0.01 && food == 19, "They get " + way + " blocks far, for the server they are " + onServer + " blocks away, and they have " + food + " food");
				check(text.startsWith("Ready again in "), "Too early it says " + text);
				SlowConnection.setDelay(0);
			}
		} finally {
			SlowConnection.setDelay(0);
			context.waitTicks(3);
		}
	}

	/** A command or an ender pearl takes them to the other side of some husks. None of them was on the way of the dash. */
	private void takeAway() {
		clear();
		stand(at(0.5, 0.0, -1.0), at(0.5, 1.62, -30.0), dashKatana(), dashKatana());
		List<Mob> row = onServer(level -> List.of(standingHusk(level, 0.5, 0.6), standingHusk(level, 0.5, 1.8)));
		server(level -> row.forEach(husk -> husk.setNoAi(true)));
		tap();
		context.waitTicks(4);
		server(level -> {
			ServerPlayer player = player();
			check(Dash.isOn(player) && player.getZ() < -2.0, "They don't dash, and are at " + player.position());
			player.teleportTo(0.5, FLOOR, 3.5);
		});
		context.waitTicks(DashWay.TICKS);
		Vec3 end = place();
		List<Float> lost = onServer(level -> row.stream().map(husk -> husk.getMaxHealth() - husk.getHealth()).toList());
		measured("taken away in the middle of a dash, from -1.0 to 3.5, they end at %.1f, and the husks in between lost %s", end.z, lost);
		check(lost.equals(List.of(0.0F, 0.0F)) && !isOn() && onServer(level -> player().position()).distanceTo(end) < 0.01, "The husks lost " + lost);
	}

	private List<Boolean> seenRests() {
		return context.computeOnClient(client -> List.of(client.player.getCooldowns().isOnCooldown(dashKatana()), client.player.getCooldowns().isOnCooldown(slashKatana())));
	}

	/** The client makes a new player there, and still shows how long the katanas have to rest. And it never counts faster than the server. */
	private void travel() {
		clear();
		ready();
		server(level -> player().getInventory().setItem(1, slashKatana()));

		for (ResourceKey<Level> dimension : List.of(Level.NETHER, Level.OVERWORLD)) {
			server(level -> {
				player().setAttached(Dash.RESTS, Dash.REST);
				player().setAttached(Guard.RESTS, Guard.REST);
			});
			context.waitTicks(3);
			check(seenRests().equals(List.of(true, true)), "They don't see that the katanas rest");
			command("execute in " + dimension.identifier() + " run tp @p 0.5 " + (dimension == Level.NETHER ? 129 : FLOOR) + " -1.0");
			context.waitTicks(20);
			world.getConnection().waitForChunksRender();
			clearToasts();
			check(seenRests().equals(List.of(true, true)), "In " + dimension.identifier() + " they see " + seenRests());
			ActionBar.text = "";
			Vec3 before = place();
			tap();
			check(!isOn(), "In " + dimension.identifier() + " they dash before they have rested");
			context.waitTicks(4);
			check(place().distanceTo(before) < 0.01 && ActionBar.text.startsWith("Ready again in "), "In " + dimension.identifier() + " it says " + ActionBar.text);

			if (dimension == Level.NETHER) {
				photographWithHud("dash-rests-in-the-nether");
			}
		}

		// As if the server was slow, and the client had counted to the end already.
		ready();
		server(level -> player().setAttached(Dash.RESTS, 60));
		context.waitTicks(3);
		context.runOnClient(client -> client.player.getCooldowns().removeCooldown(client.player.getCooldowns().getCooldownGroup(dashKatana())));
		Vec3 before = place();
		tap();
		check(!isOn(), "They don't wait for the server");
		context.waitTicks(4);
		check(seenRests().equals(List.of(true, false)) && place().distanceTo(before) < 0.01, "They see " + seenRests());
		// And if the client was slow, it is ready as soon as the server is.
		context.runOnClient(client -> client.player.getCooldowns().addCooldown(dashKatana(), 1000));
		int ticks = 0;

		while (seenRests().getFirst() && ticks++ < 100) {
			context.waitTick();
		}

		tap();
		check(ticks > 30 && ticks < 60 && isOn(), "After " + ticks + " ticks they can't dash");
		context.waitTicks(UNTIL_THEY_STAND);
	}

	// Films

	/** Everything from the tap until the hands are back and some more blood is lost. */
	private void filmDash(String clip) {
		this.frames = 0;

		for (int tick = 0; tick < 44; tick++) {
			if (tick == 2) {
				context.getInput().holdKey(InputConstants.KEY_T);
			} else if (tick == 3) {
				context.getInput().releaseKey(InputConstants.KEY_T);
			}

			if (tick < 22 || tick % 2 == 0) {
				filmOne(clip, this.frames++);
			}

			if (tick >= 2 && tick < 18) {
				filmOne(clip, this.frames++, 0.5F);
			}

			context.waitTick();
		}
	}

	private void checkRow(List<Mob> row, String clip) {
		List<Float> lost = onServer(level -> row.stream().map(husk -> husk.getMaxHealth() - husk.getHealth()).toList());
		measured("%s: the husks lost %s", clip, lost);
		check(lost.stream().allMatch(health -> health == Dash.DAMAGE + 3.0F || health == Dash.DAMAGE + 4.0F), "The husks lost " + lost);
	}

	private void look() {
		clear();
		List<Mob> row = onServer(DashPlaythroughTest::row);
		ready();
		filmDash("dash-own-eyes");
		checkRow(row, "own eyes");
		// How they lose some blood twice, from close by.
		clear();
		zoom(60);
		server(level -> row(level));
		ready();
		tap();
		context.waitTicks(DashWay.TICKS + 5);
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.runOnClient(client -> SideCamera.put(client, at(-2.4, 1.4, 4.0), at(0.5, 0.8, 4.2)));
		float before = onServer(level -> husks(level).getLast().getHealth());

		for (int tick = 0; tick < 12 && onServer(level -> husks(level).getLast().getHealth()) == before; tick++) {
			context.waitTick();
		}

		for (int frame = 0; frame < 16; frame++) {
			filmOne("dash-they-bleed", frame);
			context.waitTick();
		}

		context.runOnClient(SideCamera::remove);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	private void watch(String clip, int angle, Vec3 camera, Vec3 target) {
		clear();
		zoom(angle);
		List<Mob> row = onServer(DashPlaythroughTest::row);
		ready();
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.runOnClient(client -> SideCamera.put(client, camera, target));
		context.waitTicks(2);
		filmDash(clip);
		context.runOnClient(SideCamera::remove);
		context.getInput().pressKey(InputConstants.KEY_F1);
		checkRow(row, clip);
	}

	/** Fire Aspect lights them all, and Knockback pushes them out of the way. */
	private void rushWithEnchantments() {
		clear();
		zoom(50);
		List<Mob> row = onServer(DashPlaythroughTest::row);
		ItemStack katana = dashKatana();
		server(level -> {
			for (ResourceKey<Enchantment> enchantment : List.of(Enchantments.SHARPNESS, Enchantments.FIRE_ASPECT, Enchantments.KNOCKBACK)) {
				katana.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), 2);
			}
		});
		stand(HERE, AHEAD, katana, dashKatana());
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.runOnClient(client -> SideCamera.put(client, at(4.2, 3.6, 9.4), at(0.4, 0.5, 3.0)));
		context.waitTicks(2);
		server(level -> row.forEach(husk -> husk.setNoAi(false)));
		filmDash("dash-with-enchantments");
		context.runOnClient(SideCamera::remove);
		context.getInput().pressKey(InputConstants.KEY_F1);
		List<String> husks = onServer(level -> row.stream().map(husk -> "%.1f health, %.1f to the side".formatted(husk.getMaxHealth() - husk.getHealth(), husk.getX() - at(0.5, 0.0, 0.0).x)).toList());
		measured("with Sharpness, Fire Aspect and Knockback II the husks lost %s", husks);
		check(onServer(level -> row.stream().allMatch(husk -> husk.getMaxHealth() - husk.getHealth() > Dash.DAMAGE + 1.5F && husk.isOnFire() && Math.abs(husk.getX() - at(0.5, 0.0, 0.0).x) > 0.8)), "The enchantments don't work: " + husks);
	}

	/** Husks that hit them, and an arrow in every tick. */
	private void rushThroughAttack() {
		for (String clip : List.of("dash-attacked-own-eyes", "dash-attacked-from-the-side")) {
			clear();
			ready();
			boolean isNear = clip.endsWith("eyes");

			if (!isNear) {
				context.getInput().pressKey(InputConstants.KEY_F1);
				zoom(48);
				context.runOnClient(client -> SideCamera.put(client, at(-5.6, 1.5, 2.9), at(0.5, 1.2, 2.9)));
			}

			server(level -> {
				for (double[] place : new double[][] {{0.1, 0.4}, {1.2, 0.9}, {0.3, 2.3}, {0.9, 3.7}}) {
					Mob husk = spawn(level, EntityTypes.HUSK, at(place[0], 0.0, place[1]), 180.0F);
					husk.setBaby(false);
					husk.setNoAi(true);
					husk.setTarget(player());
				}
			});
			this.frames = 0;
			float[] health = {0.0F, 0.0F};
			int[] arrows = {0};

			for (int tick = 0; tick < 40; tick++) {
				int now = tick;
				server(level -> {
					ServerPlayer player = player();

					if (Dash.isOn(player)) {
						husks(level).forEach(husk -> husk.setNoAi(false));
					}

					if (now >= 7 && now < 15) {
						AbstractArrow arrow = EntityTypes.ARROW.create(level, EntitySpawnReason.COMMAND);
						// Over the heads of the husks, to where the player is three ticks later.
						Vec3 way = new Vec3(now % 2 == 0 ? -2.0 : 2.0, -3.2, -3.0);
						Vec3 start = player.position().add(0.0, 1.0, Dash.isUntouchable(player) ? 3.0 : 0.0).subtract(way);
						arrow.setPos(start);
						arrow.shoot(way.x, way.y, way.z, 1.6F, 0.0F);
						level.addFreshEntity(arrow);
						arrows[0]++;
					}

					if (now == 8) {
						health[0] = player.getHealth();
					} else if (Dash.isUntouchable(player)) {
						health[1] = player.getHealth();
						player.hurtServer(level, level.damageSources().mobAttack(husks(level).isEmpty() ? null : husks(level).getFirst()), 4.0F);
					}
				});

				if (tick == 8) {
					context.getInput().holdKey(InputConstants.KEY_T);
				} else if (tick == 9) {
					context.getInput().releaseKey(InputConstants.KEY_T);
				}

				filmOne(clip, this.frames++);

				if (tick >= 8 && tick < 20) {
					filmOne(clip, this.frames++, 0.5F);
				}

				context.waitTick();
			}

			if (!isNear) {
				context.runOnClient(SideCamera::remove);
				context.getInput().pressKey(InputConstants.KEY_F1);
			}

			int stuck = onServer(level -> player().getArrowCount());
			measured("%s: %d arrows and the husks come at them, and they have %.1f health before and %.1f at the end of the dash, with %d arrows in them", clip, arrows[0], health[0], health[1], stuck);
			check(health[1] == health[0], "They lost " + (health[0] - health[1]) + " health on the way");
		}
	}

	/** Nine blocks from one edge to the other. */
	private void jumpOverGap() {
		for (boolean dashes : new boolean[] {false, true}) {
			clear();
			server(level -> {
				for (int[] range : new int[][] {{-14, 0}, {10, 26}}) {
					box(level, -3, 0, range[0], 4, 2, range[1], Blocks.STONE.defaultBlockState());
					box(level, -3, 3, range[0], 4, 3, range[1], Blocks.GRASS_BLOCK.defaultBlockState());
				}
			});
			context.getInput().pressKey(InputConstants.KEY_F1);
			zoom(46);
			context.runOnClient(client -> SideCamera.put(client, at(-9.5, 5.6, 6.3), at(0.5, 3.9, 6.3)));
			Vec3 end = jump(at(0.5, 4.0, -7.0), 1.0, dashes, dashes ? "dash-over-a-gap-with-it" : "dash-over-a-gap-without-it");
			context.runOnClient(SideCamera::remove);
			context.getInput().pressKey(InputConstants.KEY_F1);
			measured("over a gap of nine blocks %s a dash: they end at %.1f, %.1f blocks high", dashes ? "with" : "without", end.z, end.y - FLOOR);
			check(dashes == (end.z > 9.69 && end.y == FLOOR + 4.0), "They end at " + end);
		}
	}

	/** Another player with a Dash Katana in each hand, whom nobody plays. */
	private static ServerPlayer samurai(ServerLevel level, Vec3 pos, float yaw) {
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(new UUID(0x4000L, 3L), "Samurai"), false);
		ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		player.setYHeadRot(yaw);
		player.setYBodyRot(yaw);
		player.setOnGround(true);
		player.setItemInHand(InteractionHand.MAIN_HAND, dashKatana());
		player.setItemInHand(InteractionHand.OFF_HAND, dashKatana());
		return player;
	}

	/** Right through another player. They are only cut if players can hurt each other, and only then the player sees and hears it. */
	private void meetPlayers() {
		try {
			for (boolean fights : new boolean[] {true, false}) {
				clear();
				server(level -> level.getGameRules().set(GameRules.PVP, fights, level.getServer()));
				ServerPlayer samurai = onServer(level -> samurai(level, at(0.5, 0.0, 2.2), 180.0F));
				ready();
				context.getInput().pressKey(InputConstants.KEY_F1);
				zoom(48);
				context.runOnClient(client -> SideCamera.put(client, at(-5.2, 1.3, 2.6), at(0.5, 1.0, 2.6)));
				context.waitTicks(2);
				this.frames = 0;
				int crosses = CutsSeen.count;

				for (int tick = 0; tick < 24; tick++) {
					if (tick == 2) {
						context.getInput().holdKey(InputConstants.KEY_T);
					} else if (tick == 3) {
						context.getInput().releaseKey(InputConstants.KEY_T);
					}

					server(level -> samurai.doTick());
					filmOne(fights ? "dash-through-another-player" : "dash-through-a-friend", this.frames++);
					context.waitTick();
				}

				context.runOnClient(SideCamera::remove);
				context.getInput().pressKey(InputConstants.KEY_F1);
				float lost = onServer(level -> samurai.getMaxHealth() - samurai.getHealth());
				int seen = CutsSeen.count - crosses;
				measured("if players %s hurt each other, somebody on the way loses %.0f health, and the player sees %d cuts", fights ? "can" : "can't", lost, seen);
				server(level -> level.getServer().getPlayerList().remove(samurai));
				check(fights ? lost >= Dash.DAMAGE && seen == 1 : lost == 0.0F && seen == 0, "They lost " + lost + ", and the player sees " + seen + " cuts");
			}
		} finally {
			server(level -> level.getGameRules().set(GameRules.PVP, true, level.getServer()));
		}
	}

	/** Somebody else, and whoever looks at them gets to know where they are only every now and then. */
	private void watchOthers() {
		clear();
		List<Mob> row = onServer(DashPlaythroughTest::row);
		ServerPlayer samurai = onServer(level -> samurai(level, HERE, 0.0F));
		DashTest.Client client = new DashTest.Client(samurai);
		context.getInput().pressKey(InputConstants.KEY_F1);
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			player().teleportTo(-5.6, FLOOR - 0.3, 2.9);
		});
		zoom(48);
		context.waitTicks(3);
		lookAt(at(0.5, 1.0, 2.9));

		for (int i = 0; i < 10; i++) {
			server(level -> samurai.doTick());
			context.waitTick();
		}

		this.frames = 0;
		double last = HERE.z;
		double farthest = 0.0;
		int places = 0;

		for (int tick = 0; tick < 30; tick++) {
			int now = tick;
			server(level -> {
				if (now == 2) {
					check(client.press(), "They don't dash");
				}

				client.tick();
				samurai.doTick();
			});
			filmOne("dash-of-somebody-else", this.frames++);
			filmOne("dash-of-somebody-else", this.frames++, 0.5F);
			context.waitTick();
			double z = context.computeOnClient(game -> game.level.players().stream().filter(player -> player != game.player).findFirst().orElseThrow().getZ());
			farthest = Math.max(farthest, z - last);
			places += z - last > 0.05 ? 1 : 0;
			last = z;
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		measured("others see somebody who dashes in %d places, at most %.1f blocks from each other", places, farthest);
		server(level -> level.getServer().getPlayerList().remove(samurai));
		check(places >= 5 && farthest < 3.0, "They see " + places + " places, " + farthest + " blocks apart");
		List<Float> lost = onServer(level -> row.stream().map(husk -> husk.getMaxHealth() - husk.getHealth()).toList());
		measured("somebody else: the husks lost %s", lost);
		checkCutOnce(lost);
	}

	/** Nobody has to wait until the arms are back. */
	private void clickAfterwards() {
		clear();
		Mob cow = onServer(level -> {
			Mob mob = spawn(level, EntityTypes.COW, at(0.5, 0.0, 8.0), 180.0F);
			mob.setNoAi(true);
			return mob;
		});
		ready();
		tap();

		while (isOn()) {
			context.waitTick();
		}

		this.frames = 0;
		lookAt(at(0.5, 0.9, 8.0));
		context.getInput().holdKey(options -> options.keyUp);

		for (int tick = 0; tick < 14; tick++) {
			if (tick == 1) {
				context.getInput().holdKey(options -> options.keyAttack);
			} else if (tick == 2) {
				context.getInput().releaseKey(options -> options.keyAttack);
			}

			filmOne("dash-then-a-click", this.frames++);
			context.waitTick();
		}

		context.getInput().releaseKey(options -> options.keyUp);
		float lost = onServer(level -> cow.getMaxHealth() - cow.getHealth());
		measured("a click one tick after the dash takes %.1f health from a cow", lost);
		check(lost > 5.0F, "A click right after it does " + lost);
	}

	// Pictures

	/** The screen of the inventory, with the pointer on one of the slots. */
	private void photographItem(int slotNumber, String name) {
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		pointAtSlot(slotNumber);
		photographWithHud(name);
		context.setScreen(() -> null);
		context.waitTicks(2);
	}

	private void pointAtSlot(int slotNumber) {
		double[] position = context.computeOnClient(client -> {
			AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) client.gui.screen();
			Slot slot = screen.getMenu().slots.get(slotNumber);
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - 176) / 2 + slot.x + 8) * scale, ((client.getWindow().getGuiScaledHeight() - 166) / 2 + slot.y + 8) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTicks(4);
	}

	private static void carryIngredients(ServerPlayer player) {
		player.getInventory().setItem(1, slashKatana());
		player.getInventory().setItem(2, new ItemStack(Katanas.PUREST_IRON_INGOT, 4));
		player.getInventory().setItem(3, new ItemStack(Elementals.GRAZE_ROD));
		player.getInventory().setItem(4, new ItemStack(Elementals.WAVE_ROD));
	}

	/** Both katanas beside each other: in the hands, in the inventory and on the crafting table. */
	private void showItems() {
		clear();
		stand(HERE, AHEAD, dashKatana(), slashKatana());
		photographWithHud("dash-katana-and-slash-katana-in-the-hands");
		server(level -> carryIngredients(player()));
		context.waitTicks(3);
		clearToasts();
		photographItem(36, "dash-katana-in-the-inventory");
		photographItem(37, "dash-slash-katana-in-the-inventory");

		for (boolean dashes : new boolean[] {true, false}) {
			// The game gives back what was on the table before.
			server(level -> carryIngredients(player()));
			server(level -> player().openMenu(new SimpleMenuProvider((id, inventory, player) -> {
				CraftingMenu menu = new CraftingMenu(id, inventory, ContainerLevelAccess.create(level, player.blockPosition())) {
					@Override
					public boolean stillValid(Player user) {
						return true;
					}
				};
				menu.getSlot(2).set(new ItemStack(Katanas.PUREST_IRON_INGOT));
				menu.getSlot(5).set(new ItemStack(Katanas.PUREST_IRON_INGOT));
				menu.getSlot(8).set(new ItemStack(dashes ? Elementals.GRAZE_ROD : Elementals.WAVE_ROD));
				return menu;
			}, Component.translatable("container.crafting"))));
			context.waitTicks(5);
			clearToasts();
			// Or the name would be in front of it.
			context.getInput().setCursorPos(0.0, 0.0);
			context.waitTick();
			photographWithHud(dashes ? "dash-katana-on-the-crafting-table" : "dash-slash-katana-on-the-crafting-table");
			// Or their client wouldn't hear about the other hand any more.
			server(level -> player().closeContainer());
			context.waitTicks(3);
		}

		server(level -> player().addEffect(new MobEffectInstance(Bleeding.EFFECT, 2000), player()));
		context.waitTicks(3);
		photographItem(37, "dash-the-effect");
		server(level -> player().removeAllEffects());
	}

	// How strong it is

	/**
	 * Against six husks, who come from all sides. Whoever stands there hits the nearest one as soon as they can, and uses the key as soon
	 * as it helps, which it never does with one of each.
	 */
	private void fight() {
		Map<String, String> fights = new TreeMap<>();

		for (String pair : List.of("two Slash Katanas", "two Dash Katanas", "one of each")) {
			double[] sums = new double[4];
			int left = 0;

			for (int round = 0; round < ROUNDS; round++) {
				double[] numbers = fight(pair);
				left += (int) numbers[4];

				for (int i = 0; i < sums.length; i++) {
					sums[i] += numbers[i] / ROUNDS;
				}
			}

			fights.put(pair, String.format(Locale.ROOT, "%.1f seconds, %.1f health and %.1f food, with the key %.1f times", sums[0], sums[1], sums[2], sums[3]));
			check(left == 0, left + " husks are left after the fights with " + pair);
		}

		measured("a fight against six husks takes, on average of %d: %s", ROUNDS, fights);
	}

	/** Returns how many seconds it takes, how much health and food it costs, how often they use the key, and how many husks are left. */
	private double[] fight(String pair) {
		clear();
		stand(HERE, AHEAD, pair.contains("Slash") ? slashKatana() : dashKatana(), pair.contains("Dash") ? dashKatana() : slashKatana());
		server(level -> {
			ServerPlayer player = player();
			player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
			player.setHealth(200.0F);
			// Or they would heal in the meantime.
			player.getFoodData().setFoodLevel(17);

			for (int i = 0; i < 6; i++) {
				double angle = Math.toRadians(60.0 * i);
				Mob husk = spawn(level, EntityTypes.HUSK, HERE.add(7.0 * Math.sin(angle), 0.0, 7.0 * Math.cos(angle)), 0.0F);
				husk.setBaby(false);
				husk.setTarget(player);
			}
		});
		int ticks = 0;
		int keys = 0;
		boolean wasBusy = false;
		// The server has to answer first.
		int nextKey = 0;

		for (; ticks < 1200 && !onServer(level -> husks(level).isEmpty()); ticks++) {
			context.getInput().releaseKey(InputConstants.KEY_T);
			context.getInput().releaseKey(options -> options.keyAttack);
			Vec3 me = place();
			List<Vec3> enemies = onServer(level -> husks(level).stream().map(Entity::position).sorted(Comparator.comparingDouble(pos -> pos.distanceToSqr(me))).toList());

			if (enemies.isEmpty()) {
				break;
			}

			boolean isBusy = isOn() || context.computeOnClient(client -> Guard.isOn(client.player));
			boolean isDash = context.computeOnClient(client -> Dash.holdsIt(client.player));
			boolean isReady = context.computeOnClient(client -> !client.player.getCooldowns().isOnCooldown(client.player.getMainHandItem()));
			keys += isBusy && !wasBusy ? 1 : 0;
			wasBusy = isBusy;
			long near = enemies.stream().filter(pos -> pos.distanceTo(me) < (isDash ? 5.5 : 2.5)).count();

			if (!isBusy) {
				lookAt(enemies.getFirst().add(0.0, 1.2, 0.0));

				if (!pair.equals("one of each") && isReady && near >= 2 && ticks >= nextKey) {
					context.getInput().holdKey(InputConstants.KEY_T);
					nextKey = ticks + 5;
				} else if (enemies.getFirst().distanceTo(me) < 2.9 && context.computeOnClient(client -> client.player.getAttackStrengthScale(0.5F)) > 0.95F) {
					context.getInput().holdKey(options -> options.keyAttack);
				}
			}

			context.waitTick();
		}

		context.getInput().releaseKey(InputConstants.KEY_T);
		context.getInput().releaseKey(options -> options.keyAttack);
		float lost = onServer(level -> 200.0F - player().getHealth());
		int food = onServer(level -> 17 - player().getFoodData().getFoodLevel());
		int left = onServer(level -> husks(level).size());
		server(level -> {
			player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0);
			player().setHealth(20.0F);
		});
		return new double[] {ticks / 20.0, lost, food, keys, left};
	}
}

