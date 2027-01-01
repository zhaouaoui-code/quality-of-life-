package qualityoflife.test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import qualityoflife.coffee.Coffee;
import qualityoflife.coffee.Roast;
import qualityoflife.goat.TameGoat;
import qualityoflife.goat.TameGoats;

/** Tames a goat on a mountain meadow, takes it for a walk, and lets it deal with husks, creepers and a drowned. */
public class GoatPlaythroughTest extends Playthrough {
	private static final Item BERRIES = Coffee.BEANS.get(Roast.BERRY);
	/** Half of how long and wide the level place on the meadow is. */
	private static final int LENGTH = 18;
	private static final int WIDTH = 9;
	/** More don't fit on the sheet of a clip. */
	private static final int MOST_PICTURES = 190;

	/** The middle of the place, on top of the ground. */
	private BlockPos place;
	private int frames;
	/** How far the horns were away from everyone who got hurt, as the player saw it. */
	private final List<Double> gaps = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		String part = System.getenv("PLAYTHROUGH_PART");

		if (part != null && !part.equals("goats")) {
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
			ClientTickEvents.END_CLIENT_TICK.register(this::watchHits);
			command("gamerule spawn_mobs false");
			command("weather clear");
			context.waitTicks(5);
			step("a meadow", this::findMeadow);
			step("taming a goat", this::tame);
			step("telling it to stay", this::tellToStay);
			step("a walk", this::walk);
			step("husks from the side", this::watchFight);
			step("a ram from near", this::watchClosely);
			step("husks in front", this::beInFight);
			step("a creeper", this::watchCreeper);
			step("around lava", this::watchDetour);
			step("in a lake", this::watchSwimmers);
		}

