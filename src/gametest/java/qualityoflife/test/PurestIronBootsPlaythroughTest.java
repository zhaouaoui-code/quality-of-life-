package qualityoflife.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.stats.Stats;
import net.minecraft.world.Difficulty;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.katana.Katanas;
import qualityoflife.katana.PurestIronBoots;
import qualityoflife.katana.WaterJumps;
import qualityoflife.metallurgy.Alloy;
import qualityoflife.metallurgy.Metallurgy;

/** Runs over rivers with the purest iron boots on, with the real keys, and measures how high and how far that goes. */
public class PurestIronBootsPlaythroughTest extends Playthrough {
	/** From the middle of the river to its banks. */
	private static final int HALF = 6;
	/** How high the basin for measuring is, far above the river. The bank is at x = 0, and the water reaches up to x = 40. */
	private static final int BASE = 170;
	/** How far beside the river. Above it, it would throw a shadow. */
	private static final int ASIDE = 48;
	/** How much lower the water is than the bank. */
	private static final double LOWER = 1.0 - 8.0 / 9.0;
	private static final float EAST = -90.0F;
	private static final float WEST = 90.0F;

	/** In the middle of the river, as high as its banks. */
	private BlockPos river;
	private int frames;

	/** What the client knows. */
	private record Now(Vec3 pos, Vec3 speed, boolean onGround, boolean inWater, boolean runs, boolean flies, boolean glides) {
		/** In how many ticks the feet are below this height. */
		int ticksUntil(double height) {
			int ticks = 0;
			double y = this.pos.y;

			for (double speed = this.speed.y; y > height && ticks < 100; speed = (speed - 0.08) * 0.98) {
				y += speed;
				ticks++;
			}

			return ticks;
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("boots")) {
			return;
		}

		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("mushrooms");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setDifficulty(Difficulty.NORMAL);
			settings.setAllowCommands(true);
		}).create()) {
			this.world = singleplayer;
			context.getInput().resizeWindow(1280, 720);
			// Or the answers to all the commands would cover the pictures.
			context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
			ClientTickEvents.END_CLIENT_TICK.register(client -> SlowConnection.tick());
			command("gamerule spawn_mobs false");
			command("weather clear");
			// Or the news about them would be in the pictures.
			command("recipe give @a *");
			context.waitTicks(150);
			step("a river", this::findRiver);
			step("a basin", this::buildBasin);
			step("how high", this::measureHeights);
			step("how far", this::measureDistances);
			step("in the last moment", this::pressLate);
			step("out of the water", this::measureSwimmers);
			step("two and not three", this::tryThree);
			step("holding the key", this::holdKey);
			step("they come back in the water", this::waitInWater);
			step("they come back on solid things", this::landOnThings);
			step("below a bridge", this::walkOffBridges);
			step("after a long fall", this::fall);
			step("in creative mode", this::fly);
			step("with an elytra", this::glide);
			step("walking up steps by itself", this::autoJump);
			step("with a slow connection", this::beSlow);
			step("running over a river", this::filmRiver);
			step("jumping out of the water", this::filmLeap);
			step("someone else jumps", this::watchSomeoneElse);
			step("how they look", this::photographBoots);
			step("trims", this::photographTrims);
			step("the items", this::photographItems);
			step("crafting", this::craft);
		}

		finish();
	}

	// The places

	/** The river with the lowest banks. A straight piece of it gets a level meadow on both sides. */
	private void findRiver() {
		List<BlockPos> rivers = new ArrayList<>();

		for (int i = 0; i < 9; i++) {
			BlockPos start = new BlockPos((i % 3 - 1) * 1500, 64, (i / 3 - 1) * 1500);
			var found = onServer(level -> level.findClosestBiome3d(biome -> biome.is(Biomes.RIVER), start, 900, 32, 64));

			if (found != null) {
				rivers.add(found.getFirst().atY(onServer(level -> level.getSeaLevel())));
			}
		}

		check(!rivers.isEmpty(), "There is no river");
		this.river = rivers.stream().min(Comparator.comparingDouble(pos -> onServer(level -> roughness(level, pos)))).orElseThrow();
		System.out.println("PLAYTHROUGH measured: rivers at " + rivers.stream().map(BlockPos::toShortString).toList() + ", the one with the lowest banks is at " + this.river.toShortString());
		goTo(Level.OVERWORLD, this.river.getX() + 0.5, this.river.getY() + 12.0, this.river.getZ() + 0.5);
		server(level -> dig(level, this.river));
		command("time set noon");
		context.waitTicks(20);
		server(level -> level.getEntitiesOfClass(Entity.class, new AABB(this.river).inflate(60.0), entity -> entity != player()).forEach(Entity::discard));
		context.getInput().lookAt(0.0F, 40.0F);
		photograph("boots-river");
	}

	/** How much the land goes up around here. Trees count too. */
	private static double roughness(ServerLevel level, BlockPos pos) {
		double sum = 0.0;

		for (int x = -32; x <= 32; x += 4) {
			for (int z = -32; z <= 32; z += 4) {
				BlockPos column = pos.offset(x, 0, z);
				level.getChunk(SectionPos.blockToSectionCoord(column.getX()), SectionPos.blockToSectionCoord(column.getZ()));
				sum += Math.abs(level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ()) - pos.getY());
			}
		}

		return sum;
	}

	private static void dig(ServerLevel level, BlockPos middle) {
		Random random = new Random(5);

		for (int x = -22; x <= 22; x++) {
			for (int z = -14; z <= 14; z++) {
				// The banks are not quite straight, only where the player runs.
				double bank = HALF + (Math.abs(z) < 2 ? 0.0 : Math.sin(z * 0.8 + Math.signum(x)) * 0.9);
				boolean isWet = Math.abs(x + 0.5) < bank;
				boolean isShore = !isWet && Math.abs(x + 0.5) < bank + 1.5 && Math.abs(z) > 2 && random.nextBoolean();

				for (int y = 24; y >= -6; y--) {
					BlockState state = y >= 0 ? Blocks.AIR.defaultBlockState()
							: isWet && y >= -3 ? Blocks.WATER.defaultBlockState()
							: isWet || isShore ? (y == -1 || y == -4 ? Blocks.SAND : Blocks.DIRT).defaultBlockState()
							: (y == -1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState();
					level.setBlock(middle.offset(x, y, z), state, Block.UPDATE_CLIENTS);
				}

				if (!isWet && !isShore && Math.abs(z) > 1 && random.nextInt(3) == 0) {
					Block plant = List.of(Blocks.SHORT_GRASS, Blocks.SHORT_GRASS, Blocks.SHORT_GRASS, Blocks.DANDELION, Blocks.POPPY, Blocks.OXEYE_DAISY).get(random.nextInt(6));
					level.setBlock(middle.offset(x, 0, z), plant.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		}
	}

	private Vec3 atRiver(double x, double y, double z) {
		return new Vec3(this.river.getX() + x, this.river.getY() + y, this.river.getZ() + 0.5 + z);
	}

	private void buildBasin() {
		server(level -> {
			for (int x = -14; x <= 40; x++) {
				for (int z = -4; z <= 4; z++) {
					for (int y = -6; y < 0; y++) {
						boolean isWet = x >= 0 && x < 40 && Math.abs(z) < 4 && y > -6;
						level.setBlock(basin(x, y, z), (isWet ? Blocks.WATER : Blocks.STONE).defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}

			// Beside it one that is only one block deep.
			for (int x = 0; x <= 10; x++) {
				for (int z = 6; z <= 12; z++) {
					boolean isWet = x > 0 && x < 10 && z > 6 && z < 12;
					level.setBlock(basin(x, -2, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
					level.setBlock(basin(x, -1, z), (isWet ? Blocks.WATER : Blocks.STONE).defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		});
		goTo(Level.OVERWORLD, this.river.getX() + 10.5, BASE + 8.0, this.river.getZ() + ASIDE + 0.5);
	}

	private BlockPos basin(int x, int y, int z) {
		return new BlockPos(this.river.getX() + x, BASE + y, this.river.getZ() + ASIDE + z);
	}

	/** In the basin, where y is 0 at the top of the bank. */
	private Vec3 atBasin(double x, double y, double z) {
		return new Vec3(this.river.getX() + x, BASE + y, this.river.getZ() + ASIDE + 0.5 + z);
	}

	// The player

	private static ItemStack boots() {
		return new ItemStack(PurestIronBoots.ITEM);
	}

	private Now now() {
		return context.computeOnClient(client -> new Now(client.player.position(), client.player.getDeltaMovement(), client.player.onGround(), client.player.isInWater(),
				client.player.isSprinting(), client.player.getAbilities().flying, client.player.isFallFlying()));
	}

	private void release() {
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyJump);
	}

	/** In survival mode with the boots on. They begin to fall if there is nothing below them. */
	private void put(Vec3 pos, float yaw) {
		release();
		context.waitTick();
		server(level -> {
			player().stopRiding();
			player().setGameMode(GameType.SURVIVAL);
			player().getInventory().clearContent();
			player().removeAllEffects();
			player().setItemSlot(EquipmentSlot.FEET, boots());
			player().setHealth(player().getMaxHealth());
			player().setAirSupply(player().getMaxAirSupply());
			player().getFoodData().setFoodLevel(20);
			player().resetFallDistance();
			// First somewhere on the ground, so that both jumps are back.
			Vec3 ground = atBasin(-10.0, 0.0, 0.0);
			player().teleportTo(ground.x, ground.y, ground.z);
		});
		context.getInput().lookAt(yaw, 0.0F);
		context.waitTicks(6);
		server(level -> {
			player().teleportTo(pos.x, pos.y, pos.z);
			player().setDeltaMovement(Vec3.ZERO);
			player().resetFallDistance();
		});
		context.waitTicks(1);
	}

	private int jumps() {
		return onServer(level -> player().getStats().getValue(Stats.CUSTOM.get(Stats.JUMP)));
	}

	private int left() {
		return onServer(level -> WaterJumps.left(player()));
	}

	private void pressJump() {
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(2);
		context.getInput().releaseKey(options -> options.keyJump);
	}

	/** Lets them fall until they are less than this above the height, and tells where that was. */
	private Now fallTo(double height) {
		for (int i = 0; i < 200; i++) {
			Now now = now();

			if (now.speed.y < 0.0 && now.pos.y < height) {
				return now;
			}

			context.waitTick();
		}

		throw new AssertionError("The player is still at " + now());
	}

	/** Presses the key and tells how high the player gets. */
	private double highest(int ticks) {
		context.getInput().holdKey(options -> options.keyJump);
		double highest = now().pos.y;

		for (int i = 0; i < ticks; i++) {
			context.waitTick();
			highest = Math.max(highest, now().pos.y);

			if (i == 2) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
		}

		return highest;
	}

	private static double surface() {
		return BASE - LOWER;
	}

	private static void measured(String text, Object... values) {
		System.out.println("PLAYTHROUGH measured: " + text.formatted(values));
	}

	// How high and how far

	private double heightAboveWater() {
		put(atBasin(10.0, 4.0, 0.0), EAST);
		Now now = fallTo(surface() + 1.5);
		double height = highest(12) - now.pos.y;
		check(left() == 1, "The server counted " + (2 - left()) + " jumps");
		return height;
	}

	private void measureHeights() {
		put(atBasin(-6.0, 0.0, 0.0), EAST);
		double ground = highest(12) - BASE;
		double water = heightAboveWater();
		measured("a jump from the ground is %.3f high, one off the water %.3f", ground, water);
		check(Math.abs(ground - water) < 0.01, "They are not the same");

		put(atBasin(-6.0, 0.0, 0.0), EAST);
		server(level -> player().addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 400, 1)));
		context.waitTicks(3);
		double boostedGround = highest(14) - BASE;
		put(atBasin(10.0, 4.0, 0.0), EAST);
		server(level -> player().addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 400, 1)));
		context.waitTicks(2);
		Now now = fallTo(surface() + 1.5);
		double boostedWater = highest(14) - now.pos.y;
		measured("with jump boost II it is %.3f from the ground and %.3f off the water", boostedGround, boostedWater);
		check(Math.abs(boostedGround - boostedWater) < 0.02, "Jump boost differs");
	}

	/**
	 * Runs from the bank to the east, and presses the key again and again just above the water.
	 *
	 * @param late how many ticks too late, or too early if it is less than 0
	 * @param presses how often, without the jump from the bank
	 * @param bank where the water begins
	 * @param surface how high the water is
	 * @param eachTick for pictures
	 * @return where they come down after the last jump
	 */
	private Now run(int late, int presses, boolean runs, double bank, double surface, Runnable eachTick) {
		context.getInput().holdKey(options -> options.keyUp);

		if (runs) {
			context.getInput().holdKey(options -> options.keySprint);
		}

		Now last = now();
		int pressed = 0;
		int held = 0;
		int wet = 0;

		for (int tick = 0; tick < 200; tick++) {
			Now now = now();
			boolean press;

			if (pressed == 0) {
				// The last moment before the edge, for someone who doesn't wait for the very last one.
				press = now.onGround && now.pos.x + (now.pos.x - last.pos.x) * 1.5 > bank;
			} else {
				boolean isDown = now.speed.y < 0.0 && now.ticksUntil(surface) <= 1;
				wet = isDown ? wet + 1 : 0;
				press = pressed <= presses && now.speed.y < 0.0 && now.ticksUntil(surface) <= 1 - Math.min(late, 0) && wet >= Math.max(late, 0) + (late > 0 ? 1 : 0);

				if (pressed > presses && (now.pos.y <= surface && now.speed.y < 0.0 || now.onGround)) {
					release();
					return now;
				}
			}

			if (press && held == 0) {
				context.getInput().holdKey(options -> options.keyJump);
				pressed++;
				held = 1;
			} else if (held > 0 && ++held > 3) {
				context.getInput().releaseKey(options -> options.keyJump);
				held = 0;
			}

			last = now;
			context.waitTick();
			eachTick.run();
		}

		release();
		throw new AssertionError("The player never comes down after " + pressed + " jumps: " + now());
	}

	private double distance(int late, int presses, boolean runs) {
		put(atBasin(-9.0, 0.0, 0.0), EAST);
		context.waitTicks(3);
		return run(late, presses, runs, atBasin(0.0, 0.0, 0.0).x, surface(), () -> { }).pos.x - atBasin(0.0, 0.0, 0.0).x;
	}

	private void measureDistances() {
		measured("without jumping off the water a running jump from the bank goes %.2f blocks over the water", distance(0, 0, true));

		for (int late = -4; late <= 3; late++) {
			int before = jumps();
			double distance = distance(late, 2, true);
			measured("running and pressing the key %d ticks late: %.2f blocks, %d jumps", late, distance, jumps() - before);

			check(distance > 11.0 && distance < 14.0 && jumps() - before == 3, "It should be about 12 blocks");
		}

		measured("walking: %.2f blocks", distance(0, 2, false));
	}

	/** Whoever walks off a bank two blocks higher comes past just above the water before they fall into it. */
	private void pressLate() {
		for (double bank : new double[] {2.0, 2.002, 2.005}) {
			put(atBasin(10.0, bank, 0.0), EAST);
			Now now = now();

			while (now.ticksUntil(surface()) > 1) {
				context.waitTick();
				now = now();
			}

			double above = now.pos.y - surface();
			double highest = highest(12) - surface();
			measured("from %.3f above the bank, pressing the key %.4f above the water gets them %.2f above it, and the server counted %d jumps", bank, above, highest, 2 - left());
			check(above > 0.0 && above < 0.008, "That was not the last moment");
			check(highest > 1.2 && left() == 1, "The press does nothing");
		}
	}

	// Swimmers

	private double leap(Vec3 pos, double surface, String what) {
		put(pos, EAST);
		context.waitTicks(3);
		Now before = now();
		double highest = highest(25);
		measured("%s, with the feet %.2f below the surface, they get %.2f above it", what, surface - before.pos.y, highest - surface);
		return highest - surface;
	}

	private void measureSwimmers() {
		for (double depth : new double[] {0.3, 0.8, 1.3, 1.5}) {
			double height = leap(atBasin(10.0, -LOWER - depth, 0.0), surface(), "floating");
			check(height > 1.0 && height < 1.6, "It should be about as high as a jump from the ground");
		}

		// Swimming along the surface.
		put(atBasin(2.0, -LOWER - 2.0, 0.0), EAST);
		context.getInput().lookAt(EAST, -25.0F);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);

		for (int i = 0; i < 60 && now().pos.y < surface() - 0.5; i++) {
			context.waitTick();
		}

		boolean swims = context.computeOnClient(client -> client.player.isSwimming());
		double from = now().pos.y;
		double swimmer = highest(15) - surface();
		release();
		measured("%s, with the feet %.2f below the surface, they get %.2f above it", swims ? "swimming" : "not swimming", surface() - from, swimmer);
		check(swims && swimmer > 0.8, "It doesn't work for someone who swims");
		check(leap(atBasin(10.0, -LOWER - 2.2, 0.0), surface(), "below the water") < 0.3, "It works below the water");
		put(atBasin(10.0, -LOWER - 1.0, 0.0), EAST);
		server(level -> {
			ItemStack sea = new ItemStack(Items.IRON_CHESTPLATE);
			sea.set(Metallurgy.ALLOY, Alloy.SEA);
			player().setItemSlot(EquipmentSlot.CHEST, sea);
		});
		context.waitTicks(1);
		double sea = highest(25) - surface();
		measured("with sea armor they get %.2f above the water", sea);
		check(sea > 1.0, "Sea armor holds them back");

		// One block deep, where they stand on the ground first.
		put(atBasin(5.0, -0.95, 9.0), EAST);
		context.waitTicks(5);
		check(now().onGround, "They don't stand in the water");
		pressJump();
		context.waitTicks(2);
		Now wading = now();
		double shallow = highest(15) - surface();
		measured("standing in water one block deep, the first press lifts them off the ground to %.2f above the surface, and the second one gets them %.2f above it", wading.pos.y - surface(), shallow);
		check(!wading.onGround && shallow > 1.0, "It doesn't work in shallow water");
		put(atBasin(5.0, -LOWER - 0.4, 9.0), EAST);
		context.waitTicks(1);
		shallow = highest(15) - surface();
		measured("floating in it they get %.2f above it", shallow);
		check(shallow > 1.0, "It doesn't work for someone who floats in shallow water");
	}

	// How often

	private void tryThree() {
		put(atBasin(2.0, 3.0, 0.0), EAST);
		int before = jumps();
		List<Double> speeds = new ArrayList<>();

		for (int i = 0; i < 4; i++) {
			fallTo(surface() + 2.0 - 0.3 * i);
			pressJump();
			speeds.add(now().speed.y);
		}

		measured("four presses above the water, and how fast they moved up after each: %s. The server counted %d jumps.", speeds, jumps() - before);
		check(speeds.get(0) > 0.2 && speeds.get(1) > 0.2 && speeds.get(2) < 0.0 && speeds.get(3) < 0.0 && jumps() - before == 2, "There should be two");

		// As fast as anybody can press.
		put(atBasin(2.0, 3.0, 0.0), EAST);
		fallTo(surface() + 1.0);
		double highest = 0.0;

		for (int i = 0; i < 12; i++) {
			context.getInput().holdKey(options -> options.keyJump);
			context.waitTick();
			context.getInput().releaseKey(options -> options.keyJump);
			context.waitTick();
			highest = Math.max(highest, now().pos.y - surface());
		}

		measured("pressing like mad from one block above the water they get %.2f above it", highest);
	}

	private void holdKey() {
		put(atBasin(-9.0, 0.0, 0.0), EAST);
		context.waitTicks(3);
		int before = jumps();
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);

		while (now().pos.x < atBasin(-1.0, 0.0, 0.0).x) {
			context.waitTick();
		}

		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(20);
		double lowest = BASE;
		double highest = 0.0;

		for (int i = 0; i < 60; i++) {
			context.waitTick();
			lowest = Math.min(lowest, now().pos.y);
			highest = Math.max(highest, now().pos.y);
		}

		release();
		measured("holding the key: %d jumps, and then they float between %.2f and %.2f above the surface", jumps() - before, lowest - surface(), highest - surface());
		check(jumps() - before == 1 && left() == 2 && highest < surface() + 0.5, "Holding the key jumps off the water");
	}

	private void useUp() {
		for (int i = 0; i < 2; i++) {
			fallTo(surface() + 1.0);
			pressJump();
		}

		check(left() == 0, "There are " + left() + " left");
	}

	private void waitInWater() {
		put(atBasin(10.0, 3.0, 0.0), EAST);
		useUp();
		int ticks = 0;

		while (!now().inWater) {
			context.waitTick();
		}

		// Keeps them at the surface, and tries again and again.
		while (left() < 2 && ticks < 200) {
			context.getInput().holdKey(options -> options.keyJump);
			context.waitTicks(4);
			context.getInput().releaseKey(options -> options.keyJump);
			context.waitTick();
			ticks += 5;
			check(now().speed.y < 0.3, "They jump after " + ticks + " ticks");
		}

		measured("in the water they are back after about %d ticks", ticks);
		check(ticks >= 55 && ticks <= 90, "It should be three seconds");
		context.waitTicks(2);
		double height = highest(15) - surface();
		measured("then a jump gets them %.2f above the water again", height);
		check(height > 1.0, "The client doesn't know that they are back");
	}

	/** Each of them lies in the water, and after two jumps the player falls onto it. */
	private void landOnThings() {
		for (String thing : List.of("ice", "lily pad", "boat", "stone")) {
			server(level -> {
				BlockPos pos = basin(20, -1, 0);
				level.getEntitiesOfClass(Entity.class, new AABB(pos).inflate(20.0), entity -> entity != player()).forEach(Entity::discard);
				level.setBlock(pos.above(), (thing.equals("lily pad") ? Blocks.LILY_PAD : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
				level.setBlock(pos, (thing.equals("ice") ? Blocks.ICE : thing.equals("stone") ? Blocks.STONE : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS);

				if (thing.equals("boat")) {
					spawn(level, EntityTypes.OAK_BOAT, Vec3.atBottomCenterOf(pos).add(0.0, 0.8, 0.0), 0.0F);
				}
			});
			put(atBasin(16.5, 3.0, 0.0), EAST);
			useUp();
			// Straight down onto it.
			server(level -> player().teleportTo(atBasin(20.5, 0.0, 0.0).x, BASE + 1.5, atBasin(0.0, 0.0, 0.0).z));
			context.waitTicks(20);
			check(now().onGround, "They don't stand on the " + thing + " but are at " + now());
			check(left() == 2, "On the " + thing + " there are " + left() + " left");
			// From there into the air above the water, and off it.
			context.getInput().holdKey(options -> options.keyUp);

			for (int i = 0; i < 40 && (now().onGround || now().pos.x < atBasin(21.4, 0.0, 0.0).x); i++) {
				if (i == 0) {
					pressJump();
				}

				context.waitTick();
			}

			int before = jumps();
			pressJump();
			context.waitTicks(3);
			release();
			measured("after standing on %s they can jump off the water %s", thing, jumps() - before == 1 ? "again" : "not");
			check(jumps() - before == 1, "It doesn't work after standing on " + thing);
		}

		server(level -> {
			level.getEntitiesOfClass(Entity.class, new AABB(basin(20, -1, 0)).inflate(20.0), entity -> entity != player()).forEach(Entity::discard);
			level.setBlock(basin(20, -1, 0), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
		});
	}

	// Falling

	/** The top of the bridge is so many blocks above the top of the blocks of water. */
	private void walkOffBridges() {
		for (int height : new int[] {8, 9}) {
			server(level -> level.setBlock(basin(6, height - 1, 0), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS));
			put(atBasin(6.5, height, 0.0), EAST);
			context.waitTicks(3);
			context.getInput().holdKey(options -> options.keyUp);

			while (now().onGround) {
				context.waitTick();
			}

			double from = now().pos.y;
			pressJump();
			int after = 2 - left();
			double speed = now().speed.y;
			double y = now().pos.y;
			release();
			measured("walking off a bridge %d blocks above the water and pressing the key %.2f above the surface: %d jumps, speed %.2f at %.2f", height, from - surface(), after, speed, y - surface());
			check(after == (height == 8 ? 1 : 0) && speed > 0.0 == (height == 8), "It should " + (height == 8 ? "work" : "be too far"));
			Now now = fallTo(BASE + 7.5);
			double top = highest(12);
			check(top > now.pos.y + 1.0, "Further down it doesn't work");
			server(level -> level.setBlock(basin(6, height - 1, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
		}
	}

	private void fall() {
		// To see that a fall still hurts.
		put(atBasin(-4.5, 13.0, 0.0), WEST);
		context.waitTicks(50);
		float lost = onServer(level -> player().getMaxHealth() - player().getHealth());
		put(atBasin(1.2, 30.0, 0.0), WEST);

		while (now().ticksUntil(surface()) > 1) {
			context.waitTick();
		}

		Now now = now();
		double fell = onServer(level -> player().fallDistance);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(3);
		context.getInput().releaseKey(options -> options.keyJump);
		double left = onServer(level -> player().fallDistance);
		context.waitTicks(25);
		release();
		float rest = onServer(level -> player().getMaxHealth() - player().getHealth());
		measured("a fall of 13 blocks costs %.1f health. After %.1f blocks, %.2f above the water and with a speed of %.2f, a jump leaves a fall distance of %.2f, and landing on the bank costs %.1f", lost, fell, now.pos.y - surface(), now.speed.y, left, rest);
		check(lost > 8.0F, "The fall without water costs " + lost);
		check(now().onGround && now().pos.x < atBasin(0.3, 0.0, 0.0).x, "They didn't get to the bank but to " + now());
		check(rest == 0.0F && fell > 25.0, "The fall should be forgotten");
	}

	// Who does something else with the key

	private void fly() {
		put(atBasin(10.0, 4.0, 0.0), EAST);
		server(level -> player().setGameMode(GameType.CREATIVE));
		context.waitTicks(1);
		fallTo(surface() + 2.0);
		pressJump();
		check(now().speed.y > 0.2 && !now().flies && left() == 1, "One press in creative mode: " + now());
		context.waitTicks(12);
		check(!now().flies, "They fly after one press");

		// Two quick ones.
		pressJump();
		context.waitTicks(1);
		pressJump();
		Now now = now();
		measured("in creative mode one press jumps off the water, and after two quick ones they fly: %s, with %d jumps left", now.flies, left());
		check(now.flies, "Two quick presses don't make them fly");
		int before = jumps();
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(2);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(10);
		check(now().flies && jumps() == before, "While flying the key does something else");
		// From the ground too.
		put(atBasin(-5.0, 0.0, 0.0), EAST);
		server(level -> player().setGameMode(GameType.CREATIVE));
		context.waitTicks(2);
		pressJump();
		context.waitTicks(1);
		pressJump();
		check(now().flies, "From the ground two quick presses don't make them fly");
	}

	private void wearElytra(Vec3 pos) {
		put(pos, EAST);
		server(level -> player().setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA)));
		context.waitTicks(3);
	}

	private void glide() {
		wearElytra(atBasin(-7.0, 9.0, 0.0));
		pressJump();
		check(now().glides && left() == 2, "Above the ground the elytra doesn't open: " + now());
		wearElytra(atBasin(4.0, 20.0, 0.0));
		pressJump();
		check(now().glides && left() == 2, "High above the water the elytra doesn't open: " + now());
		wearElytra(atBasin(4.0, 6.0, 0.0));
		List<Boolean> opened = new ArrayList<>();

		for (int i = 0; i < 3; i++) {
			pressJump();
			opened.add(now().glides);
			context.waitTicks(4);
		}

		measured("with an elytra six blocks above the water, whether it is open after each press: %s", opened);
		check(opened.equals(List.of(false, false, true)), "First the two jumps, then the elytra");
	}

	/** The game jumps by itself up a step, and that is no reason to jump off the water. */
	private void autoJump() {
		context.runOnClient(client -> client.options.autoJump().set(true));
		server(level -> {
			level.setBlock(basin(-2, 0, 0), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(basin(4, -1, 0), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(basin(4, 0, 0), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
		});
		put(atBasin(-5.0, 0.0, 0.0), EAST);
		int before = jumps();
		int least = 2;
		context.getInput().holdKey(options -> options.keyUp);

		for (int i = 0; i < 60; i++) {
			context.waitTick();
			least = Math.min(least, left());
		}

		Now now = now();
		release();
		measured("with auto-jump and without the key: %d jumps, of these %d off the water, and they come to %.1f", jumps() - before, 2 - least, now.pos.x - atBasin(0.0, 0.0, 0.0).x);
		context.runOnClient(client -> client.options.autoJump().set(false));
		server(level -> {
			level.setBlock(basin(-2, 0, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(basin(4, 0, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(basin(4, -1, 0), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
		});
		check(jumps() - before >= 1 && least == 2, "It should jump up the step, and not off the water");
	}

	// A slow connection

	private void beSlow() {
		double quick = distance(0, 2, true);

		for (int delay : new int[] {4, 10}) {
			put(atBasin(-9.0, 0.0, 0.0), EAST);
			context.waitTicks(3);
			int before = jumps();
			SlowConnection.setDelay(delay);
			context.waitTicks(2 * delay + 5);
			SlowConnection.CORRECTIONS.set(0);
			double slow = run(0, 2, true, atBasin(0.0, 0.0, 0.0).x, surface(), () -> { }).pos.x - atBasin(0.0, 0.0, 0.0).x;
			context.waitTicks(2 * delay + 5);
			int corrections = SlowConnection.CORRECTIONS.get();
			// Here the server counts 3 seconds, and its message takes a while.
			int ticks = 0;

			while (left() < 2 && ticks < 200) {
				context.waitTick();
				ticks++;
			}

			SlowConnection.setDelay(0);
			context.waitTicks(5);
			measured("with %d ms to the server and back they get %.2f blocks far instead of %.2f. The server counted %d jumps and put them back %d times.", delay * 100, slow, quick, jumps() - before, corrections);
			check(Math.abs(slow - quick) < 0.5 && jumps() - before == 3 && corrections == 0, "The slow connection makes a difference");
		}

		// Everything arrives at once.
		put(atBasin(-9.0, 0.0, 0.0), EAST);
		context.waitTicks(3);
		int before = jumps();
		SlowConnection.setDelay(1000);
		SlowConnection.CORRECTIONS.set(0);
		double stuck = run(0, 2, true, atBasin(0.0, 0.0, 0.0).x, surface(), () -> { }).pos.x - atBasin(0.0, 0.0, 0.0).x;
		SlowConnection.setDelay(0);
		context.waitTicks(3);
		measured("when nothing arrives until they are in the water, they get %.2f blocks far. Then the server counts %d jumps, %d are left, and it put them back %d times.", stuck, jumps() - before, left(), SlowConnection.CORRECTIONS.get());
		check(jumps() - before == 3 && SlowConnection.CORRECTIONS.get() == 0, "The server didn't understand it");
	}

	// Films

	/** Two pictures for each tick. */
	private void roll(String name) {
		filmOne(name, this.frames++, 0.0F);
		filmOne(name, this.frames++, 0.5F);
	}

	private void zoom(int angle) {
		context.runOnClient(client -> client.options.fov().set(angle));
	}

	private void hideHud() {
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
	}

	private void noon() {
		command("time set noon");
		clearToasts();
	}

	/** Takes the flowers away where they would be in front of the camera. */
	private void mow() {
		server(level -> BlockPos.betweenClosed(this.river.offset(-22, 0, -7), this.river.offset(22, 1, 2)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS)));
	}

	private void filmRiver() {
		double surface = atRiver(0.0, -LOWER, 0.0).y;
		mow();
		// Water drips out of the basin, and the drops would fall through the sky behind the river.
		server(level -> BlockPos.betweenClosed(basin(0, -6, -4), basin(40, 0, 12)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS)));

		for (String from : List.of("", "-own-eyes", "-from-behind")) {
			noon();
			put(atRiver(-9.5, 0.0, 0.0), EAST);
			context.getInput().lookAt(EAST, from.isEmpty() ? 0.0F : 22.0F);
			zoom(from.isEmpty() ? 45 : 70);

			if (from.isEmpty()) {
				context.runOnClient(client -> SideCamera.put(client, atRiver(0.3, 1.9, -10.0), atRiver(0.3, 0.7, 0.0)));
			} else if (from.equals("-from-behind")) {
				context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			}

			hideHud();
			context.waitTicks(5);
			world.getConnection().waitForChunksRender();
			this.frames = 0;
			String clip = "boots-over-a-river" + from;
			Now end = run(-1, 2, true, atRiver(-HALF, 0.0, 0.0).x, surface, () -> roll(clip));
			context.getInput().holdKey(options -> options.keyUp);

			for (int i = 0; i < 8; i++) {
				context.waitTick();
				roll(clip);
			}

			release();
			hideHud();
			context.runOnClient(SideCamera::remove);
			zoom(70);
			measured("over the river to %.2f, where the bank begins at %d", end.pos.x - this.river.getX(), HALF);
			check(now().onGround && now().pos.x > atRiver(HALF, 0.0, 0.0).x, "They didn't get over the river, but to " + (now().pos.x - this.river.getX()));
		}
	}

	private void filmLeap() {
		noon();
		// The key goes down below the water, and holding it keeps them at the surface.
		put(atRiver(-4.9, -2.9, 0.0), WEST);
		context.getInput().holdKey(options -> options.keyJump);
		zoom(50);
		context.runOnClient(client -> SideCamera.put(client, atRiver(-5.9, 1.7, -6.0), atRiver(-5.9, 0.9, 0.0)));
		hideHud();
		context.waitTicks(25);
		this.frames = 0;
		String clip = "boots-out-of-the-water";

		for (int i = 0; i < 20; i++) {
			context.waitTick();
			roll(clip);
		}

		context.getInput().releaseKey(options -> options.keyJump);

		for (int i = 0; i < 3; i++) {
			context.waitTick();
			roll(clip);
		}

		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keyJump);

		for (int i = 0; i < 30; i++) {
			context.waitTick();
			roll(clip);

			if (i == 3) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
		}

		release();
		hideHud();
		context.runOnClient(SideCamera::remove);
		zoom(70);
		check(now().onGround && now().pos.y == this.river.getY(), "They are not on the bank but at " + now());
	}

	/** The others see it too, because the server tells them. */
	private void watchSomeoneElse() {
		noon();
		put(atRiver(-7.5, 0.0, -2.5), EAST);
		hideHud();
		ServerPlayer other = onServer(level -> {
			CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes(new byte[] {7}), "Jumper"), false);
			ServerPlayer jumper = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			level.getServer().getPlayerList().placeNewPlayer(connection, jumper, cookie);
			jumper.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
			jumper.setGameMode(GameType.SURVIVAL);
			jumper.setItemSlot(EquipmentSlot.FEET, boots());
			Vec3 pos = atRiver(-4.0, 0.3, 0.0);
			jumper.snapTo(pos.x, pos.y, pos.z, EAST, 0.0F);
			jumper.setOnGround(false);
			return jumper;
		});
		context.waitTicks(5);
		lookAt(atRiver(-4.0, 0.8, 0.0));
		this.frames = 0;
		double speed = 0.42;

		for (int i = 0; i < 22; i++) {
			double up = speed;
			boolean jumps = i == 0;
			server(level -> {
				if (jumps) {
					check(WaterJumps.tryToJump(other, 1), "The server says no");
				}

				other.setPos(other.getX() + 0.25, other.getY() + up, other.getZ());
			});
			context.waitTick();
			roll("boots-someone-else");
			speed = (speed - 0.08) * 0.98;
		}

		hideHud();
		server(level -> level.getServer().getPlayerList().remove(other));
	}

	// How they look

	private void photographFrom(String name, Vec3 camera, Vec3 target) {
		context.runOnClient(client -> SideCamera.put(client, camera, target));
		photograph(name);
	}

	private void photographBoots() {
		noon();
		put(atRiver(-9.5, 0.0, 0.0), 180.0F);
		zoom(45);
		context.waitTicks(20);
		// Who only turns their head leaves the body behind.
		context.runOnClient(client -> client.player.yBodyRot = client.player.yBodyRotO = 180.0F);
		Vec3 feet = atRiver(-9.5, 0.0, 0.0);
		photographFrom("boots-on-from-the-front", feet.add(0.5, 1.1, -3.2), feet.add(0.0, 0.75, 0.0));
		photographFrom("boots-on-from-the-side", feet.add(-3.2, 1.0, -0.3), feet.add(0.0, 0.75, 0.0));
		photographFrom("boots-on-from-behind", feet.add(1.2, 1.1, 3.0), feet.add(0.0, 0.75, 0.0));
		photographFrom("boots-on-from-near", feet.add(-0.9, 0.8, -1.4), feet.add(0.0, 0.25, 0.0));
		context.runOnClient(SideCamera::remove);
		zoom(70);
	}

	private static List<ItemStack> trimmed(ServerLevel level, Item item) {
		List<Holder.Reference<TrimMaterial>> materials = level.registryAccess().lookupOrThrow(Registries.TRIM_MATERIAL).listElements().toList();
		List<Holder.Reference<TrimPattern>> patterns = level.registryAccess().lookupOrThrow(Registries.TRIM_PATTERN).listElements().toList();
		List<ItemStack> stacks = new ArrayList<>();

		for (int i = 0; i < materials.size(); i++) {
			ItemStack stack = new ItemStack(item);
			stack.set(DataComponents.TRIM, new ArmorTrim(materials.get(i), patterns.get(i % patterns.size())));
			stacks.add(stack);
		}

		return stacks;
	}

	/** On armor stands, in front the purest iron ones and behind them iron ones with the same trims. A husk, a villager and a young husk wear them too. */
	private void photographTrims() {
		noon();
		Vec3 corner = atRiver(-20.0, 0.0, -1.0);
		server(level -> {
			player().setGameMode(GameType.SPECTATOR);
			List<LivingEntity> wearers = new ArrayList<>();

			for (int row = 0; row < 2; row++) {
				List<ItemStack> stacks = trimmed(level, row == 0 ? PurestIronBoots.ITEM : Items.IRON_BOOTS);

				for (int i = 0; i < stacks.size(); i++) {
					ArmorStand stand = spawn(level, EntityTypes.ARMOR_STAND, corner.add(i * 0.8, 0.0, row * 1.5), 180.0F);
					stand.setItemSlot(EquipmentSlot.FEET, stacks.get(i));
					wearers.add(stand);
				}
			}

			for (int i = 0; i < 3; i++) {
				EntityType<? extends Mob> type = i == 1 ? EntityTypes.VILLAGER : EntityTypes.HUSK;
				Mob mob = spawn(level, type, corner.add(9.6 + i * 1.1, 0.0, 0.0), 180.0F);
				mob.removeFreeWill();
				mob.setBaby(i == 2);
				mob.setItemSlot(EquipmentSlot.FEET, boots());
			}
		});
		zoom(50);
		photographAt("boots-with-trims", corner.add(4.0, 2.0, -4.0), corner.add(4.0, 0.3, 0.5));
		photographAt("boots-on-mobs", corner.add(10.7, 1.4, -3.5), corner.add(10.7, 0.7, 0.0));
		zoom(70);
		server(level -> level.getEntitiesOfClass(LivingEntity.class, new AABB(this.river).inflate(40.0), entity -> entity != player()).forEach(Entity::discard));
	}

	private void photographAt(String name, Vec3 camera, Vec3 target) {
		server(level -> player().teleportTo(camera.x, camera.y - 1.62, camera.z));
		context.waitTicks(5);
		lookAt(target);
		photograph(name);
	}

	private void photographItems() {
		put(atRiver(-9.5, 0.0, 0.0), EAST);
		server(level -> {
			SimpleContainer container = new SimpleContainer(27);
			container.setItem(18, new ItemStack(Items.IRON_BOOTS));
			container.setItem(19, new ItemStack(Katanas.PUREST_IRON_INGOT));
			ItemStack enchanted = boots();
			enchanted.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FEATHER_FALLING), 4);
			container.setItem(20, enchanted);
			container.setItem(25, boots());
			List<ItemStack> trimmed = trimmed(level, PurestIronBoots.ITEM);

			for (int i = 0; i < trimmed.size(); i++) {
				container.setItem(i, trimmed.get(i));
			}

			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.literal("Boots")));
		});
		context.waitTicks(10);
		clearToasts();
		pointAt(8 + 7 * 18 + 9, 18 + 2 * 18 + 9, 176, 168);
		context.waitTicks(3);
		photographWithHud("boots-in-the-inventory");
		server(level -> player().closeContainer());
		context.waitTicks(5);
	}

	/** Moves the mouse to a place of a window of this size. */
	private void pointAt(double x, double y, int width, int height) {
		double[] position = context.computeOnClient(client -> {
			int scale = client.getWindow().getGuiScale();
			return new double[] {((client.getWindow().getGuiScaledWidth() - width) / 2 + x) * scale, ((client.getWindow().getGuiScaledHeight() - height) / 2 + y) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
	}

	private void rollScreen(String clip, int ticks) {
		for (int i = 0; i < ticks; i++) {
			context.waitTick();
			filmOne(clip, this.frames++);
		}
	}

	/** At a table by the river, and then they are put on. */
	private void craft() {
		noon();
		put(atRiver(-9.5, 0.0, 0.0), EAST);
		server(level -> {
			level.setBlock(this.river.offset(-8, 0, 0), Blocks.CRAFTING_TABLE.defaultBlockState(), Block.UPDATE_CLIENTS);
			player().getInventory().clearContent();
			player().setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
			player().getInventory().setItem(0, new ItemStack(Katanas.PUREST_IRON_INGOT, 4));
		});
		lookAt(atRiver(-7.5, 0.8, 0.0));
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(8);
		check(onServer(level -> player().containerMenu instanceof CraftingMenu), "The table did not open");
		context.getInput().setCursorPos(5.0, 5.0);
		context.waitTicks(3);
		this.frames = 0;
		String clip = "boots-crafting";
		rollScreen(clip, 6);

		// Out of the first place of the hotbar into the grid, one after the other.
		pointAt(8 + 9, 142 + 9, 176, 166);
		rollScreen(clip, 6);
		server(level -> player().containerMenu.clicked(37, 0, ContainerInput.PICKUP, player()));

		for (int slot : new int[] {1, 3, 4, 6}) {
			pointAt(30 + (slot - 1) % 3 * 18 + 8, 17 + (slot - 1) / 3 * 18 + 8, 176, 166);
			rollScreen(clip, 3);
			server(level -> player().containerMenu.clicked(slot, 1, ContainerInput.PICKUP, player()));
			rollScreen(clip, 4);
		}

		ItemStack made = onServer(level -> player().containerMenu.getSlot(0).getItem().copy());
		check(made.is(PurestIronBoots.ITEM), "The table offers " + made);
		pointAt(124 + 8, 35 + 8, 176, 166);
		rollScreen(clip, 14);
		photographWithHud("boots-in-the-crafting-table");
		server(level -> player().containerMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player()));
		rollScreen(clip, 12);
		server(level -> player().closeContainer());
		context.waitTicks(5);
		check(onServer(level -> player().getInventory().countItem(PurestIronBoots.ITEM)) == 1, "They did not arrive");
		int place = onServer(level -> player().getInventory().findSlotMatchingItem(boots()));
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitTicks(5);
		rollScreen(clip, 8);
		server(level -> player().inventoryMenu.clicked(place < 9 ? 36 + place : place, 0, ContainerInput.QUICK_MOVE, player()));
		rollScreen(clip, 16);
		check(onServer(level -> player().getItemBySlot(EquipmentSlot.FEET).is(PurestIronBoots.ITEM)), "They can't be put on");
		context.setScreen(() -> null);
		context.waitTicks(3);
	}
}