		finish();
	}

	// The place

	private void findMeadow() {
		var found = onServer(level -> level.findClosestBiome3d(biome -> biome.is(Biomes.MEADOW), new BlockPos(0, 80, 0), 12800, 32, 64));
		check(found != null, "There is no meadow in this world");
		BlockPos meadow = found.getFirst();
		System.out.println("PLAYTHROUGH measured: a meadow at " + meadow.toShortString());
		goTo(Level.OVERWORLD, meadow.getX() + 0.5, 200.0, meadow.getZ() + 0.5);
		context.waitTicks(60);
		world.getConnection().waitForChunksRender();
		this.place = onServer(level -> levelPlace(level, meadow));
		System.out.println("PLAYTHROUGH measured: a level place at " + this.place.toShortString());
		goTo(Level.OVERWORLD, this.place.getX() + 0.5, this.place.getY() + 12.0, this.place.getZ() + 0.5);
		clear();
		watch(at(-LENGTH, 9.0, -WIDTH - 6.0), at(0.0, 0.0, 0.0));
		photograph("goat-meadow");
	}

	/** Where the ground is the most level, and after a little work completely. */
	private static BlockPos levelPlace(ServerLevel level, BlockPos middle) {
		BlockPos best = null;
		int least = Integer.MAX_VALUE;

		for (int x = -60; x <= 60; x += 4) {
			for (int z = -60; z <= 60; z += 4) {
				BlockPos pos = middle.offset(x, 0, z);
				List<Integer> heights = BlockPos.betweenClosedStream(pos.offset(-LENGTH, 0, -WIDTH), pos.offset(LENGTH, 0, WIDTH))
						.filter(near -> (near.getX() + near.getZ()) % 3 == 0).map(near -> top(level, near).getY()).sorted().toList();
				int steps = heights.getLast() - heights.getFirst();

				if (steps < least && level.getBiome(top(level, pos)).is(Biomes.MEADOW)) {
					least = steps;
					best = pos.atY(heights.get(heights.size() / 2));
				}
			}
		}

		check(best != null, "There is no meadow here");
		System.out.println("PLAYTHROUGH measured: its ground goes up and down by " + least);

		for (BlockPos column : BlockPos.betweenClosed(best.offset(-LENGTH, 0, -WIDTH), best.offset(LENGTH, 0, WIDTH))) {
			for (int y = 20; y >= 0; y--) {
				BlockState state = level.getBlockState(column.above(y));

				// The flowers in the background can stay.
				if (!state.isAir() && !(y == 0 && column.getZ() > best.getZ() + 3 && state.is(BlockTags.SMALL_FLOWERS) && level.getBlockState(column.below()).is(Blocks.GRASS_BLOCK))) {
					level.setBlock(column.above(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}

			level.setBlock(column.below(), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);

			for (int y = 2; y < 12 && !level.getBlockState(column.below(y)).isSolidRender(); y++) {
				level.setBlock(column.below(y), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}

		return best;
	}

	private static BlockPos top(ServerLevel level, BlockPos pos) {
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
	}

	private Vec3 at(double x, double y, double z) {
		return Vec3.atBottomCenterOf(this.place).add(x, y, z);
	}

	private void clear() {
		command("time set noon");
		server(level -> level.getEntitiesOfClass(Entity.class, new AABB(this.place).inflate(80.0), entity -> entity != player()).forEach(Entity::discard));
		context.waitTicks(3);
		context.runOnClient(client -> this.gaps.clear());
	}

	private <T extends Mob> T put(ServerLevel level, EntityType<T> type, double x, double z, float yaw) {
		T mob = spawn(level, type, at(x, 0.0, z), yaw);
		mob.setYHeadRot(yaw);
		mob.setYBodyRot(yaw);
		mob.setPersistenceRequired();
		return mob;
	}

	private Goat goat(ServerLevel level, double x, double z, float yaw) {
		Goat goat = put(level, EntityTypes.GOAT, x, z, yaw);
		// Not now.
		goat.getBrain().setMemory(MemoryModuleType.RAM_COOLDOWN_TICKS, 6000);
		goat.getBrain().setMemory(MemoryModuleType.LONG_JUMP_COOLDOWN_TICKS, 6000);
		return goat;
	}

	// Who is there, and from where it is seen

	/** In survival mode, with this in the hand, and looking there. */
	private void stand(Vec3 pos, Vec3 target, ItemStack hand) {
		server(level -> {
			player().setGameMode(GameType.SURVIVAL);
			player().teleportTo(pos.x, pos.y, pos.z);
			player().getInventory().clearContent();
			player().setHealth(player().getMaxHealth());
			player().getFoodData().setFoodLevel(20);
			player().getInventory().setItem(0, hand);
		});
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(5);
		lookAt(target);
		context.waitTicks(10);
	}

	/** With a smaller angle of view than while playing, or everything would look far away. */
	private void zoom(int angle) {
		context.runOnClient(client -> client.options.fov().set(angle));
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
			if (this.frames < MOST_PICTURES) {
				filmOne(name, this.frames++);
			}

			context.waitTick();
		}
	}

	private void filmWithoutHud(String name, int ticks, int picturesPerTick) {
		context.getInput().pressKey(InputConstants.KEY_F1);
		film(name, ticks, picturesPerTick);
		context.getInput().pressKey(InputConstants.KEY_F1);
	}

	/** Another player, because nobody can see themselves from the side. */
	private ServerPlayer herder(ServerLevel level, double x, double z, float yaw) {
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes(new byte[] {7}), "Herder"), false);
		ServerPlayer herder = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, herder, cookie);
		herder.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		herder.setGameMode(GameType.SURVIVAL);
		Vec3 pos = at(x, 0.0, z);
		herder.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		herder.setYHeadRot(yaw);
		return herder;
	}

	private static void belongTo(Goat goat, ServerPlayer owner) {
		belongTo(goat, owner, false);
	}

	private static void belongTo(Goat goat, ServerPlayer owner, boolean stays) {
		goat.setAttached(TameGoats.TAME, new TameGoat(EntityReference.of((LivingEntity) owner), stays));
	}

	/** Lets the enemies come near before the film starts. Until then the goat stays where it is. */
	private void letCome(Goat goat, ServerPlayer owner, int ticks) {
		server(level -> belongTo(goat, owner, true));
		context.waitTicks(ticks);
		server(level -> belongTo(goat, owner));
	}

	// The goat

	private void tame() {
		clear();
		stand(at(0.0, 0.0, -2.0), at(0.0, 0.8, 0.8), new ItemStack(BERRIES, 64));
		// Until the game has told everything about the new recipes.
		context.waitTicks(140);
		Goat goat = onServer(level -> {
			Goat wild = goat(level, 0.0, 0.8, 200.0F);
			// Or it would walk away between two berries.
			wild.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
			return wild;
		});
		context.waitTicks(4);
		this.frames = 0;
		int berries = 0;

		// So many that it is never just bad luck.
		while (!onServer(level -> goat.hasAttached(TameGoats.TAME)) && berries < 40) {
			lookAt(onServer(level -> goat.position().add(0.0, 0.9, 0.0)));
			roll("goat-taming", 4);
			context.getInput().pressKey(options -> options.keyUse);
			roll("goat-taming", 12);
			berries++;
		}

		roll("goat-taming", 24);
		int clicks = berries;
		server(level -> {
			int used = 64 - player().getMainHandItem().getCount();
			System.out.println("PLAYTHROUGH measured: " + used + " berries tamed a goat");
			check(((OwnableEntity) goat).getOwner() == player(), "It doesn't belong to the player");
			check(used == clicks, clicks + " clicks used " + used + " berries");
		});
		check(context.computeOnClient(client -> client.level.getEntity(goat.getId()) instanceof OwnableEntity pet && pet.getOwner() == client.player), "The client doesn't know whose goat it is");
	}

	/** With real clicks, which the client tries with both hands. */
	private void tellToStay() {
		clear();
		stand(at(0.0, 0.0, -2.0), at(0.0, 0.8, 0.8), ItemStack.EMPTY);

		for (boolean stays : new boolean[] {true, false}) {
			Goat goat = onServer(level -> {
				Goat tame = goat(level, 0.0, 0.8, 200.0F);
				belongTo(tame, player(), !stays);
				return tame;
			});
			context.waitTicks(5);
			lookAt(onServer(level -> goat.position().add(0.0, 0.9, 0.0)));
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			photographWithHud(stays ? "goat-stays" : "goat-follows");
			check(onServer(level -> goat.getAttached(TameGoats.TAME).stays()) == stays, "After the click it is " + onServer(level -> goat.getAttached(TameGoats.TAME)));
			server(level -> goat.discard());
			context.waitTicks(3);
		}
	}

	/** The goat is so far behind that it starts right away. The camera goes along beside them. */
	private void walk() {
		clear();
		zoom(55);
		watch(at(-LENGTH + 5.5, 1.8, -7.0), at(-LENGTH + 5.5, 0.9, 0.0));
		double start = -LENGTH + 10.0;
		double length = 2.0 * LENGTH - 13.0;
		ServerPlayer herder = onServer(level -> herder(level, start, 0.0, -90.0F));
		Goat goat = onServer(level -> {
			Goat follower = goat(level, -LENGTH + 1.0, 0.0, -90.0F);
			belongTo(follower, herder);
			return follower;
		});
		context.waitTicks(5);
		context.getInput().pressKey(InputConstants.KEY_F1);
		this.frames = 0;
		double[] camera = {-LENGTH + 5.5};
		// Once it is there, it may walk about again.
		double[] nearest = {Double.MAX_VALUE};

		for (int i = 0; i < 160; i++) {
			double way = Math.min(i * 0.2, length);
			server(level -> {
				Vec3 pos = at(start + way, 0.0, 0.0);
				herder.setDeltaMovement(way < length ? 0.2 : 0.0, 0.0, 0.0);
				herder.snapTo(pos.x, pos.y, pos.z, -90.0F, 0.0F);
				double middle = (goat.getX() + herder.getX()) / 2.0 - at(0.0, 0.0, 0.0).x;
				camera[0] += Math.clamp(middle - camera[0], -0.25, 0.25);
				Vec3 eyes = at(camera[0], 1.8 - 1.62, -7.0);
				player().teleportTo(eyes.x, eyes.y, eyes.z);
				nearest[0] = Math.min(nearest[0], goat.distanceTo(herder));
			});
			roll("goat-follows", 1);
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(70);
		System.out.println("PLAYTHROUGH measured: the goat came as near as " + nearest[0] + " blocks");
		server(level -> level.getServer().getPlayerList().remove(herder));
		check(nearest[0] < 3.5, "It doesn't follow");
	}

	/** Husks don't burn in daylight. The first one is nearly dead, the others are not. */
	private void watchFight() {
		clear();
		zoom(50);
		watch(at(0.8, 1.9, -7.0), at(0.8, 0.9, 0.0));
		ServerPlayer herder = onServer(level -> herder(level, -4.0, 0.0, -90.0F));
		context.waitTicks(20);
		Goat goat = onServer(level -> {
			attack(level, EntityTypes.HUSK, 7.0, 0.0, herder).setHealth(5.0F);
			attack(level, EntityTypes.HUSK, 17.0, 0.0, herder);
			return goat(level, -2.3, 0.6, -90.0F);
		});
		letCome(goat, herder, 30);
		context.getInput().pressKey(InputConstants.KEY_F1);
		// In two parts, because the pictures of a clip have to fit on one sheet.
		film("goat-rams-husks-1", 170, 1);
		server(level -> attack(level, EntityTypes.HUSK, 12.0, 0.0, herder));
		film("goat-rams-husks-2", 130, 1);
		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(70);
		server(level -> {
			double lost = husks(level).stream().mapToDouble(husk -> husk.getMaxHealth() - husk.getHealth()).sum();
			System.out.println("PLAYTHROUGH measured: " + husks(level).size() + " husks are left with " + husks(level).stream().map(Mob::getHealth).toList()
					+ ", their victim lost " + (herder.getMaxHealth() - herder.getHealth()) + " and the goat " + (goat.getMaxHealth() - goat.getHealth()));
			level.getServer().getPlayerList().remove(herder);
			// It decides itself which of the others it rams, but it does so twice.
			check(husks(level).size() == 2 && lost > 11.0, "The goat rammed less than three times");
			check(goat.getHealth() == goat.getMaxHealth(), "The goat got hurt");
		});
		checkHits();
	}

	/** So near that one sees its head go down. */
	private void watchClosely() {
		clear();
		zoom(50);
		watch(at(0.4, 1.4, -5.0), at(0.4, 0.8, 0.0));
		ServerPlayer herder = onServer(level -> herder(level, -6.0, 0.0, -90.0F));
		context.waitTicks(20);
		Goat goat = onServer(level -> {
			attack(level, EntityTypes.HUSK, 6.5, 0.0, herder);
			return goat(level, -2.4, 0.0, -90.0F);
		});
		letCome(goat, herder, 32);
		filmWithoutHud("goat-rams-closely", 55, 2);
		zoom(70);
		server(level -> level.getServer().getPlayerList().remove(herder));
		check(onServer(level -> husks(level).stream().anyMatch(husk -> husk.getHealth() < husk.getMaxHealth())), "The goat did nothing");
		checkHits();
	}

	private void watchHits(Minecraft client) {
		if (client.level == null) {
			return;
		}

		for (Entity entity : client.level.entitiesForRendering()) {
			// The moment when it turns red. What is drawn then is where they were a tick ago.
			if (entity instanceof Enemy && entity instanceof Mob mob && mob.hurtTime > 0 && mob.hurtTime == mob.hurtDuration - 1) {
				for (Goat goat : client.level.getEntitiesOfClass(Goat.class, mob.getBoundingBox().inflate(6.0))) {
					double gap = goat.getPosition(0.0F).subtract(mob.getPosition(0.0F)).horizontalDistance() - goat.getBbWidth() - mob.getBbWidth() / 2.0;
					System.out.println("PLAYTHROUGH measured: " + gap + " blocks between the horns and the enemy it hits");
					this.gaps.add(gap);
				}
			}
		}
	}

	private void checkHits() {
		List<Double> seen = context.computeOnClient(client -> List.copyOf(this.gaps));
		check(!seen.isEmpty() && Collections.max(seen) < 0.5, "The horns were not there yet: " + seen);
	}

	private List<Mob> husks(ServerLevel level) {
		return level.getEntitiesOfClass(Mob.class, new AABB(this.place).inflate(40.0), mob -> mob.getType() == EntityTypes.HUSK);
	}

	private Mob attack(ServerLevel level, EntityType<? extends Mob> type, double x, double z, ServerPlayer victim) {
		Mob mob = put(level, type, x, z, 90.0F);
		mob.setTarget(victim);
		return mob;
	}

	private void beInFight() {
		clear();
		stand(at(-6.0, 0.0, 0.0), at(6.0, 0.6, 0.5), ItemStack.EMPTY);
		server(level -> {
			belongTo(goat(level, -2.5, 1.5, -90.0F), player());
			attack(level, EntityTypes.HUSK, 4.0, 0.0, player()).setHealth(5.0F);
			attack(level, EntityTypes.HUSK, 15.0, 0.5, player());
		});
		context.waitTicks(2);
		film("goat-protects-you", 190, 1);
		check(onServer(level -> husks(level).stream().anyMatch(husk -> husk.getHealth() < husk.getMaxHealth()) || husks(level).size() < 2), "The goat did nothing");
		checkHits();
	}

	private void watchCreeper() {
		clear();
		zoom(55);
		watch(at(0.5, 1.8, -6.0), at(0.5, 0.9, 0.0));
		ServerPlayer herder = onServer(level -> herder(level, -4.0, 0.0, -90.0F));
		context.waitTicks(20);
		Mob creeper = onServer(level -> {
			belongTo(goat(level, -2.3, 0.6, -90.0F), herder);
			return attack(level, EntityTypes.CREEPER, 4.5, 0.0, herder);
		});
		context.waitTicks(2);
		filmWithoutHud("goat-rams-creeper", 90, 1);
		zoom(70);
		server(level -> level.getServer().getPlayerList().remove(herder));
		check(creeper.getHealth() < creeper.getMaxHealth(), "The goat didn't ram the creeper");
		checkHits();
	}

	/** From here to there, counted from the middle of the place. The ground is at -1. */
	private void fill(Block block, BlockPos from, BlockPos to) {
		server(level -> BlockPos.betweenClosed(this.place.offset(from), this.place.offset(to))
				.forEach(pos -> level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL)));
	}

	/** The creeper waits on the other side. The way around the lava leads past the camera. */
	private void watchDetour() {
		clear();
		BlockPos from = new BlockPos(1, -1, -1);
		BlockPos to = new BlockPos(2, -1, 7);
		fill(Blocks.LAVA, from, to);
		zoom(55);
		watch(at(1.0, 5.0, -8.0), at(1.0, 0.0, 0.5));
		ServerPlayer herder = onServer(level -> herder(level, -4.5, 1.0, -90.0F));
		context.waitTicks(20);
		Mob creeper = onServer(level -> {
			belongTo(goat(level, -1.0, 1.0, -90.0F), herder);
			Mob waiting = put(level, EntityTypes.CREEPER, 4.5, 1.0, 90.0F);
			waiting.removeFreeWill();
			return waiting;
		});
		context.waitTicks(2);
		filmWithoutHud("goat-runs-around-lava", 150, 1);
		zoom(70);
		server(level -> level.getServer().getPlayerList().remove(herder));
		check(creeper.getHealth() < creeper.getMaxHealth(), "The goat didn't ram the creeper");
		check(onServer(level -> level.getEntitiesOfClass(Goat.class, new AABB(this.place).inflate(40.0), goat -> goat.getHealth() == goat.getMaxHealth()).size()) == 1, "The goat got hurt");
		checkHits();
		clear();
		fill(Blocks.GRASS_BLOCK, from, to);
	}

	private void watchSwimmers() {
		clear();
		fill(Blocks.WATER, new BlockPos(-7, -3, -3), new BlockPos(8, -1, 6));
		zoom(55);
		watch(at(0.5, 2.6, -5.5), at(0.5, -0.4, 0.5));
		ServerPlayer herder = onServer(level -> herder(level, -4.0, 0.5, -90.0F));
		Vec3 pos = at(-4.0, -1.5, 0.5);
		context.waitTicks(20);
		Mob drowned = onServer(level -> {
			herder.snapTo(pos.x, pos.y, pos.z, -90.0F, 0.0F);
			Goat goat = goat(level, -2.0, 1.0, -90.0F);
			goat.snapTo(goat.position().add(0.0, -0.6, 0.0));
			belongTo(goat, herder);
			Mob swimmer = attack(level, EntityTypes.DROWNED, 6.0, 0.5, herder);
			swimmer.snapTo(swimmer.position().add(0.0, -1.6, 0.0));
			return swimmer;
		});
		context.getInput().pressKey(InputConstants.KEY_F1);
		this.frames = 0;

		// Until everybody is in the water for the client as well.
		for (int i = -8; i < 170; i++) {
			// Nobody else would notice that they are in the water.
			server(level -> {
				herder.doTick();
				herder.snapTo(pos.x, pos.y, pos.z, -90.0F, 0.0F);
			});

			if (i < 0) {
				context.waitTick();
			} else {
				roll("goat-in-lake", 1);
			}
		}

		context.getInput().pressKey(InputConstants.KEY_F1);
		zoom(70);
		System.out.println("PLAYTHROUGH measured: in the lake the drowned lost " + (drowned.getMaxHealth() - drowned.getHealth()) + " and the swimmer " + (herder.getMaxHealth() - herder.getHealth()));
		server(level -> level.getServer().getPlayerList().remove(herder));
		check(drowned.getHealth() < drowned.getMaxHealth(), "The goat didn't ram the drowned");
		checkHits();
	}
}
